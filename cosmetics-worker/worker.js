import { DurableObject } from "cloudflare:workers";
import { RedemptionStore, rewards, routeRedemption } from "./redemption.js";

const UUID_RE = /^[0-9a-f]{32}$|^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const TTL_MS = 24 * 60 * 60 * 1000;
const PARTICLE_ANIMATIONS = new Set([
  "ORBIT", "SPIRAL", "DOUBLE_SPIRAL", "FLOATING", "GROUND_RING", "BODY_AURA",
  "MOVEMENT_TRAIL", "PULSE", "RISING", "FALLING",
]);
const PARTICLE_RANGES = {
  size: [0.08, 0.42], amount: [8, 64], speed: [0.25, 3], rotation: [0, 3],
  radius: [0.35, 2], life: [0.3, 4], opacity: [0.1, 1], glow: [0, 1], vertical: [-1, 1],
};

function normalizeUuid(raw) {
  return String(raw || "").trim().toLowerCase().replaceAll("-", "");
}

function uuidList(values) {
  return [...new Set(values.filter(value => typeof value === "string" && UUID_RE.test(value.trim()))
    .map(normalizeUuid))].slice(0, 32);
}

function particleAppearance(raw) {
  if (!raw || typeof raw !== "object" || Array.isArray(raw)) return undefined;
  const appearance = {};
  if (Number.isInteger(raw.color) && raw.color >= -1 && raw.color <= 0xffffff) appearance.color = raw.color;
  if (typeof raw.chroma === "boolean") appearance.chroma = raw.chroma;
  if (typeof raw.trail === "boolean") appearance.trail = raw.trail;
  if (PARTICLE_ANIMATIONS.has(raw.animation)) appearance.animation = raw.animation;
  for (const [key, [min, max]] of Object.entries(PARTICLE_RANGES)) {
    if (Number.isFinite(raw[key])) appearance[key] = Math.max(min, Math.min(max, raw[key]));
  }
  return appearance;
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
    this.state = ctx;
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

  redemption(path, ip, token, body) {
    this.store ??= new RedemptionStore(this.state.storage);
    return this.store.handle(this.env, path, ip, token, body);
  }

  save(uuid, profile) {
    const now = Date.now();
    const record = { ...profile, updatedAt: now };
    this.sql.exec("DELETE FROM profiles WHERE updated_at <= ?", now - TTL_MS);
    this.sql.exec(
      "INSERT INTO profiles VALUES (?, ?, ?) ON CONFLICT(uuid) DO UPDATE SET record = excluded.record, updated_at = excluded.updated_at",
      uuid, JSON.stringify(record), now
    );
    const message = JSON.stringify({ players: { [uuid]: record } });
    for (const socket of this.state.getWebSockets()) {
      if (socket.deserializeAttachment()?.includes(uuid)) this.send(socket, message);
    }
  }

  fetch(request) {
    if (request.headers.get("Upgrade")?.toLowerCase() !== "websocket") {
      return jsonResponse({ error: "Expected a WebSocket upgrade" }, 426);
    }
    const [client, server] = Object.values(new WebSocketPair());
    this.state.acceptWebSocket(server);
    return new Response(null, { status: 101, webSocket: client });
  }

  webSocketMessage(socket, message) {
    if (typeof message !== "string" || message.length > 2048) return;
    let ids;
    try {
      ids = JSON.parse(message);
    } catch {
      return;
    }
    if (!Array.isArray(ids)) return;
    const list = uuidList(ids);
    socket.serializeAttachment(list);
    this.send(socket, JSON.stringify({ players: this.read(list) }));
  }

  webSocketClose(socket, code) {
    if (code !== 1006) socket.close();
  }

  send(socket, message) {
    try {
      socket.send(message);
    } catch {
      // The subscriber can disconnect while a profile is being saved.
    }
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
    if (url.pathname.startsWith("/api/cosmetics/")) return routeRedemption(request, env, url);
    if (url.pathname === "/health") {
      return jsonResponse({ ok: true });
    }

    if (url.pathname !== "/cosmetics" && url.pathname !== "/cosmetics/live") {
      return jsonResponse({ error: "Not found" }, 404);
    }

    const registry = env.COSMETICS_REGISTRY.getByName("players");
    if (url.pathname === "/cosmetics/live") return registry.fetch(request);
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
      if (rewards.includes(equipped.Particles)) delete equipped.Particles;
      const particle = equipped.Particles ? particleAppearance(payload.particle) : undefined;
      await registry.save(normalizeUuid(rawUuid), { equipped, color, chroma: payload.chroma === true, particle });
      return jsonResponse({ ok: true });
    }

    if (request.method === "GET") {
      const list = uuidList((url.searchParams.get("uuids") || "").split(","));
      return jsonResponse({ players: await registry.find(list) });
    }

    return jsonResponse({ error: "Method not allowed" }, 405);
  },
};
