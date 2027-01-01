// docs.mutastic.io. Guides and concepts are Markdown under src/content/docs; the command
// reference is src/pages/reference, written from src/data/commands.json, which the CLI's own
// declarations produce (./gradlew :mutastic-cli:exportDocsModel), so it can't drift from them.
// The plugin API's, src/pages/reference/api, is written the same way from src/data/api.json, the
// API's own doc comments (./gradlew :mutastic-api:exportApiModel).
//
// Every release's docs stay published. scripts/build-versions.mjs builds each from its own tag,
// under its own path, and tells each build which it is through the environment:
//   DOCS_BASE      where it's served: `/` for the latest release, `/v0.3/` for an older one
//   DOCS_VERSION   the release line it describes, `0.3`; `next` for main; unset locally
//   DOCS_LATEST    the latest release line, `0.5`
//   DOCS_VERSIONS  every release line published, newest first: `0.5,0.4,0.3`
// Keep these four as they are: a release's docs are rebuilt from its tag with them for as long
// as it's published.
import { existsSync, readFileSync } from 'node:fs';
import { unified } from '@astrojs/markdown-remark';
import starlight from '@astrojs/starlight';
import { defineConfig } from 'astro/config';
import starlightLinksValidator from 'starlight-links-validator';
import starlightLlmsTxt from 'starlight-llms-txt';
import { checkEditions } from './scripts/check-editions.mjs';
import { EDITIONS } from './src/edition-pages.mjs';
import { listed } from './src/edition-table.mjs';

const base = process.env.DOCS_BASE ?? '/';
const version = process.env.DOCS_VERSION ?? '';
const latest = process.env.DOCS_LATEST ?? '';
/**
 * Anything but the latest release at the root: an older release's docs, main's, and the latest's
 * pinned copy under /v<line>/. Kept out of search engines, which should find the one at the root.
 */
const notLatest = (version !== '' && version !== latest) || base !== '/';
/**
 * Each other edition's section, by its id, when its pages are there to read: each edition's
 * loader in EDITIONS (scripts/rust-docs.mjs, scripts/swift-docs.mjs; see scripts/edition-docs.mjs).
 */
const sections = {};
for (const edition of EDITIONS.slice(1)) {
  const { editionDocs } = await import(/* @vite-ignore */ `./scripts/${edition.docs.loader}`);
  const docs = editionDocs(base);
  if (docs) sections[edition.id] = docs;
}
const loaded = sections.rust;
// The editions line up: every page the edition switch opens exists, and every edition's page has
// its place in its sidebar, as does every shared page, and no edition's page a shared concept was
// written from has changed since. A release or CI build stops when they don't.
if (Object.keys(sections).length > 0) {
  await checkEditions(sections);
}

/** Root-relative links in the Markdown, `/concepts/results/`, under this build's base path. */
/** The pages written from data, not content: each command's reference, in every edition, and the API's. */
const generatedPages = new Set(
  [
    ['reference', './src/data/commands.json'],
    ...EDITIONS.slice(1).map(({ id, root }) => [`${root}/reference`, `./src/data/${id}/commands.json`]),
  ].flatMap(([under, file]) =>
    existsSync(file)
      ? [...JSON.parse(readFileSync(file, 'utf8')).commands.map((command) => command.page), 'environment'].map(
          (page) => `/${under}/${page}/`,
        )
      : [],
  ),
);
generatedPages.add('/reference/api/');
for (const pkg of JSON.parse(readFileSync('./src/data/api.json', 'utf8')).packages) {
  for (const type of pkg.types) generatedPages.add(`/reference/api/${type.slug}/`);
}

function linksUnderBase() {
  const visit = (node) => {
    if (node.type === 'element' && node.tagName === 'a') {
      const href = node.properties?.href;
      if (typeof href === 'string' && href.startsWith('/') && !href.startsWith('//')) {
        node.properties.href = base.replace(/\/$/, '') + href;
      }
    }
    node.children?.forEach(visit);
  };
  return (tree) => visit(tree);
}

