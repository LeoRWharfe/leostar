// leostar.uk — Cloudflare Pages worker.
// Serves the site's files, and at /proxy fetches flight data for Ceiling Sky (/flights)
// so the browser doesn't block it. Same job ceiling-sky-server.py did on the laptop.

const ALLOWED = new Set([
  "api.adsb.lol",
  "api.airplanes.live",
  "opensky-network.org",
  "api.postcodes.io",
]);
const UA = "CeilingSky/1.0 (leostar.uk ceiling flight display)";

function json(status, obj) {
  return new Response(JSON.stringify(obj), {
    status,
    headers: { "Content-Type": "application/json", "Cache-Control": "no-store" },
  });
}

async function proxy(request) {
  if (request.method !== "GET" && request.method !== "POST") return json(405, { error: "method not allowed" });

  // Only answer the site's own pages, so it can't be used as a proxy by other sites.
  const origin = request.headers.get("Origin");
  if (origin && new URL(origin).host !== new URL(request.url).host) return json(403, { error: "wrong origin" });

  let target;
  try {
    target = new URL(new URL(request.url).searchParams.get("u") || "");
  } catch {
    return json(400, { error: "bad url" });
  }
  if (target.protocol !== "https:" || !ALLOWED.has(target.hostname)) return json(403, { error: "host not allowed" });

  const init = {
    method: request.method,
    headers: { "User-Agent": UA, Accept: "application/json", "Content-Type": "application/json" },
  };
  if (request.method === "POST") {
    const body = await request.arrayBuffer();
    if (body.byteLength > 16384) return json(413, { error: "too large" });
    init.body = body;
  }

  try {
    const r = await fetch(target.toString(), init);
    return new Response(r.body, {
      status: r.status,
      headers: {
        "Content-Type": r.headers.get("Content-Type") || "application/json",
        "Cache-Control": "no-store",
      },
    });
  } catch (e) {
    return json(502, { error: String(e) });
  }
}

export default {
  async fetch(request, env) {
    const path = new URL(request.url).pathname;
    if (path === "/proxy") return proxy(request);
    return env.ASSETS.fetch(request);
  },
};
