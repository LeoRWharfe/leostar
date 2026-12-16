# leostar.uk

- `/` – homepage (`public/index.html`)
- `/flights/` – Ceiling Sky, live planes overhead (`public/flights/index.html`)
- `src/worker.js` – Cloudflare Worker (config in `wrangler.jsonc`): serves the files and runs `/proxy`, which fetches flight data
  (adsb.lol, airplanes.live, OpenSky, postcodes.io) so the browser doesn't block it.

Hosted as a Cloudflare Worker with static assets in `public/`, deployed on every push to main. Domain leostar.uk bought at GoDaddy,
nameservers pointed at Cloudflare.

To run Ceiling Sky offline on the laptop, `ceiling-sky-server.py` still works: keep it next to a copy of
`public/flights/index.html` renamed `ceiling-sky.html`.
