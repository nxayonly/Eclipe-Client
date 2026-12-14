# Eclipe Cosmetics Sync (Cloudflare Worker)

Free multiplayer cosmetics sync backend so Eclipe Client players can see each other's equipped Capes, Wings, Hats, Crowns, and Accessories in-game.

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
