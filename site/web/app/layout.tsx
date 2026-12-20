import type { Metadata, Viewport } from 'next';
import { Figtree } from 'next/font/google';
import './globals.css';
import { SITE_URL } from '@/lib/site';

const figtree = Figtree({ subsets: ['latin'], weight: ['400', '500', '600', '700', '800'], display: 'swap', variable: '--font-figtree' });

const description =
  'Offline motorcycle navigation for the Philippines. Routes without signal, branch-level search, parking near arrival, and directions and message alerts on your QJ Motor / ATR 160 dashboard. Android app on Google Play.';

export const metadata: Metadata = {
  metadataBase: new URL(SITE_URL),
  title: { default: 'Daanvia: offline motorcycle navigation for the Philippines', template: '%s · Daanvia' },
  description,
  applicationName: 'Daanvia',
  keywords: ['motorcycle navigation', 'offline maps Philippines', 'QJ Motor', 'ATR 160', 'TFT navigation', 'Android', 'Daanvia'],
  openGraph: {
    type: 'website',
    url: SITE_URL,
    siteName: 'Daanvia',
    title: 'Daanvia: offline motorcycle navigation for the Philippines',
    description,
    locale: 'en_PH',
  },
  twitter: { card: 'summary_large_image', title: 'Daanvia', description },
  alternates: { canonical: '/' },
};

export const viewport: Viewport = {
  themeColor: '#0E151C',
  colorScheme: 'dark',
  width: 'device-width',
  initialScale: 1,
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="en" className={figtree.variable}>
      <body>{children}</body>
    </html>
  );
}
