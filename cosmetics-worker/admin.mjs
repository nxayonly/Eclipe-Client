import { generateKeyPairSync, randomBytes } from "node:crypto";
import { writeFileSync } from "node:fs";
import { resolve } from "node:path";
import { homedir } from "node:os";

const [, , action, ...args] = process.argv;
if (action === "keys") {
  const { privateKey, publicKey } = generateKeyPairSync("ed25519");
  const path = resolve(homedir(), "eclipe-redemption.key");
  const keys = {
    REDEEM_SIGN_KEY: privateKey.export({ type: "pkcs8", format: "der" }).toString("base64"),
    REDEEM_PUBLIC_KEY: publicKey.export({ type: "spki", format: "der" }).toString("base64"),
    REDEEM_HASH_KEY: randomBytes(32).toString("hex"),
    REDEEM_ADMIN: randomBytes(32).toString("hex"),
  };
  writeFileSync(path, JSON.stringify(keys, null, 2), { flag: "wx", mode: 0o600 });
  console.log("Private deployment file:", path, "\nGradle property: redeemPublicKey=" + keys.REDEEM_PUBLIC_KEY);
} else {
  const [value, account, limit = "1", date] = args;
  const body = action === "issue" ? { action, reward: value, account: account === "*" ? null : account,
    limit: Number(limit), expires: date ? Date.parse(date) : null } :
    action === "credit" ? { action, account: value, amount: Number(args[1]), id: args[2] } :
    ["offline", "history", "balance"].includes(action) ? { action, account: value } : { action, id: value };
  if (action === "credit" && (!value || !Number.isSafeInteger(body.amount) || body.amount <= 0 || !body.id)) {
    throw Error("credit <mc:uuid|offline:uuid> <positive whole coins> <unique reference>");
  }
  if (action === "issue" && (!account || (date && !Number.isFinite(body.expires)))) {
    throw Error("issue <particle-celestial-aura|particle-shadow-aura|both> <mc:uuid|offline:uuid|*> [limit] [ISO expiry]");
  }
  const url = new URL("/api/cosmetics/admin", process.env.ECLIPE_REDEEM_URL || "https://eclipe-cosmetics-sync.eclipeclient.workers.dev");
  if (url.protocol !== "https:" || !process.env.REDEEM_ADMIN) throw Error("HTTPS and REDEEM_ADMIN are required");
  const response = await fetch(url, { method: "POST", redirect: "error", headers: {
    Authorization: "Bearer " + process.env.REDEEM_ADMIN, "Content-Type": "application/json"
  }, body: JSON.stringify(body) });
  console.log(JSON.stringify(await response.json()));
  if (!response.ok) process.exitCode = 1;
}
