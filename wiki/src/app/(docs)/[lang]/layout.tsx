import { source } from '@/lib/source';
import { baseOptions, translations } from '@/lib/layout.shared';
import { i18nProvider } from 'fumadocs-ui/i18n';
import { Analytics } from "@vercel/analytics/next"
import { SpeedInsights } from "@vercel/speed-insights/next"
import { DocsLayout } from '@/components/ai/layout';
import { RootProvider } from 'fumadocs-ui/provider/next';
import { WebMCP } from '@/components/webmcp';

export default async function Layout({
  params,
  children,
}: LayoutProps<'/[lang]'>) {
  const { lang } = await params;

  return (
    <RootProvider i18n={i18nProvider(translations, lang)}>
      <DocsLayout tree={source.getPageTree(lang)} {...baseOptions(lang)}>
        {children}
      </DocsLayout>
      <WebMCP />
      <Analytics />
      <SpeedInsights />
    </RootProvider>
  );
}
