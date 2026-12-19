# Cosmetic Shop, Coins and redemption codes

Open the gift icon on the title screen or choose **Shop** from the in-game Client Hub. Shop and Cosmetics have separate pages. Select a category and a card to try an item on your skin without changing your outfit. Use **Turn**, **Spin** or drag the preview to rotate it. Small windows have page arrows and mouse wheel navigation.

| Category | Cosmetic | Cost |
| --- | --- | --- |
| Capes | Starfall Cape | 300 Coins |
| Wings | Aurora Wings | 400 Coins |
| Hats | Kitty Headset | 180 Coins |
| Accessories | Ember Fox | 220 Coins |
| Badges | Solstice Pin | 100 Coins |
| Particles | Solar Flare | 250 Coins |
| Particles | Frost Bloom | 150 Coins |
| Particles | Celestial Aura, Shadow Aura | Redemption code only |

Select **Buy** and confirm the displayed price. The Worker checks the signed-in account, current price, existing ownership and available balance before it deducts Coins and grants the item in one transaction. **Refresh** retrieves the current balance, prices and ownership. Unlocked items also appear in their respective Cosmetics categories alongside the existing free items. For a dual aura grant, **Equip Now** uses the selected reward or defaults to Celestial Aura. One particle can be worn at a time.

The wearable catalogue is in `game-menu/src/main/resources/assets/eclipe_menu/shop-wearables.json`. Run `java scripts/ShopArt.java` from the repo root to regenerate its pixel icons and cape texture.

Coins are an Eclipe balance on this Worker. They start at zero. The client cannot mint Coins. No payment processor or external Minecraft server economy is connected.

## Manage Coins

From `cosmetics-worker`, use the existing deployment's administrator credential. Supply the player's Minecraft UUID. For a provisioned offline identity, change the account prefix to `offline:`.

```powershell
$keys = Get-Content -Raw -LiteralPath (Join-Path $HOME 'eclipe-redemption.key') | ConvertFrom-Json
$env:REDEEM_ADMIN = $keys.REDEEM_ADMIN
$uuid = (Read-Host 'Minecraft UUID').Replace('-','').ToLowerInvariant()
$account = "mc:$uuid"
node admin.mjs balance $account
$reference = Read-Host 'Unique credit reference (letters, digits, hyphens or underscores)'
node admin.mjs credit $account 250 $reference
node admin.mjs balance $account
Remove-Item Env:REDEEM_ADMIN
```

Use a new reference for each intentional credit. Reuse the same reference when retrying a credit after a network interruption. The Worker applies a reference only once. The balance command includes the last 100 wallet entries. Code redemptions remain in `history`. Change Coin prices in `prices` in `redemption.js` and redeploy the Worker. A purchase with an outdated quote fails until the player refreshes.

## Configure the existing Worker

The client uses the HTTPS origin in `RemoteCosmetics.DEFAULT_URL`. Public sync overrides never receive redemption credentials. The Worker and its existing `COSMETICS_REGISTRY` binding must be deployed on that origin. The existing `players` object and its 24-hour profiles stay separate from the permanent `redemptions` object. Keep the current KV binding and migrations.

The administrator's private deployment file is `$HOME\eclipe-redemption.key`. It contains the Ed25519 signing key pair, the HMAC key and an admin credential. Keep a private backup outside the repository. Only the public verification key belongs in `game-menu/gradle.properties`. The application never reads the deployment file. Losing or replacing the HMAC key invalidates outstanding codes and offline login keys. Replacing the signing key requires a matching client build and a fresh ownership lookup.

For a **new independent deployment only**, run `node admin.mjs keys` from this directory. It creates a new file without overwriting an existing one. Copy the printed public Gradle property to `game-menu/gradle.properties`. Update the compiled HTTPS origin for your Worker if different, then run `.\gradlew.bat build bundleLauncher` from `game-menu` and rebuild the launcher.

