import { playerCertificateKeys } from "./minecraft-certificate-keys.js";

const bytes = new TextEncoder();
const algorithm = "RSASSA-PKCS1-v1_5";
const decode = value => Uint8Array.from(atob(value), c => c.charCodeAt(0));
const importKey = (spki, hash) => crypto.subtle.importKey("spki", spki, { name: algorithm, hash }, false, ["verify"]);
let issuers;

// Mirror Minecraft 1.21.11 ProfilePublicKey.Data.signedPayload and Authlib's
// PROFILE_KEY validator. Only Minecraft's issuer signature uses SHA-1.
export async function verifyPlayerProof(token, path, body) {
  if (token.length > 3072 || typeof body.account !== "string" || !/^mc:[0-9a-f]{32}$/.test(body.account)) return false;
  const fields = token.split(".");
  if (fields.length !== 6 || fields[0] !== "v2") return false;
  const [, nonce, time, spki, certificate, proof] = fields;
  if (!/^[0-9a-f]{40}$/.test(nonce) || !/^\d{13}$/.test(time) || Number(time) <= Date.now()) return false;
  const value = path === "owned" ? "" : path === "redeem" ? body.code
    : path === "buy" && typeof body.item === "string" && Number.isSafeInteger(body.price)
      ? body.item + ":" + body.price : null;
  if (typeof value !== "string" || value.length > 64) return false;
  try {
    const keyBytes = decode(spki);
    const signed = new Uint8Array(24 + keyBytes.length);
    signed.set(body.account.slice(3).match(/../g).map(hex => parseInt(hex, 16)));
    new DataView(signed.buffer).setBigInt64(16, BigInt(time), false);
    signed.set(keyBytes, 24);
    const issuerSignature = decode(certificate);
    issuers ??= Promise.all(playerCertificateKeys.map(key => importKey(decode(key), "SHA-1")));
    let certified = false;
    for (const issuer of await issuers) {
      if (await crypto.subtle.verify(algorithm, issuer, issuerSignature, signed)) {
        certified = true;
        break;
      }
    }
    if (!certified) return false;
    const player = await importKey(keyBytes, "SHA-256");
    const payload = ["eclipe.cosmetics.v2", path, body.account, nonce, value].join("\n");
    return await crypto.subtle.verify(algorithm, player, decode(proof), bytes.encode(payload));
  } catch {
    return false;
  }
}
