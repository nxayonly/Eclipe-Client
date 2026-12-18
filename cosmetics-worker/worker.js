import { DurableObject } from "cloudflare:workers";

const UUID_RE = /^[0-9a-f]{32}$|^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const TTL_MS = 24 * 60 * 60 * 1000;

function normalizeUuid(raw) {
  return String(raw || "").trim().toLowerCase().replaceAll("-", "");
}

function jsonResponse(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      "Access-Control-Allow-Origin": "*",
      "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type",
    },
  });
}

export class CosmeticsRegistry extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.sql = ctx.storage.sql;
    this.sql.exec("CREATE TABLE IF NOT EXISTS profiles (uuid TEXT PRIMARY KEY, record TEXT NOT NULL, updated_at INTEGER NOT NULL)");
    this.sql.exec("CREATE INDEX IF NOT EXISTS profiles_updated_at ON profiles(updated_at)");
    let started = ctx.storage.kv.get("migration_started");
    if (started === undefined) {
      started = Date.now();
      ctx.storage.kv.put("migration_started", started);
    }
    this.legacyUntil = started + TTL_MS;
  }

  save(uuid, equipped, color) {
    const now = Date.now();
    const record = { equipped, color, updatedAt: now };
    this.sql.exec("DELETE FROM profiles WHERE updated_at <= ?", now - TTL_MS);
    this.sql.exec(
      "INSERT INTO profiles VALUES (?, ?, ?) ON CONFLICT(uuid) DO UPDATE SET record = excluded.record, updated_at = excluded.updated_at",
      uuid, JSON.stringify(record), now
    );
  }

  read(uuids) {
    if (!uuids.length) return {};
    const keys = uuids.map(() => "?").join(",");
    const rows = this.sql.exec(
      `SELECT uuid, record FROM profiles WHERE uuid IN (${keys}) AND updated_at > ?`,
      ...uuids, Date.now() - TTL_MS
    );
    return Object.fromEntries(Array.from(rows, row => [row.uuid, JSON.parse(row.record)]));
  }

  async find(uuids) {
    const players = this.read(uuids);
    if (Date.now() >= this.legacyUntil) return players;
    const missing = uuids.filter(uuid => !Object.hasOwn(players, uuid));
    if (!missing.length) return players;

    // Keep existing KV records visible during the rollout without extending their expiry.
    const previous = await Promise.allSettled(missing.map(uuid => this.env.COSMETICS_KV.get(`u:${uuid}`, "json")));
    const cutoff = Date.now() - TTL_MS;
    for (const [index, result] of previous.entries()) {
      if (result.status === "fulfilled" && result.value?.updatedAt > cutoff) players[missing[index]] = result.value;
    }
    // A new upload can arrive while the legacy reads are in flight.
    return Object.assign(players, this.read(missing));
  }
}

export default {
  async fetch(request, env) {
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Methods": "GET, POST, OPTIONS", "Access-Control-Allow-Headers": "Content-Type" } });
    }

    const url = new URL(request.url);
    if (url.pathname === "/health") {
      return jsonResponse({ ok: true });
    }

    if (url.pathname !== "/cosmetics") {
      return jsonResponse({ error: "Not found" }, 404);
    }

    const registry = env.COSMETICS_REGISTRY.getByName("players");
    if (request.method === "POST") {
      let payload;
      try {
        payload = await request.json();
      } catch {
        return jsonResponse({ error: "Invalid JSON" }, 400);
      }

      const rawUuid = String(payload?.uuid || "").trim();
      if (!UUID_RE.test(rawUuid)) {
        return jsonResponse({ error: "Invalid uuid" }, 400);
      }
      let equipped = {};
      if (payload?.equipped && typeof payload.equipped === "object" && !Array.isArray(payload.equipped)) {
        equipped = Object.fromEntries(Object.entries(payload.equipped)
          .filter(([slot, val]) => typeof val === "string" && slot.length <= 32 && val.length <= 64));
      }
      const color = typeof payload?.color === "string" && /^#[0-9a-fA-F]{6}$/.test(payload.color) ? payload.color : "";
      await registry.save(normalizeUuid(rawUuid), equipped, color);
      return jsonResponse({ ok: true });
    }

    if (request.method === "GET") {
      const raw = url.searchParams.get("uuids") || "";
      const ids = raw
        .split(",")
        .map((s) => s.trim())
        .filter((s) => UUID_RE.test(s))
        .map(normalizeUuid);
      const list = [...new Set(ids)]
        .slice(0, 32);
      return jsonResponse({ players: await registry.find(list) });
    }

    return jsonResponse({ error: "Method not allowed" }, 405);
  },
};