For the configured deployment, run these commands in PowerShell from `cosmetics-worker`. Check the signed-in Cloudflare account and the Worker name before updating the live service. The [Wrangler secret bulk command](https://developers.cloudflare.com/workers/wrangler/commands/workers/) accepts JSON on standard input.

```powershell
npx wrangler whoami
$deployment = Join-Path $HOME 'eclipe-redemption.key'
$keys = Get-Content -Raw -LiteralPath $deployment | ConvertFrom-Json
$pin = (Get-Content ../game-menu/gradle.properties | Where-Object { $_ -like 'redeemPublicKey=*' }) -replace '^redeemPublicKey=', ''
if ($keys.REDEEM_PUBLIC_KEY -cne $pin) { throw 'Deployment and client keys differ' }
Get-Content -Raw -LiteralPath $deployment | npx wrangler secret bulk
npx wrangler deploy
```

## Issue a personal code

Use the Minecraft profile UUID without dashes, in lowercase. The authenticated account ID uses the `mc:` prefix. The following commands grant nothing until the recipient redeems the generated code. The CLI prints the plaintext code once. Keep it private and retain its separate ID for activation changes.

```powershell
$env:REDEEM_ADMIN = $keys.REDEEM_ADMIN
$uuid = (Read-Host 'Your Minecraft UUID').Replace('-','').ToLowerInvariant()
$account = "mc:$uuid"
node admin.mjs issue both $account
```

Choose `particle-celestial-aura`, `particle-shadow-aura` or `both`. The default is a single use with no expiration. A limit counts distinct accounts. Each account can redeem each code once. A dual code grants only missing items. If both items are already owned it consumes no uses.

```powershell
# Optional example for up to five authenticated accounts before a UTC expiry
node admin.mjs issue particle-shadow-aura '*' 5 2030-01-01T00:00:00Z
node admin.mjs history $account
$codeId = Read-Host 'Code ID'
node admin.mjs inspect $codeId
node admin.mjs deactivate $codeId
node admin.mjs activate $codeId
```

History lists the latest 250 grants, optionally filtered by account. Deactivation prevents future redemptions. Ownership and earlier history remain intact.

Use `inspect` to check the recipient, use count and expiry. For a personal code, the Worker may also return the latest authentication failure for the claimed account within ten minutes. This diagnostic is held in memory and can come from any code submitted for that account. Confirm a successful grant with `history` and the matching code ID.

## Offline players

Eclipe derives the local UUID from the case-sensitive offline name. Use the account ID in the launcher's account record, or the UUID shown by the local game profile. An administrator must provision a separate login key after verifying the offline player's identity. The offline key authenticates one launcher identity and grants no rewards by itself. Reissuing a key replaces the previous login credential. Deliver it privately to that player.

```powershell
$uuid = (Read-Host 'Offline profile UUID').Replace('-','').ToLowerInvariant()
$account = "offline:$uuid"
$credential = node admin.mjs offline $account | ConvertFrom-Json
if ($LASTEXITCODE -ne 0 -or !$credential.key) { throw 'Offline provisioning failed' }
$game = Read-Host 'Local instance game directory'
$dir = Join-Path $game '.eclipe'
New-Item -ItemType Directory -Force -Path $dir | Out-Null
Set-Content -LiteralPath (Join-Path $dir "$uuid.key") -Value $credential.key -Encoding ascii
node admin.mjs issue both $account
Remove-Item Env:REDEEM_ADMIN
Remove-Variable keys,credential
```

New redemptions need network access. A previously verified profile can use the cached signed receipt without connecting. Offline verification cannot protect against a modified client or someone copying a local profile and its files. Keep the login key private. The online service never accepts a cache as proof of ownership.

## Service behavior and checks

- Online clients sign a single-use challenge, action, account and code with the Minecraft profile key. The Worker checks the certificate issuer, UUID, expiration and request signature. Keep `minecraft-certificate-keys.js` in sync with the `playerCertificateKeys` list from [Minecraft Services](https://api.minecraftservices.com/publickeys) when issuers rotate. Redeploy the Worker after updating the list.
- If the game has no usable certificate, it falls back to Minecraft's [session join protocol](https://c4k3.github.io/wiki.vg/Protocol_Encryption.html). The Worker checks the returned player UUID. Neither path sends a Minecraft access token or private key to the Worker. After updating the client, exit the game and launcher, then start the updated launcher so it installs the new mod.
- `POST /api/cosmetics/challenge` issues a short-lived nonce. `POST /api/cosmetics/redeem` accepts the account and code. `POST /api/cosmetics/buy` accepts the account, item and quoted price. `GET /api/cosmetics/owned` reads the account from `X-Eclipe-Account`. All three account routes require the matching bearer proof. `POST /api/cosmetics/admin` requires the administrator credential.
- Codes use 128 random bits. SQLite stores HMAC digests, reward mappings, account ownership and history. Validation and granting run inside a [synchronous storage transaction](https://developers.cloudflare.com/durable-objects/api/sqlite-storage-api/). The service allows 60 requests per IP and 10 authenticated requests per account per minute.
- Client settings, signed receipts and equipped particles persist in `config/eclipe-arcanum-menu.json`. The first-person option defaults off and only displays the ground circle when enabled. Third-person rendering includes the full effect. Local effects are excluded from public profile publishing and reading.
- Run `npm test` at the repository root with Node 22.21 or compatible Node SQLite support. Run `.\gradlew.bat build bundleLauncher` from `game-menu` for the JUnit suite and launcher resource. Rebuild textures with `java scripts/AuraTextures.java` from the root.
