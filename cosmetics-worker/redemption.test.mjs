import { test, vi } from "vitest";
import assert from "node:assert/strict";
import { DatabaseSync } from "node:sqlite";
import { generateKeyPairSync, sign, verify } from "node:crypto";
import { readFileSync } from "node:fs";
import { RedemptionStore, rewards, prices, routeRedemption } from "./redemption.js";

// Test trust anchors exist only in Vitest, never in the deployed module graph.
vi.mock("./minecraft-certificate-keys.js", () => ({ playerCertificateKeys: [] }));
import { playerCertificateKeys } from "./minecraft-certificate-keys.js";

const alice = "offline:" + "a".repeat(32), bob = "offline:" + "b".repeat(32);
const { privateKey, publicKey } = generateKeyPairSync("ed25519");
const env = {
  REDEEM_SIGN_KEY: privateKey.export({ type: "pkcs8", format: "der" }).toString("base64"),
  REDEEM_PUBLIC_KEY: publicKey.export({ type: "spki", format: "der" }).toString("base64"),
  REDEEM_HASH_KEY: "h".repeat(32), REDEEM_ADMIN: "s".repeat(32)
};

async function setup() {
  const db = new DatabaseSync(":memory:");
  const storage = {
    sql: { exec(sql, ...args) {
      if (sql.includes("CREATE TABLE")) { db.exec(sql); return []; }
      return db.prepare(sql).all(...args);
    } },
    transactionSync(fn) {
      db.exec("BEGIN");
      try { const result = fn(); db.exec("COMMIT"); return result; }
      catch (e) { db.exec("ROLLBACK"); throw e; }
    }
  };
  const store = new RedemptionStore(storage);
  const admin = (action, data) => store.handle(env, "admin", "admin", env.REDEEM_ADMIN, { action, ...data });
  const keys = {};
  for (const account of [alice, bob]) keys[account] = (await admin("offline", { account })).key;
  const redeem = (code, account = alice) => store.handle(env, "redeem", account, keys[account], { code, account });
  const issue = (reward, data) => admin("issue", { reward, ...data });
  return { db, storage, store, keys, admin, issue, redeem };
}

test("the shop catalogue matches the game and keeps code rewards out of Coin pricing", () => {
  const catalog = JSON.parse(readFileSync(new URL(
    "../game-menu/src/main/resources/assets/eclipe_menu/particle-cosmetics.json", import.meta.url), "utf8"));
  const wearables = JSON.parse(readFileSync(new URL(
    "../game-menu/src/main/resources/assets/eclipe_menu/shop-wearables.json", import.meta.url), "utf8"));
  const items = [...catalog.map(p => "particle-" + p.id), ...wearables.map(w => w.id)];
  for (const {id} of wearables) assert.ok(Object.hasOwn(prices, id));
  for (const id of [...rewards, ...Object.keys(prices)]) assert.equal(items.filter(item => id === item).length, 1);
  for (const id of rewards) assert.ok(!Object.hasOwn(prices, id));
  for (const cost of Object.values(prices)) assert.ok(Number.isSafeInteger(cost) && cost > 0);
});

test("purchased wearables and redeemed particles share the same account receipt", async () => {
  const { store, keys, admin, issue, redeem } = await setup();
  const wearables = Object.entries(prices).filter(([id]) => !id.startsWith("particle-"));
  const amount = wearables.reduce((total, [, cost]) => total + cost, 0);
  await admin("credit", { account: alice, amount, id: "outfit" });
  await redeem((await issue("both", { account: alice })).code);
  for (const [item, price] of wearables) {
    const result = await store.handle(env, "buy", "local", keys[alice], { account: alice, item, price });
    assert.deepEqual(result.unlocked, [item]);
  }
  const receipt = await store.handle(env, "owned", "local", keys[alice], { account: alice });
  assert.deepEqual(receipt.owned, [...rewards, ...wearables.map(([id]) => id)].sort());
  assert.equal(receipt.coins, 0);
  assert.deepEqual(store.owned(bob), []);
  assert.ok(verify(null, Buffer.from([alice, ...receipt.owned].join("|")), publicKey, Buffer.from(receipt.signature,"base64")));
});

