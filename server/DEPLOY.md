# Deploy the backend on Fly.io (free tier)

Fly's free allowance is a monthly usage credit, so a single small machine plus a
1 GB volume stays inside it. A card is required at signup for verification.

```sh
# 1. install flyctl, then sign in / sign up
fly auth signup        # or: fly auth login

# 2. from this folder (server/)
cd server

# 3. create the app; keep the existing fly.toml when asked
fly launch --no-deploy
#    -> if the name in fly.toml is taken, pick another and update `app = "..."`

# 4. create the volume in the same region as the app
fly volumes create lifelink_data --size 1 --region bom

# 5. set the PIN pepper as a secret (never in fly.toml or the image)
fly secrets set PIN_PEPPER="some-long-random-string"

# 6. build and deploy
fly deploy

# 7. check it
fly status
curl https://<your-app>.fly.dev/api/health
```

Then open `https://<your-app>.fly.dev/console` for the dispatch console, and put
`https://<your-app>.fly.dev` as the server URL in the LIFE-LINK app
(Settings → Server URL, or build with `DEFAULT_BASE_URL`).

Notes:

- `HOST = "0.0.0.0"` and `PORT = "8080"` in `fly.toml` must stay in sync with
  `internal_port = 8080`; the container listens on `$PORT` inside.
- Keep `[[mounts]]` pointing at `/data` — the SQLite file and evidence audio are
  written there. Without the volume they are lost on every deploy.
- `auto_stop_machines = "stop"` scales to zero when idle; the first request after
  that takes a few seconds to wake the machine.
- Each deploy replaces the image but keeps `/data`, so alerts survive.
- Watch usage with `fly dashboard`; a 512 MB shared-cpu-1x machine running
  continuously is roughly within the free credit, a second machine is not.
