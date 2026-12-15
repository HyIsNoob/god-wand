import type { Metadata } from 'next';
import './global.css';
import { Inter } from 'next/font/google';

const inter = Inter({
  subsets: ['latin'],
});

export const metadata: Metadata = {
  metadataBase: new URL('https://god-wand-wiki.vercel.app/'),
  title: { default: 'God Wand Wiki', template: '%s | God Wand Wiki' },
  description:
    'Player guides, server configuration, and developer documentation for the God Wand Minecraft mod.',
  icons: '/assets/god-wand-avatar.png',
};

export default function Layout({
  children,
}: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="en" className={inter.className} suppressHydrationWarning>
      <body className="flex min-h-screen flex-col">{children}</body>
    </html>
  );
}
