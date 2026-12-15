import { createMDX } from 'fumadocs-mdx/next';

const withMDX = createMDX();

/** @type {import('next').NextConfig} */
const config = {
  agentRules: false,
  reactStrictMode: true,
  async rewrites() {
    return [
      {
        source: '/config-builder.html',
        destination: '/legacy/config-builder.html',
      },
      {
        source: '/:path*.md',
        destination: '/llms.mdx/:path*.md',
      },
      {
        source: '/:path*.txt',
        destination: '/llms.mdx/:path*.txt',
      },
    ];
  },
  serverExternalPackages: ['@takumi-rs/core'],
};

export default withMDX(config);
