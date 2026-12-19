import { verifyPlayerProof } from "./player-proof.js";

export const rewards = ["particle-celestial-aura", "particle-shadow-aura"];
export const prices = Object.freeze({
  "particle-solar-flare": 250, "particle-frost-bloom": 150,
  "cape-starfall": 300, "wings-aurora": 400, "hat-neon-kitty": 180, "pet-ember": 220, "badge-solstice": 100,
});
const maxCoins = 1_000_000_000;
const accountPattern = /^(mc|offline):[0-9a-f]{32}$/;
const bytes = new TextEncoder();
const random = size => Array.from(crypto.getRandomValues(new Uint8Array(size)),
  byte => byte.toString(16).padStart(2, "0")).join("");
const base64 = data => btoa(String.fromCharCode(...new Uint8Array(data)));
const decode = text => Uint8Array.from(atob(text), c => c.charCodeAt(0));
const fail = (error, status = 400) => ({ error, status });

async function digest(secret, value) {
  const key = await crypto.subtle.importKey("raw", bytes.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return base64(await crypto.subtle.sign("HMAC", key, bytes.encode(value)));
}

// One named SQLite Durable Object serializes grants across all accounts and regions.
export class RedemptionStore {
  constructor(storage) {
    this.storage = storage;
    this.sql = storage.sql;
    this.sql.exec(`
      CREATE TABLE IF NOT EXISTS codes (
        id TEXT PRIMARY KEY, digest TEXT UNIQUE NOT NULL, account TEXT, expires INTEGER,
        max_uses INTEGER NOT NULL, active INTEGER NOT NULL DEFAULT 1);
      CREATE TABLE IF NOT EXISTS rewards (code TEXT, item TEXT, PRIMARY KEY(code,item));
      CREATE TABLE IF NOT EXISTS ownership (account TEXT, item TEXT, granted INTEGER, PRIMARY KEY(account,item));
      CREATE TABLE IF NOT EXISTS wallets (account TEXT PRIMARY KEY, coins INTEGER NOT NULL CHECK(coins >= 0));
      CREATE TABLE IF NOT EXISTS coin_log (id TEXT PRIMARY KEY, account TEXT NOT NULL, amount INTEGER NOT NULL,
        item TEXT, created INTEGER NOT NULL);
      CREATE TABLE IF NOT EXISTS history (code TEXT, account TEXT, redeemed INTEGER, items TEXT, PRIMARY KEY(code,account));
      CREATE TABLE IF NOT EXISTS offline_keys (account TEXT PRIMARY KEY, digest TEXT UNIQUE NOT NULL);
      CREATE TABLE IF NOT EXISTS requests (id TEXT PRIMARY KEY, expires INTEGER, hits INTEGER);
      CREATE INDEX IF NOT EXISTS cleanup ON requests(expires);
    `);
  }

  rows(sql, ...args) { return Array.from(this.sql.exec(sql, ...args)); }

  allow(key, max, now) {
    this.sql.exec("DELETE FROM requests WHERE expires <= ?", now);
    const [row] = this.rows(`INSERT INTO requests VALUES (?, ?, 1)
      ON CONFLICT(id) DO UPDATE SET hits=hits+1 RETURNING hits`, key, now + 60000);
    return row.hits <= max;
  }

  owned(account) {
    return this.rows("SELECT item FROM ownership WHERE account=? ORDER BY item", account).map(row => row.item);
  }

  balance(account) {
    return this.rows("SELECT coins FROM wallets WHERE account=?", account)[0]?.coins ?? 0;
  }

  credit(account, amount, id) {
    if (!Number.isSafeInteger(amount) || amount <= 0 || amount > maxCoins ||
        typeof id !== "string" || !/^[a-zA-Z0-9_-]{1,64}$/.test(id)) return fail("INVALID");
    return this.storage.transactionSync(() => {
      const [previous] = this.rows("SELECT account,amount FROM coin_log WHERE id=?", id);
      const coins = this.balance(account);
      if (previous) return previous.account === account && previous.amount === amount
        ? { id, account, coins, credited: 0 } : fail("DUPLICATE", 409);
      if (coins + amount > maxCoins) return fail("LIMIT");
      this.sql.exec("INSERT INTO coin_log VALUES (?,?,?,NULL,?)", id, account, amount, Date.now());
      this.sql.exec("INSERT OR REPLACE INTO wallets VALUES (?,?)", account, coins + amount);
      return { id, account, coins: coins + amount, credited: amount };
    });
  }

  buy(account, item, price) {
    if (typeof item !== "string" || !Object.hasOwn(prices, item)) return fail("INVALID");
    const cost = prices[item];
    if (price !== cost) return fail("PRICE", 409);
    return this.storage.transactionSync(() => {
      if (this.owned(account).includes(item)) return fail("OWNED", 409);
      if (!this.rows("UPDATE wallets SET coins=coins-? WHERE account=? AND coins>=? RETURNING coins",
        cost, account, cost).length) return fail("COINS", 409);
      const now = Date.now();
      this.sql.exec("INSERT INTO ownership VALUES (?,?,?)", account, item, now);
      this.sql.exec("INSERT INTO coin_log VALUES (?,?,?,?,?)", "buy:" + crypto.randomUUID(), account, -cost, item, now);
      return { owned: this.owned(account), unlocked: [item] };
    });
  }

  redeem(hash, account, now) {
    return this.storage.transactionSync(() => {
      const [code] = this.rows("SELECT * FROM codes WHERE digest=?", hash);
      if (!code?.active) return fail("INVALID");
      if (code.expires !== null && code.expires <= now) return fail("EXPIRED");
      if (code.account && code.account !== account) return fail("ACCOUNT", 403);
      if (this.rows("SELECT 1 FROM history WHERE code=? AND account=?", code.id, account).length) return fail("DUPLICATE");
      if (this.rows("SELECT count(*) n FROM history WHERE code=?", code.id)[0].n >= code.max_uses) return fail("LIMIT");
      const owned = this.owned(account);
      const unlocked = this.rows("SELECT item FROM rewards WHERE code=?", code.id)
        .map(r => r.item).filter(item => !owned.includes(item));
      if (!unlocked.length) return fail("OWNED");
      for (const id of unlocked) this.sql.exec("INSERT INTO ownership VALUES (?,?,?)", account, id, now);
      this.sql.exec("INSERT INTO history VALUES (?,?,?,?)", code.id, account, now, JSON.stringify(unlocked));
      return { unlocked, owned: this.owned(account) };
    });
  }

  async admin(body, secret) {
    const { action, account = null, limit = 1, expires = null, id } = body;
    if (account !== null && (typeof account !== "string" || !accountPattern.test(account))) return fail("ACCOUNT");
    if (action === "credit" && account) return this.credit(account, body.amount, id);
    if (action === "balance" && account) return { account, coins: this.balance(account), entries: this.rows(
      "SELECT id,amount,item,created FROM coin_log WHERE account=? ORDER BY created DESC LIMIT 100", account) };
    if (action === "inspect" && typeof id === "string") {
      const [code] = this.rows(`SELECT id,account,active,max_uses,expires,
        (SELECT COUNT(*) FROM history WHERE code=codes.id) AS uses FROM codes WHERE id=?`, id);
      if (!code) return fail("INVALID", 404);
      const last = this.lastAttempt;
      const attempt = last && last.account === code.account && last.at > Date.now()-600000
        ? { at: last.at, reason: last.reason } : null;
      return { ...code, attempt };
    }
    if (action === "offline" && account?.startsWith("offline:")) {
      const key = random(32);
      this.sql.exec("INSERT OR REPLACE INTO offline_keys VALUES (?,?)", account, await digest(secret, "offline:" + key));
      return { account, key };
    }
    if (action === "history") return { entries: this.rows(
      "SELECT * FROM history WHERE (? IS NULL OR account=?) ORDER BY redeemed DESC LIMIT 250", account, account) };
    if (action === "activate" || action === "deactivate") {
      if (typeof id !== "string" || !this.rows("UPDATE codes SET active=? WHERE id=? RETURNING id",
        Number(action === "activate"), id).length) return fail("INVALID");
      return { id, active: action === "activate" };
    }
    if (action !== "issue" || !Number.isSafeInteger(limit) || limit < 1 ||
        (expires !== null && (!Number.isSafeInteger(expires) || expires <= Date.now()))) return fail("INVALID");
    const items = body.reward === "both" ? rewards : rewards.filter(item => item === body.reward);
    if (!items.length) return fail("INVALID");
    const code = random(16).toUpperCase().match(/.{4}/g).join("-");
    const hash = await digest(secret, code);
    const codeId = crypto.randomUUID();
    this.storage.transactionSync(() => {
      this.sql.exec("INSERT INTO codes(id,digest,account,expires,max_uses) VALUES (?,?,?,?,?)",
        codeId, hash, account, expires, limit);
      for (const item of items) this.sql.exec("INSERT INTO rewards VALUES (?,?)", codeId, item);
    });
    return { id: codeId, code, items, account, expires, limit };
  }

  async handle(env, path, ip, token, body, verify = verifySession) {
    const secret = env.REDEEM_HASH_KEY;
    if (!secret || secret.length < 32 || !env.REDEEM_SIGN_KEY || !env.REDEEM_PUBLIC_KEY) return fail("NETWORK", 503);
    if (!this.allow("ip:" + ip, 60, Date.now())) return fail("RATE", 429);
    if (path === "admin") {
      if (!env.REDEEM_ADMIN || env.REDEEM_ADMIN.length < 32 || !token ||
          await digest(secret, token) !== await digest(secret, env.REDEEM_ADMIN)) return fail("ACCOUNT", 403);
      return this.admin(body, secret);
    }
    if (path === "challenge") {
      const nonce = random(20);
      this.sql.exec("INSERT INTO requests VALUES (?,?,0)", nonce, Date.now() + 60000);
      return { nonce };
    }
    const denied = (reason, error = "ACCOUNT") => {
      // Short-lived diagnostic for an admin. Never retain the bearer, code or session response.
      if (path === "redeem" && typeof body.account === "string" && accountPattern.test(body.account))
        this.lastAttempt = { at: Date.now(), account: body.account, reason };
      return { ...fail(error, 403), reason };
    };
    let account;
    const match = /^([A-Za-z0-9_]{1,16}):([a-f0-9]{40})$/.exec(token);
    const signed = /^v2\.([0-9a-f]{40})\./.exec(token);
    if (match || signed) {
      const nonce = signed ? signed[1] : match[2];
      if (!this.rows("DELETE FROM requests WHERE id=? AND expires>? RETURNING id", nonce, Date.now()).length)
        return denied("challenge", signed ? "PROOF" : "ACCOUNT");
    }
    if (signed) {
      if (!await verifyPlayerProof(token, path, body)) return denied("profile_signature", "PROOF");
      account = body.account;
    } else if (match) {
      const [, name, nonce] = match;
      let uuid;
      try {
        uuid = await verify(name, nonce);
      } catch (error) {
        // Distinguish upstream failures from storage failures without exposing player or session data.
        return { ...fail("NETWORK", 503), stage: "session", reason: error.name === "TimeoutError" ? "timeout" :
          error.name === "SyntaxError" ? "invalid_response" : "fetch" };
      }
      if (typeof uuid === "number") {
        if (uuid === 204) return denied("session_missing");
        if (uuid === 403) return denied("session_forbidden", "SESSION");
        if (uuid === 429) return fail("RATE", 429);
        return { ...fail("NETWORK", 503), stage: "session", upstreamStatus: uuid };
      }
      if (typeof uuid !== "string" || !/^(?:[0-9a-f]{32}|[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12})$/i.test(uuid))
        return denied("profile");
      account = "mc:" + uuid.replaceAll("-", "").toLowerCase();
    } else if (/^[0-9a-f]{64}$/.test(token)) {
      const hash = await digest(secret, "offline:" + token);
      account = this.rows("SELECT account FROM offline_keys WHERE digest=?", hash)[0]?.account;
    }
    if (!account || account !== body.account) return denied(account ? "identity" : "credential");
    if (!this.allow("user:" + account, 10, Date.now())) return fail("RATE", 429);
    const key = await crypto.subtle.importKey("pkcs8", decode(env.REDEEM_SIGN_KEY), "Ed25519", false, ["sign"]);
    let result;
    if (path === "owned") result = { owned: this.owned(account), unlocked: [] };
    else if (path === "buy") {
      result = this.buy(account, body.item, body.price);
      if (result.error) return result;
    }
    else if (path === "redeem") {
      const code = typeof body.code === "string" ? body.code.replace(/\s/g, "").toUpperCase() : "";
      if (!/^[A-Z0-9-]{1,64}$/.test(code)) return fail("INVALID");
      result = this.redeem(await digest(secret, code), account, Date.now());
      if (result.error === "ACCOUNT") return denied("code_restriction");
      if (result.error) return result;
    } else return fail("INVALID", 404);
    const message = [account, ...result.owned].join("|");
    const signature = base64(await crypto.subtle.sign("Ed25519", key, bytes.encode(message)));
    return { ...result, account, signature, publicKey: env.REDEEM_PUBLIC_KEY, coins: this.balance(account), prices };
  }
}

async function verifySession(name, nonce) {
  const response = await fetch("https://sessionserver.mojang.com/session/minecraft/hasJoined?username=" +
    name + "&serverId=" + nonce, {
      redirect: "manual", signal: AbortSignal.timeout(7000),
      headers: { Accept: "application/json", "User-Agent": "Eclipe-Cosmetics/1.0" }
    });
  if (response.status !== 200) return response.status;
  const profile = await response.json();
  return profile.name?.toLowerCase() === name.toLowerCase() ? profile.id : null;
}

export async function routeRedemption(request, env, url) {
  const path = url.pathname.slice("/api/cosmetics/".length);
  const reply = result => Response.json(result, { status: result.status || 200, headers: { "Cache-Control": "no-store" } });
  if (url.protocol !== "https:" || !["admin", "challenge", "owned", "redeem", "buy"].includes(path)) return reply(fail("INVALID", 404));
  if (request.method !== (path === "owned" ? "GET" : "POST")) return reply(fail("INVALID", 405));
  const auth = request.headers.get("Authorization") || "";
  if (auth.length > 3080) return reply(fail("INVALID"));
  let body = { account: request.headers.get("X-Eclipe-Account") };
  if (path === "redeem" || path === "admin" || path === "buy") {
    const length = Number(request.headers.get("Content-Length"));
    if (!length || length > 2048) return reply(fail("INVALID"));
    try {
      body = await request.json();
      if (!body || typeof body !== "object") return reply(fail("INVALID"));
    } catch { return reply(fail("INVALID")); }
  }
  try {
    const registry = env.COSMETICS_REGISTRY.getByName("redemptions");
    return reply(await registry.redemption(path, request.headers.get("CF-Connecting-IP") || "unknown",
      auth.startsWith("Bearer ") ? auth.slice(7) : "", body));
  } catch { return reply(fail("NETWORK", 503)); }
}
