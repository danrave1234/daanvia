import type { NextConfig } from 'next';

const config: NextConfig = {
  // This app lives inside the Android repo; keep Next from treating a parent folder as the workspace root.
  turbopack: { root: __dirname },
  outputFileTracingRoot: __dirname,
  reactStrictMode: true,
  poweredByHeader: false,
  // /download used to stream the free beta APK. Links already shared now land on the Get section (Google Play).
  redirects: async () => [{ source: '/download', destination: '/#install', permanent: false }],
  headers: async () => [
    {
      source: '/(.*)',
      headers: [
        { key: 'X-Content-Type-Options', value: 'nosniff' },
        { key: 'Referrer-Policy', value: 'strict-origin-when-cross-origin' },
        { key: 'X-Frame-Options', value: 'DENY' },
      ],
    },
    {
      // Media URLs carry a content fingerprint (lib/media.ts), so a changed file gets a new URL.
      source: '/media/:file*',
      headers: [{ key: 'Cache-Control', value: 'public, max-age=31536000, immutable' }],
    },
  ],
};

export default config;
