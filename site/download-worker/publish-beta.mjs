// Puts a beta APK into beta/ for the Worker: node publish-beta.mjs <apk> <version> [notes.md]
// Then deploy with `npx wrangler deploy`. Only the newest beta is kept: the app's updater only ever wants the latest.
//
// <apk>      the signed site build, e.g. ../../app/build/outputs/apk/site/release/app-site-release.apk
// <version>  its versionName, e.g. 1.0.1 (the file is served as daanvia-1.0.1.apk)
// [notes.md] optional release notes, "**Heading**" lines and "- " items, shown by the app's update banner

import { createHash } from 'node:crypto';
import { copyFileSync, mkdirSync, readdirSync, readFileSync, rmSync, statSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';

const [apk, version, notesFile] = process.argv.slice(2);
if (!apk || !/^\d+\.\d+\.\d+$/.test(version || '')) {
  console.error('Usage: node publish-beta.mjs <apk> <version X.Y.Z> [notes.md]');
  process.exit(1);
}
if (!statSync(apk, { throwIfNoEntry: false })?.isFile()) {
  console.error(`No APK at ${apk}`);
  process.exit(1);
}

const dir = new URL('./beta/', import.meta.url).pathname.replace(/^\/([A-Za-z]:)/, '$1');
mkdirSync(dir, { recursive: true });
for (const f of readdirSync(dir)) if (f.endsWith('.apk')) rmSync(join(dir, f));

const name = `daanvia-${version}.apk`;
copyFileSync(apk, join(dir, name));
const bytes = readFileSync(join(dir, name));
const info = {
  version,
  name,
  size: bytes.length,
  sha256: createHash('sha256').update(bytes).digest('hex'),
  publishedAt: new Date().toISOString(),
  notes: notesFile ? readFileSync(notesFile, 'utf8').trim() : '',
};
writeFileSync(join(dir, 'latest.json'), JSON.stringify(info, null, 2) + '\n');
console.log(`beta/${name}: ${(info.size / 1e6).toFixed(1)} MB, sha256 ${info.sha256.slice(0, 12)}…`);