test("a failed ownership write rolls back a Coin debit and the same purchase can be retried", async () => {
  const { db, store, admin, keys } = await setup();
  const item = Object.keys(prices)[1], price = prices[item];
  await admin("credit", { account: alice, amount: price, id: "test-rollback" });
  const buy = () => store.handle(env, "buy", "ip", keys[alice], { account: alice, item, price });
  db.exec("CREATE TRIGGER unavailable BEFORE INSERT ON ownership BEGIN SELECT RAISE(ABORT,'unavailable'); END");
  await assert.rejects(buy, /unavailable/);
  assert.equal(store.balance(alice), price);
  assert.deepEqual(store.owned(alice), []);
  db.exec("DROP TRIGGER unavailable");
  assert.deepEqual((await buy()).unlocked, [item]);
  assert.equal(store.balance(alice), 0);
});

test("Coin purchases are atomic, account bound and separate from code-only auras", async () => {
  const { store, storage, keys, admin, issue, redeem } = await setup();
  const [item, other] = Object.keys(prices);
  const credit = { account: alice, amount: prices[item], id: "test-001" };
  const buy = (id, price = prices[id], account = alice) =>
    store.handle(env, "buy", "test", keys[alice], { account, item: id, price, coins: 999999 });
  assert.equal((await buy(item)).error, "COINS");
  assert.equal((await store.handle(env, "admin", "test", keys[alice], { action: "credit", ...credit })).status, 403);
  assert.equal((await admin("credit", { ...credit, amount: -1 })).error, "INVALID");
  assert.equal((await admin("credit", credit)).credited, credit.amount);
  assert.equal((await admin("credit", credit)).credited, 0);
  assert.equal((await admin("credit", { ...credit, account: bob })).error, "DUPLICATE");
  for (const id of rewards) assert.equal((await buy(id, 1)).error, "INVALID");
  assert.equal((await issue(item)).error, "INVALID");
  assert.equal((await buy(item, 0)).error, "PRICE");
  assert.equal((await buy(item, prices[item], bob)).error, "ACCOUNT");
  const results = await Promise.all([buy(item), buy(item)]);
  assert.equal(results.filter(r => r.error === "OWNED").length, 1);
  const purchase = results.find(r => !r.error);
  assert.equal(purchase.coins, 0);
  assert.deepEqual(purchase.unlocked, [item]);
  assert.ok(verify(null, Buffer.from(alice + "|" + item), publicKey, Buffer.from(purchase.signature, "base64")));
  assert.equal((await buy(other)).error, "COINS");
  assert.equal((await admin("balance", { account: alice })).entries.length, 2);
  assert.deepEqual((await redeem((await issue("both")).code)).unlocked, rewards);
  const restored = new RedemptionStore(storage);
  assert.deepEqual(restored.owned(alice), [...rewards, item].sort());
  assert.deepEqual(restored.owned(bob), []);
});

