/**
 * The site's public address: the custom domain once it is set up (NEXT_PUBLIC_SITE_URL in the Vercel project), the
 * Vercel address until then. Used for the canonical link, social previews, robots.txt and the sitemap.
 */
export const SITE_URL = (process.env.NEXT_PUBLIC_SITE_URL || 'https://daanvia-app.vercel.app').replace(/\/+$/, '');

/** Daanvia on Google Play, where the app is sold (₱99 once). */
export const PLAY_URL = 'https://play.google.com/store/apps/details?id=net.drave.daanvia';

/**
 * Whether the Play page is open to everyone. It isn't until the closed test ends and the app is in production; until then
 * the buttons say "Coming soon" and lead to the Get section. Set to true on launch day.
 */
export const PLAY_LIVE = false;

/** The source code. The beta APK is no longer published here: testers get it from a private link. */
export const REPO_URL = 'https://github.com/danrave1234/daanvia';

/** The support address on the store listing, also how riders ask to join the closed test. */
export const CONTACT = 'danravekeh123@gmail.com';
