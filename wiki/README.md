# God Wand Wiki

KingIronMan2011 rebuilt the wiki with Next.js and Fumadocs. English, Vietnamese and Chinese pages live in `content/`. The [Special Thanks](content/special-thanks.md) page lists the contributors and testers.

## Local setup

Run `pnpm install --frozen-lockfile` in this folder, then `pnpm dev`. Run `pnpm build` to check the production site.

The guides and search work without an API key. For optional AI chat, copy `.env.example` to `.env` if needed, set `OPENROUTER_API_KEY` and restart the server. Keep the key private.

## Vercel

Use `wiki` as the root directory and Next.js as the framework preset. Set `OPENROUTER_API_KEY` in the deployment environment to enable chat. Keep the existing project domain. Check the usage limits on the key before enabling public access.