test("failures never grant, activation, account, expiry, duplicate, limit and signed persistence", async () => {
  const { db, storage, store, keys, admin, issue, redeem } = await setup();
  const a = await issue(rewards[0], { account: alice });
  assert.equal((await redeem("invalid")).error, "INVALID");
  assert.equal((await redeem(a.code, bob)).error, "ACCOUNT");
  await admin("deactivate", a);
  assert.equal((await redeem(a.code)).error, "INVALID");
  await admin("activate", a);
  const expired = await issue(rewards[1]);
  db.prepare("UPDATE codes SET expires=1 WHERE id=?").run(expired.id);
  assert.equal((await redeem(expired.code)).error, "EXPIRED");
  assert.deepEqual(store.owned(alice), []);
  assert.deepEqual(store.owned(bob), []);
  const result = await redeem(" " + a.code.toLowerCase());
  assert.deepEqual(result.unlocked, [rewards[0]]);
  assert.equal((await redeem(a.code)).error, "DUPLICATE");
  assert.equal((await redeem((await issue(rewards[0])).code)).error, "OWNED");
  const both = await issue("both");
  assert.deepEqual((await redeem(both.code)).unlocked, [rewards[1]]);
  assert.equal((await redeem(both.code, bob)).error, "LIMIT");
  const fresh = new RedemptionStore(storage);
  const receipt = await fresh.handle(env, "owned", "new", keys[alice], { account: alice });
  assert.deepEqual(receipt.owned, rewards);
  assert.ok(verify(null, Buffer.from([alice, ...rewards].join("|")), publicKey, Buffer.from(receipt.signature, "base64")));
  assert.equal((await admin("history")).entries.length, 2);
});

test("shadow-only code, rejected admin inputs and competing accounts for the last grant", async () => {
  const { issue, store, redeem, admin, keys } = await setup();
  assert.equal((await issue("unknown")).error, "INVALID");
  assert.equal((await issue("both", { limit: 0 })).error, "INVALID");
  assert.equal((await issue("both", { expires: 1 })).error, "INVALID");
  assert.equal((await issue("both", { account: "mc:someone" })).error, "ACCOUNT");
  const { code } = await issue(rewards[1]);
  const results = await Promise.all([redeem(code), redeem(code, bob)]);
  assert.equal(results.filter(r => r.error === "LIMIT").length, 1);
  assert.deepEqual([...store.owned(alice), ...store.owned(bob)], [rewards[1]]);
  const replacement = await admin("offline", { account: alice });
  assert.notEqual(replacement.key, keys[alice]);
  assert.equal((await redeem("anything")).error, "ACCOUNT");
});

test("atomic rollback, racing grants and configurable limits", async () => {
  const { db, store, issue, redeem } = await setup();
  const { code } = await issue("both", { limit: 2 });
  db.exec("CREATE TRIGGER abort_history BEFORE INSERT ON history BEGIN SELECT RAISE(ABORT,'stop'); END");
  await assert.rejects(redeem(code));
  assert.deepEqual(store.owned(alice), []);
  db.exec("DROP TRIGGER abort_history");
  const results = await Promise.all([redeem(code), redeem(code), redeem(code, bob)]);
  assert.equal(results.filter(r => r.error === "DUPLICATE").length, 1);
  assert.deepEqual(store.owned(bob), rewards);
  assert.deepEqual(store.owned(alice), rewards);
});

