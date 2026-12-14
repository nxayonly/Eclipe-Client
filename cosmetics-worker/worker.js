const UUID_RE = /^[0-9a-f]{32}$|^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const TTL_SECONDS = 86400; // 24 hours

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
      const key = `u:${normalizeUuid(rawUuid)}`;
      const equipped = {};
      if (payload?.equipped && typeof payload.equipped === "object" && !Array.isArray(payload.equipped)) {
        for (const [slot, val] of Object.entries(payload.equipped)) {
          if (typeof slot === "string" && typeof val === "string" && slot.length <= 32 && val.length <= 64) {
            equipped[slot] = val;
          }
        }
      }
      const color = typeof payload?.color === "string" && /^#[0-9a-fA-F]{6}$/.test(payload.color) ? payload.color : "";
      const record = { equipped, color, updatedAt: Date.now() };
      await env.COSMETICS_KV.put(key, JSON.stringify(record), { expirationTtl: TTL_SECONDS });
      return jsonResponse({ ok: true });
    }

    if (request.method === "GET") {
      const raw = url.searchParams.get("uuids") || "";
      const list = raw
        .split(",")
        .map((s) => s.trim())
        .filter((s) => UUID_RE.test(s))
        .slice(0, 32);

      const entries = await Promise.all(
        list.map(async (id) => {
          const norm = normalizeUuid(id);
          const value = await env.COSMETICS_KV.get(`u:${norm}`, "json");
          return [norm, value];
        })
      );

      const players = {};
      for (const [norm, value] of entries) {
        if (value) players[norm] = value;
      }
      return jsonResponse({ players });
    }

    return jsonResponse({ error: "Method not allowed" }, 405);
  },
};
