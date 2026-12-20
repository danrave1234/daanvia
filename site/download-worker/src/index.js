// Daanvia private beta download, for the developer and testers only.
//
// Google Play sells Daanvia. The beta (the "site" build, which updates itself) is no longer public: its APK lives in this
// Worker's static assets (beta/, kept out of git, filled by publish-beta.mjs) and is served only under a secret path.
// Every other address answers 404, so the beta can't be found from the website, a search engine or GitHub.
//
// Routes, where KEY is the BETA_KEY secret (`wrangler secret put BETA_KEY`)
//   GET /b/KEY/                    the beta APK (attachment)
//   GET /b/KEY/daanvia-X.Y.Z.apk   the same file under its versioned name (what the app's updater downloads)
//   GET /b/KEY/release.json        the beta in GitHub's release format, read by the app's updater (AppUpdate)
//
// A Range header is passed on, but the assets binding answers with the whole file (200), so an interrupted download
// starts again rather than resuming. At 15 MB that is acceptable for a handful of testers.

const SECRET_PATH = /^\/b\/([^/]+)(\/.*)?$/;

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method !== 'GET' && request.method !== 'HEAD') {
      return new Response('Method not allowed', { status: 405, headers: { Allow: 'GET, HEAD' } });
    }
    if (url.pathname === '/robots.txt') return new Response('User-agent: *\nDisallow: /\n');

    const m = url.pathname.match(SECRET_PATH);
    if (!m || !keyMatches(decodeURIComponent(m[1]), env.BETA_KEY)) return notFound();
    const rest = m[2] || '/';

    try {
      const info = await beta(env);
      if (rest === '/release.json') return Response.json(asGitHubRelease(info, `${url.origin}/b/${m[1]}/`), { headers: privateHeaders() });
      if (rest === '/' || rest === '/daanvia.apk' || rest === `/${info.name}`) return stream(request, env, info);
      return notFound();
    } catch (err) {
      console.error(err && err.stack ? err.stack : String(err));
      return new Response('The beta is unavailable right now. Please try again in a minute.', {
        status: 503,
        headers: { 'Retry-After': '60', ...privateHeaders() },
      });
    }
  },
};

/** Constant-time comparison, so response timing can't be used to guess the key a character at a time. */
function keyMatches(given, want) {
  if (!want || !given) return false;
  const a = new TextEncoder().encode(given);
  const b = new TextEncoder().encode(want);
  return a.byteLength === b.byteLength && crypto.subtle.timingSafeEqual(a, b);
}

/** beta/latest.json, written by publish-beta.mjs: { version, name, size, sha256, publishedAt, notes }. */
async function beta(env) {
  const res = await env.BETA.fetch('https://beta.assets/latest.json');
  if (!res.ok) throw new Error(`beta/latest.json ${res.status}`);
  return res.json();
}

async function stream(request, env, info) {
  const headers = new Headers();
  const range = request.headers.get('Range');
  if (range) headers.set('Range', range);
  const asset = await env.BETA.fetch(`https://beta.assets/${info.name}`, { method: request.method, headers });
  if (!asset.ok && asset.status !== 206 && asset.status !== 416) throw new Error(`beta asset ${asset.status} for ${info.name}`);

  const out = new Headers({
    'Content-Type': 'application/vnd.android.package-archive',
    'Content-Disposition': `attachment; filename="${info.name}"`,
    'Accept-Ranges': 'bytes',
    'X-Daanvia-Version': info.version,
    'X-Content-Type-Options': 'nosniff',
    ...privateHeaders(),
  });
  for (const h of ['Content-Length', 'Content-Range', 'ETag', 'Last-Modified']) {
    const v = asset.headers.get(h);
    if (v) out.set(h, v);
  }
  return new Response(request.method === 'HEAD' ? null : asset.body, { status: asset.status, headers: out });
}

/** The fields AppUpdate.parse reads from a GitHub release, so the app's updater needs no second format. */
function asGitHubRelease(info, base) {
  return {
    tag_name: `v${info.version}`,
    body: info.notes || '',
    published_at: info.publishedAt,
    assets: [{ name: info.name, size: info.size, digest: `sha256:${info.sha256}`, browser_download_url: base + info.name }],
  };
}

function privateHeaders() {
  // The secret path must not end up in a shared cache or a search index.
  return { 'Cache-Control': 'no-store', 'X-Robots-Tag': 'noindex, nofollow' };
}

function notFound() {
  return new Response('Not found', { status: 404, headers: { 'Cache-Control': 'no-store', 'X-Robots-Tag': 'noindex, nofollow' } });
}