test("certified player key binds UUID, expiry, nonce, action and reward code", async () => {
  const { store, issue, admin } = await setup();
  const issuer = generateKeyPairSync("rsa", { modulusLength: 2048 });
  const player = generateKeyPairSync("rsa", { modulusLength: 2048 });
  const spki = key => key.export({ type: "spki", format: "der" });
  playerCertificateKeys.push(spki(issuer.publicKey).toString("base64"));
  const uuid = "a1".repeat(16), account = "mc:" + uuid;
  const { code, id } = await issue("both", { account });
  const proof = async (expires = Date.now() + 30000, signer = issuer, operation = "redeem", payload = code) => {
    const { nonce } = await store.handle(env, "challenge", "ip", "", {});
    const key = spki(player.publicKey);
    const millis = Buffer.alloc(8);
    millis.writeBigInt64BE(BigInt(expires));
    const cert = sign("RSA-SHA1", Buffer.concat([Buffer.from(uuid, "hex"), millis, key]), signer.privateKey);
    const data = Buffer.from(["eclipe.cosmetics.v2",operation,account,nonce,payload].join("\n"));
    const signature = sign("RSA-SHA256", data, player.privateKey);
    return ["v2", nonce, expires, ...[key,cert,signature].map(part => part.toString("base64"))].join(".");
  };
  const send = (token, who = account, value = code, path = "redeem") =>
    store.handle(env, path, "ip", token, { code: value, account: who });
  assert.equal((await send(await proof(), "mc:" + "b".repeat(32))).error, "PROOF");
  assert.equal((await send(await proof(Date.now() - 1))).error, "PROOF");
  assert.equal((await send(await proof(undefined, player))).error, "PROOF");
  assert.equal((await send(await proof(), account, "ANOTHER")).error, "PROOF");
  assert.equal((await send(await proof(), account, code, "owned")).error, "PROOF");
  assert.equal((await admin("inspect", { id })).uses, 0);
  const token = await proof();
  assert.deepEqual((await send(token)).unlocked, rewards);
  assert.equal((await send(token)).error, "PROOF");
  assert.equal((await admin("inspect", { id })).uses, 1);
  assert.equal((await send(await proof())).error, "DUPLICATE");
  const item = Object.keys(prices)[0], price = prices[item];
  const signBuy = () => proof(undefined, issuer, "buy", item + ":" + price);
  await admin("credit", { account, amount: price, id: "first" });
  assert.equal((await store.handle(env, "buy", "ip", await signBuy(), { account, item, price: 1 })).error, "PROOF");
  assert.deepEqual((await store.handle(env, "buy", "ip", await signBuy(), { account, item, price })).unlocked, [item]);
});

test("Minecraft redemption uses the Worker-compatible session request and fails closed on upstream errors", async () => {
  const { store, issue } = await setup();
  const uuid = "2".repeat(32), account = "mc:" + uuid;
  const { code } = await issue("both", { account });
  const login = async () => {
    const { nonce } = await store.handle(env, "challenge", "ip", "", {});
    return store.handle(env, "redeem", "ip", "User:" + nonce, { account, code });
  };
  const session = vi.spyOn(globalThis, "fetch");
  try {
    session.mockResolvedValueOnce(new Response(null, { status: 204 }));
    assert.equal((await login()).error, "ACCOUNT");
    assert.equal(session.mock.calls[0][1].redirect, "manual");
    assert.match(session.mock.calls[0][0], /^https:\/\/sessionserver\.mojang\.com\/session\/minecraft\/hasJoined\?username=User&serverId=[a-f0-9]{40}$/);
    session.mockResolvedValueOnce(new Response(null, { status: 302 }));
    assert.equal((await login()).upstreamStatus, 302);
    session.mockRejectedValueOnce(new TypeError("upstream unavailable"));
    assert.equal((await login()).reason, "fetch");
    session.mockResolvedValueOnce(new Response(null, { status: 429 }));
    assert.equal((await login()).error, "RATE");
    assert.deepEqual(store.owned(account), []);
    session.mockResolvedValueOnce(Response.json({ id: uuid, name: "User" }));
    assert.deepEqual((await login()).unlocked, rewards);
  } finally { session.mockRestore(); }
});

test("single-use challenge, session identity, offline impersonation and rate limits", async () => {
  const { store, keys, redeem } = await setup();
  const call = (path, token, account, verify) => store.handle(env, path, "ip", token, { account }, verify);
  assert.equal((await call("admin", "bad")).status, 403);
  assert.equal((await call("owned", keys[alice], bob)).status, 403);
  const { nonce } = await call("challenge");
  const uuid = "1".repeat(32);
  const login = () => call("owned", "User:" + nonce, "mc:" + uuid, async () => uuid);
  assert.deepEqual((await login()).owned, []);
  assert.equal((await login()).status, 403);
  for (let i = 0; i < 10; i++) await redeem("invalid");
  assert.equal((await redeem("invalid")).status, 429);
  const url = new URL("https://example.org/api/cosmetics/owned");
  const response = await routeRedemption(new Request(url), {}, url);
  assert.equal(response.status, 503);
});
