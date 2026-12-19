import type { ComponentProps } from 'react';
import { source } from '@/lib/source';
import {
  DocsBody,
  DocsDescription,
  DocsPage,
  DocsTitle,
  MarkdownCopyButton,
  ViewOptionsPopover,
} from 'fumadocs-ui/layouts/spacious/page';
import { notFound } from 'next/navigation';
import { getMDXComponents } from '@/components/mdx';
import type { Metadata } from 'next';
import defaultMdxComponents, { createRelativeLink } from 'fumadocs-ui/mdx';
import { i18n } from '@/lib/i18n';
import { getPageImageUrl, gitConfig } from '@/lib/shared';

function localizeDocHref(href: string, locale: string | undefined): string {
  if (!href.startsWith('/') || href.startsWith('//')) return href;
  const match = /^([^?#]*)(.*)$/.exec(href);
  if (!match) return href;
  const pathname = match[1];
  const suffix = match[2] ?? '';
  const segments = pathname.split('/').filter(Boolean);
  if (segments.length > 0 && i18n.languages.some((lang) => lang === segments[0])) {
    return href;
  }
  const target = source.getPage(segments, locale ?? i18n.defaultLanguage);
  return target ? `${target.url}${suffix}` : href;
}

export default async function Page(props: PageProps<'/[lang]/[[...slug]]'>) {
  const params = await props.params;
  const page = source.getPage(params.slug, params.lang);
  if (!page) notFound();

  const { body: MDX, toc } = await page.data.load();
  const markdownUrl = page.url === '/' ? '/index.md' : `${page.url}.md`;

  const DefaultLink = defaultMdxComponents.a;
  const LocalizedLink = createRelativeLink(
    source,
    page,
    function LocalizedDocLink({ href, ...props }: ComponentProps<'a'>) {
      return (
        <DefaultLink
          href={href ? localizeDocHref(href, page.locale) : href}
          {...props}
        />
      );
    },
  );

  return (
    <DocsPage toc={toc} full={page.data.full}>
      <DocsTitle>{page.data.title}</DocsTitle>
      <DocsDescription className="mb-0">
        {page.data.description}
      </DocsDescription>
      <div className="flex flex-row items-center gap-2 border-b pb-6">
        <MarkdownCopyButton markdownUrl={markdownUrl} />
        <ViewOptionsPopover
          markdownUrl={markdownUrl}
          githubUrl={`https://github.com/${gitConfig.user}/${gitConfig.repo}/blob/${gitConfig.branch}/wiki/content/${encodeURI(page.path)}`}
        />
      </div>
      <DocsBody>
        <MDX
          components={getMDXComponents({
            // this allows you to link to other pages with relative file paths
            // and ensures root-relative doc links carry the active locale prefix
            a: LocalizedLink,
          })}
        />
      </DocsBody>
    </DocsPage>
  );
}

export async function generateStaticParams() {
  return source.generateParams();
}

export async function generateMetadata(
  props: PageProps<'/[lang]/[[...slug]]'>,
): Promise<Metadata> {
  const params = await props.params;
  const page = source.getPage(params.slug, params.lang);
  if (!page) notFound();

  return {
    title: page.data.title,
    description: page.data.description,
    openGraph: {
      images: getPageImageUrl(page).url,
    },
  };
}
