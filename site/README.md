# Daanvia website

Three parts:

| Folder | What it is | Hosted on |
| --- | --- | --- |
| `web/` | Next.js site: features, videos, how to get the app (Google Play) | Vercel (like paytsek.online) |
| `download-worker/` | Cloudflare Worker that serves the private beta APK to the developer and testers | Cloudflare Workers (free plan) |
| `video/` | Remotion project that renders the promo and tutorial videos from real app recordings | Run locally |

## Google Play and the site

Daanvia is sold on Google Play (₱99 once). The site has no download: its buttons say "Coming soon to Google Play"
until `PLAY_LIVE` in `web/lib/site.ts` is set to `true` on launch day, after which they open the Play page.
`/download`, a link shared during the beta, now lands on the site's Get section.

## The private beta

The website build ("Daanvia Beta", `./gradlew assembleSiteRelease`) is for the developer and testers only. The Worker
keeps its APK in its static assets (`download-worker/beta/`, not committed) and serves it only under a secret path;
every other address answers 404:

- `/b/<key>/`: the beta APK
- `/b/<key>/release.json`: the same beta in GitHub's release format, which the beta's own updater reads

The key is the Worker secret `BETA_KEY`. It lives in `~/.daanvia/beta.properties` (`key=…`, with the full link in a
comment), where the Android build also reads it for the updater. To share the beta, send that link privately. To cut
off everyone who has it, put a new key in both places, then rebuild and republish the beta.

Publishing a new beta:

    ./gradlew assembleSiteRelease
    cd site/download-worker
    node publish-beta.mjs ../../app/build/outputs/apk/site/release/app-site-release.apk <version> [notes.md]
    npx wrangler deploy

Only the newest beta is kept. The assets binding sends the whole file even when asked for a range, so an interrupted
download starts again instead of resuming.

Why a Worker and not a Vercel function: streaming a 15 MB file through a Vercel function counts against the Hobby
plan's 10 GB of Fast Origin Transfer, and going over pauses every project on the account. Cloudflare doesn't charge
for Worker bandwidth.

## Settings

`web/` environment variables (Vercel project settings):

- `NEXT_PUBLIC_SITE_URL`: the site's own address (your domain, once it is set up; see below), used for the canonical link, social previews, robots.txt and the sitemap

## Run locally

    cd web && npm install && npm run dev

## Deploy

    cd download-worker && npx wrangler deploy
    cd web && vercel deploy --prod

Wrangler's newest release needs Node 22.19 or later; on an older Node, `npx wrangler@4.45.0 deploy` works.

The Vercel project's root directory is `site/web`.

## Your own domain

Nothing in the code needs to change: the site reads its address from `NEXT_PUBLIC_SITE_URL` (`web/lib/site.ts`), which
feeds the canonical link, social previews, `robots.txt` and `sitemap.xml`. Until it is set, the site uses
`https://daanvia-app.vercel.app`. The app itself never links to the site, so it needs no update either.

1. Buy the domain. Cloudflare Registrar sells at cost and keeps the DNS on Cloudflare, which step 4 needs; `.com` and
   `.app` are available there (`.ph` is not).
2. Vercel › project `daanvia-app` › Settings › Domains: add the domain and its `www`, and let `www` redirect to the bare
   domain. Vercel then lists the DNS records to create (an A record for the bare domain, a CNAME for `www`); add exactly
   those at the DNS host. On Cloudflare, set both to **DNS only** (grey cloud) so Vercel can issue the HTTPS certificate.
   The old `daanvia-app.vercel.app` keeps working; in the same list it can be set to redirect to the new domain.
3. Vercel › Settings › Environment Variables: `NEXT_PUBLIC_SITE_URL=https://<domain>` for Production, then redeploy
   (`cd web && vercel deploy --prod`).
4. Check: the site opens on the domain with a padlock and `https://<domain>/sitemap.xml` lists the domain.

The privacy page (`/privacy`) is what Google Play asks for as the app's privacy policy URL. Keep it current when the
app starts sending anything new.

## Videos

`video/public/` holds trimmed screen recordings and screenshots from the emulator (not committed;
they are large). `npm run render` renders `promo`, `tut-install`, `tut-area` and `tut-bike` to `video/out/`
and writes 720p copies and posters into `web/public/media/`. Edit captions in `video/src/Promo.tsx` and
`video/src/Tutorial.tsx`; preview with `npm run studio`.

Footage was recorded on the `medium_phone` emulator with the app's demo ride and simulated GPS
fixes along EDSA; the bike display picture is the app's own live preview from Settings › Bike display.
