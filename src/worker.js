// leostar.uk — Cloudflare Worker.
// Serves the site's files, and at /proxy fetches flight data for Ceiling Sky (/flights)
// so the browser doesn't block it. Same job ceiling-sky-server.py did on the laptop.

const ALLOWED = new Set([
  "api.adsb.lol",
  "opensky-network.org",
  "api.postcodes.io",
]);
const CACHE_SECONDS = 4; // everyone watching shares one answer per few seconds, so the feeds are asked less
const STALE_SECONDS = 90; // if a feed is busy (429) or down, answer with its last good data instead of an error
const UA = "CeilingSky/1.0 (leostar.uk ceiling flight display)";

// The Ceiling Sky page served by a Raspberry Pi on someone's home network (http://192.168.x.x,
// http://flightpi.local, ...) also uses /proxy as its online backup, so those origins are allowed too.
function localOrigin(origin) {
  try {
    const u = new URL(origin);
    if (u.protocol !== "http:") return false;
    const h = u.hostname;
    return /^(10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.|127\.)/.test(h) || h.endsWith(".local") || h === "localhost" || !h.includes(".");
  } catch { return false; }
}
let CORS = {};   // set per request: echo a permitted local origin back
function json(status, obj) {
  return new Response(JSON.stringify(obj), {
    status,
    headers: { "Content-Type": "application/json", "Cache-Control": "no-store", ...CORS },
  });
}

async function proxy(request, ctx) {
  // Only answer the site's own pages and Ceiling Sky receivers on home networks, so other websites can't use it.
  const origin = request.headers.get("Origin");
  CORS = origin && localOrigin(origin) ? { "Access-Control-Allow-Origin": origin, "Vary": "Origin" } : {};
  if (origin && new URL(origin).host !== new URL(request.url).host && !localOrigin(origin)) return json(403, { error: "wrong origin" });
  if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: {
    ...CORS, "Access-Control-Allow-Methods": "GET, POST", "Access-Control-Allow-Headers": "Content-Type", "Access-Control-Max-Age": "86400" } });
  if (request.method !== "GET" && request.method !== "POST") return json(405, { error: "method not allowed" });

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

  const cache = caches.default;
  const fresh = new Request(target.toString(), { method: "GET" });
  const staleKey = new Request("https://stale.leostar.internal/?u=" + encodeURIComponent(target.toString()), { method: "GET" });
  const isGet = request.method === "GET";
  if (isGet) {
    const hit = await cache.match(fresh);
    if (hit) return withCors(hit);
  }
  const fallback = async (status, err) => {
    const old = isGet && (await cache.match(staleKey));
    if (old) return new Response(old.body, { headers: { "Content-Type": "application/json", "Cache-Control": "no-store", "X-Stale": "1", ...CORS } });
    return err ? json(status, { error: err }) : null;
  };
  try {
    const r = await fetch(target.toString(), init);
    if (!r.ok && (r.status === 429 || r.status >= 500)) {
      const f = await fallback(r.status, `HTTP ${r.status}`);
      if (f) return f;
    }
    const body = await r.arrayBuffer();
    const headers = { "Content-Type": r.headers.get("Content-Type") || "application/json" };
    if (isGet && r.ok) {
      ctx.waitUntil(Promise.all([
        cache.put(fresh, new Response(body, { headers: { ...headers, "Cache-Control": `public, max-age=${CACHE_SECONDS}` } })),
        cache.put(staleKey, new Response(body, { headers: { ...headers, "Cache-Control": `public, max-age=${STALE_SECONDS}` } })),
      ]));
    }
    return new Response(body, { status: r.status, headers: { ...headers, "Cache-Control": "no-store", ...CORS } });
  } catch (e) {
    return fallback(502, String(e));
  }
}

function withCors(r) {
  if (!CORS["Access-Control-Allow-Origin"]) return r;
  const n = new Response(r.body, r);
  for (const [k, v] of Object.entries(CORS)) n.headers.set(k, v);
  return n;
}

export default {
  async fetch(request, env, ctx) {
    const path = new URL(request.url).pathname;
    if (path === "/proxy") return proxy(request, ctx);
    return env.ASSETS.fetch(request);
  },
};
