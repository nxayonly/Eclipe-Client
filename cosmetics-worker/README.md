# Eclipe Cosmetics Sync (Cloudflare Worker)

The existing registry publishes equipped cosmetics. Shop items stay local to the player's client. Follow [Cosmetic Shop, Coins and redemption codes](REDEMPTION.md) to manage balances, issue codes and configure the ownership service on this Worker. Keep the existing KV namespace when updating an installed Worker.

## Deploy (2 minutes, free tier)
1. Install Wrangler or use `npx`:
   ```powershell
   cd cosmetics-worker
   npx wrangler login
   npx wrangler kv namespace create COSMETICS_KV
   ```
2. Copy the `id` printed by `wrangler` into `wrangler.toml`.
3. Deploy:
   ```powershell
   npx wrangler deploy
   ```
4. Copy your `https://eclipe-cosmetics-sync.<your-subdomain>.workers.dev` URL and set it as `ECLIPE_COSMETICS_URL` (or in `RemoteCosmetics.DEFAULT_URL`).