export default defineConfig({
  site: 'https://docs.mutastic.io',
  base,
  // The Rust edition's commands had one page before each had its own, and its concepts their own
  // pages before both editions shared them; any edition's page a shared concept stands for goes to
  // the shared page.
  redirects: {
    ...(loaded?.pages.has('rust/reference/run') && !loaded.pages.has('rust/reference/cli')
      ? { '/rust/reference/cli': `${base}rust/reference/run/` }
      : {}),
    ...Object.assign({}, ...Object.values(sections).map((docs) => docs.redirects)),
  },
  markdown: { processor: unified({ rehypePlugins: [linksUnderBase] }) },
  integrations: [
    starlight({
      title: 'mutastic',
      // Its own 404 page is src/content/docs/404.md, in the site's words.
      disable404Route: true,
      // Names the editions this build has, so the site's description keeps up with EDITIONS.
      description: `Mutation testing for ${listed(
        EDITIONS.filter((edition, at) => at === 0 || sections[edition.id]).map((edition) => edition.label),
      )}: finds the changes your tests don't notice, and suggests the tests that would.`,
      head: [
        ...(notLatest ? [{ tag: 'meta', attrs: { name: 'robots', content: 'noindex' } }] : []),
        // Umami, the same cookie-free analytics as mutastic.io, as its own website: counted only
        // on docs.mutastic.io itself, never on a preview. The Privacy page,
        // src/content/docs/privacy.md, says what it records: change it with it.
        {
          tag: 'script',
          attrs: {
            defer: true,
            src: 'https://umami.wazolabs.co/script.js',
            'data-website-id': 'ba6d5674-59d9-4086-93dd-b58640d3925b',
            'data-domains': 'docs.mutastic.io',
            // Nothing is sent from a browser that asks not to be tracked.
            'data-do-not-track': 'true',
          },
        },
      ],
      social: [{ icon: 'github', label: 'GitHub', href: 'https://github.com/mutastic/mutastic' }],
      editLink: { baseUrl: 'https://github.com/mutastic/mutastic/edit/main/docs/' },
      // Blood has no grammar of its own in the highlighter yet: Rust's is the nearest.
      expressiveCode: { shiki: { langAlias: { blood: 'rust' } } },
      customCss: [
        '@fontsource-variable/bricolage-grotesque',
        '@fontsource/jetbrains-mono/400.css',
        '@fontsource/jetbrains-mono/700.css',
        './src/styles/theme.css',
      ],
      components: {
        // The release these docs describe, and a way to the others.
        SiteTitle: './src/components/SiteTitle.astro',
        Banner: './src/components/Banner.astro',
        // A link back to mutastic.io beside GitHub's.
        SocialIcons: './src/components/SocialIcons.astro',
        // One edition at a time, and which edition a page is: see src/route-editions.ts.
        Sidebar: './src/components/Sidebar.astro',
        PageTitle: './src/components/PageTitle.astro',
        Pagination: './src/components/Pagination.astro',
        // A link to the Privacy page under every page's footer.
        Footer: './src/components/Footer.astro',
        // A search that opens the edition tab its result is in.
        Search: './src/components/Search.astro',
      },
      // Every link between pages, and to a heading on one, goes somewhere: the build fails
      // otherwise, where before links were checked by hand. The pages written from the CLI's and
      // the API's own declarations aren't content it can read, so links to them are left out; a
      // relative link is fine, as the home page's actions are, which work under any base.
      // Checked where the site is served from its root: a release line's copy under /vX.Y/ has
      // the same pages and links, under a base the exclusions don't name, and once failed the
      // release's whole deploy over it.
      plugins: [
        ...(base === '/'
          ? [
              starlightLinksValidator({
                errorOnRelativeLinks: false,
                exclude: ({ link }) => generatedPages.has(link.split('#')[0]),
              }),
            ]
          : []),
        starlightLlmsTxt(),
      ],
      // One edition's sidebar at a time: a group for each edition by its label (`Java`, `Rust`,
      // `Swift`), each with the same groups in the same order, then the groups every edition
      // shares. src/route-editions.ts gives each page its own edition's; without any other
      // edition's pages, the Java group is opened out.
      routeMiddleware: './src/route-editions.ts',
      sidebar: [
        {
          label: 'Java',
          items: [
            {
              label: 'Getting started',
              items: [
                { label: 'Overview', link: base },
                'getting-started/install',
                'getting-started/quickstart',
              ],
            },
            {
              label: 'Concepts',
              items: [
                'concepts/results',
                'concepts/coverage-and-mutants',
                'concepts/suggested-tests',
                'concepts/next',
                'concepts/test-first',
                'concepts/equivalence',
                'concepts/arid',
                'concepts/flaky-tests',
                'concepts/output',
                'concepts/how-a-run-works',
                'concepts/ids',
                'concepts/ghosts',
              ],
            },
            {
              label: 'Operators',
              items: [
                { label: 'All operators', slug: 'concepts/operators' },
                'concepts/operators/conditions',
                'concepts/operators/arithmetic',
                'concepts/operators/returns',
                'concepts/operators/calls',
                'concepts/operators/arguments',
                'concepts/operators/library',
                'concepts/operators/streams',
                'concepts/operators/optional',
                'concepts/operators/control',
              ],
            },
            {
              label: 'Reference',
              items: [
                { label: 'mutastic run', link: `${base}reference/run/` },
                { label: 'mutastic verify', link: `${base}reference/verify/` },
                { label: 'mutastic explain', link: `${base}reference/explain/` },
                { label: 'mutastic ignore', link: `${base}reference/ignore/` },
                { label: 'mutastic next', link: `${base}reference/next/` },
                { label: 'mutastic baseline', link: `${base}reference/baseline/` },
                { label: 'mutastic gate open', link: `${base}reference/gate-open/` },
                { label: 'mutastic gate check', link: `${base}reference/gate-check/` },
                { label: 'mutastic gate close', link: `${base}reference/gate-close/` },
                { label: 'mutastic mutants', link: `${base}reference/mutants/` },
                { label: 'mutastic init', link: `${base}reference/init/` },
                { label: 'mutastic doctor', link: `${base}reference/doctor/` },
                { label: 'Environment and exit codes', link: `${base}reference/environment/` },
                'reference/errors',
                'reference/arid',
                'reference/reports',
                'reference/compatibility',
                'reference/schemas',
                { label: 'Plugin API', link: `${base}reference/api/` },
              ],
            },
            {
              label: 'Guides',
              items: [
                'guides/build-plugins',
                'guides/scoping',
                'guides/test-first',
                'guides/test-first-refactor',
                'guides/test-first-agent',
                'guides/ci',
                'guides/configuration',
                'guides/arid-in-practice',
                'guides/plugins',
                'guides/operator-plugins',
                'guides/kotlin',
              ],
            },
            {
              label: 'Help',
              items: ['guides/troubleshooting'],
            },
          ],
        },
        ...Object.values(sections).map((docs) => docs.sidebar),
        {
          label: 'Coding agents',
          items: ['agents', 'agents/claude-code', 'agents/codex', 'agents/gate', 'agents/other-agents'],
        },
      ],
    }),
  ],
});
