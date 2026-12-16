# leostar.uk

- `/` – homepage (`index.html`)
- `/flights/` – Ceiling Sky, live planes overhead (`flights/index.html`)
- `_worker.js` – Cloudflare Pages worker: serves the files and runs `/proxy`, which fetches flight data
  (adsb.lol, airplanes.live, OpenSky, postcodes.io) so the browser doesn't block it.

Hosted on Cloudflare Pages (no build step, output directory `/`). Domain leostar.uk bought at GoDaddy,
nameservers pointed at Cloudflare.

To run Ceiling Sky offline on the laptop, `ceiling-sky-server.py` still works: keep it next to a copy of
`flights/index.html` renamed `ceiling-sky.html`.
