'use client';
import { useEffect } from 'react';
import { useRouter } from 'fumadocs-core/framework';
import { fetchClient } from 'fumadocs-core/search/client/fetch';
import { useI18n } from 'fumadocs-ui/contexts/i18n';

interface ModelContextTool<Input> {
  name: string;
  title?: string;
  description: string;
  inputSchema?: object;
  annotations?: { readOnlyHint?: boolean };
  execute: (input: Input, options: { signal: AbortSignal }) => Promise<unknown>;
}

declare global {
  interface Document {
    /** WebMCP, see https://webmachinelearning.github.io/webmcp/ */
    modelContext?: {
      registerTool: <Input>(
        tool: ModelContextTool<Input>,
        options?: { signal?: AbortSignal },
      ) => Promise<void>;
    };
  }
}

async function fetchText(path: string, signal: AbortSignal) {
  const res = await fetch(path, { signal });
  if (!res.ok) throw new Error(`not found: ${path}`);
  return res.text();
}

/** expose the docs to AI agents in the browser */
export function WebMCP() {
  const router = useRouter();
  const { locale } = useI18n();

  useEffect(() => {
    const context = document.modelContext;
    if (!context) return;
    const controller = new AbortController();
    const options = { signal: controller.signal };
    const client = fetchClient({ locale });

    const tools: ModelContextTool<never>[] = [
      {
        name: 'search_docs',
        title: 'Search Docs',
        description:
          'Search the docs, returns matching pages and headings with their URLs',
        inputSchema: {
          type: 'object',
          properties: { query: { type: 'string' } },
          required: ['query'],
        },
        annotations: { readOnlyHint: true },
        async execute({ query }: { query: string }) {
          return client.search(query);
        },
      },
      {
        name: 'list_pages',
        title: 'List Pages',
        description:
          'List all docs pages with links to their Markdown, read them with read_page',
        annotations: { readOnlyHint: true },
        async execute(_, { signal }) {
          return fetchText('/llms.txt', signal);
        },
      },
      {
        name: 'read_page',
        title: 'Read Page',
        description:
          'Read a docs page as Markdown by its URL, or a Markdown file from list_pages',
        inputSchema: {
          type: 'object',
          properties: { url: { type: 'string' } },
          required: ['url'],
        },
        annotations: { readOnlyHint: true },
        async execute({ url }: { url: string }, { signal }) {
          // search results have the hash of a heading
          const path = url.replace(/[?#].*$/, '');
          return fetchText(
            path === '/'
              ? '/index.md'
              : /\.(md|txt)$/.test(path)
                ? path
                : `${path}.md`,
            signal,
          );
        },
      },
      {
        name: 'open_page',
        title: 'Open Page',
        description: 'Navigate to a docs page by its URL',
        inputSchema: {
          type: 'object',
          properties: { url: { type: 'string' } },
          required: ['url'],
        },
        async execute({ url }: { url: string }) {
          await router.push(url);
          return `opened ${url}`;
        },
      },
    ];

    for (const tool of tools) {
      context.registerTool(tool, options).catch((error: unknown) => {
        // the cleanup aborts pending registrations, like in Strict Mode
        if (error !== controller.signal.reason) console.error(error);
      });
    }

    return () => controller.abort();
  }, [router, locale]);

  return null;
}
