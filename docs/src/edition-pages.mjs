// The site's editions, and which page in each is the same topic: the edition switch opens it (see
// editions.ts), and the build fails when a page named here doesn't exist (scripts/check-editions.mjs).
// Paths are under the site's base, without slashes: '' is the home edition's overview.
//
// An edition joins with its entry in EDITIONS and its column in PAGES: a key of its own in the rows
// it has a page for, and rows of its own. It edits no other edition's entry or column, and no code:
// scripts/check-editions.test.mjs proves it with a dummy third edition.

/**
 * The editions, the home one first. The home edition's pages are the site's own, at the root;
 * every other edition's are under its `root`, read from its own repository when the site is built.
 * `docs` says where from (scripts/edition-source.mjs):
 *
 * - `pin`: the file in docs/ naming the release the published site shows: its `repository`,
 *   `version` and `commit`, and `publish` once a release or CI build shows it.
 * - `env`: the variable naming another docs/ folder to read, or `pinned`, or nothing (empty).
 * - `checkout`: the repository's name, for ~/Code/<checkout>/docs on a local build, and the cache
 *   (node_modules/.cache/<checkout>/) the pinned commit is fetched to.
 * - `version`: the file at the pinned commit that has to say the pin's version, and the pattern
 *   that finds it there, so a pin can't name a commit of another release.
 * - `loader`: the script in scripts/ that writes the edition's pages and sidebar.
 * - `sources`: the manifest of the edition's pages each shared concept was written from
 *   (scripts/shared-sources.mjs).
 * - `contract: 'awaiting'`: the contract (public/contract/v1.json) has no binding for the edition
 *   yet, so its captures aren't compared. While the pin doesn't say "publish", the build carries
 *   on; once it does, or once the binding is there, the build says to take this out.
 */
export const EDITIONS = [
  { id: 'java', label: 'Java', sub: 'and Kotlin', root: '' },
  {
    id: 'rust',
    label: 'Rust',
    sub: 'Cargo',
    root: 'rust',
    docs: {
      pin: 'rust-edition.json',
      env: 'MUTASTIC_RS_DOCS',
      checkout: 'mutastic-rs',
      version: { file: 'Cargo.toml', match: '^version = "(?<version>[^"]+)"' },
      loader: 'rust-docs.mjs',
      sources: 'src/shared-sources.json',
    },
  },
  {
    id: 'swift',
    label: 'Swift',
    sub: 'SwiftPM and Xcode',
    root: 'swift',
    docs: {
      pin: 'swift-edition.json',
      env: 'MUTASTIC_SWIFT_DOCS',
      checkout: 'mutastic-swift',
      version: { file: 'Cargo.toml', match: '^version = "(?<version>[^"]+)"' },
      loader: 'swift-docs.mjs',
      contract: 'awaiting',
    },
  },
];

/**
 * One row to a topic, a column to an edition: `{ java: 'getting-started/install', rust: 'rust/install' }`.
 * The switch on any page of a row opens the row's page in the edition chosen. An edition the row
 * has no column for has no page on the topic: the switch opens its overview, and says so.
 *
 * - `only: <edition>`: the topic is that edition's alone, and each other column is that edition's
 *   nearest page, one way: the switch goes there from the edition's page, and doesn't come back.
 *   The only edition's column may end in `/*`: every page under it with no row of its own.
 * - `awaiting: { edition, release }`, or a list of them: the edition's column comes with its
 *   release after `release`, the version its pin names now. Until then the switch treats the row
 *   as having no page in that edition, and the build doesn't ask for it; once the pin moves on, the
 *   build says to take `awaiting` out.
 * - `shared: <path>`: a concept every edition shares, one page at the home edition's URL, written
 *   once with edition tabs only where the editions differ. Every sidebar lists it, and on it the
 *   switch changes the sidebar and the tabs in place. `stands` names the page in each edition's
 *   docs it stands for, when there is one: the site leaves that page out (it stays in the
 *   edition's repository, for GitHub) and sends the edition's links to it here. While an edition
 *   is `awaiting` on a shared row and the docs being built don't have the page it stands for, the
 *   page shows the home edition's side to that edition too, with a note
 *   (components/RustAwaiting.astro), and the build doesn't ask for that page or its sources. Each
 *   edition's `sources` manifest has the pages its side was written from, with a fingerprint of
 *   each: the build says when one has changed since.
 */
export const PAGES = [
  { java: '', rust: 'rust', swift: 'swift' },
  { java: 'getting-started/install', rust: 'rust/install', swift: 'swift/install' },
  { java: 'getting-started/quickstart', rust: 'rust/getting-started', swift: 'swift/getting-started' },
  { java: 'concepts/operators', rust: 'rust/operators', swift: 'swift/operators' },
  // The operator families: the same in every edition, but streams and Optional, which are iterators
  // and Option and Result in Rust, iterators and optionals in Swift; Swift has no control flow's.
  { java: 'concepts/operators/conditions', rust: 'rust/operators/conditions', swift: 'swift/operators/conditions' },
  { java: 'concepts/operators/arithmetic', rust: 'rust/operators/arithmetic', swift: 'swift/operators/arithmetic' },
  { java: 'concepts/operators/returns', rust: 'rust/operators/returns', swift: 'swift/operators/returns' },
  { java: 'concepts/operators/calls', rust: 'rust/operators/calls', swift: 'swift/operators/calls' },
  { java: 'concepts/operators/arguments', rust: 'rust/operators/arguments', swift: 'swift/operators/arguments' },
  { java: 'concepts/operators/library', rust: 'rust/operators/library', swift: 'swift/operators/library' },
  { java: 'concepts/operators/streams', rust: 'rust/operators/iterators', swift: 'swift/operators/iterators' },
  { java: 'concepts/operators/optional', rust: 'rust/operators/options', swift: 'swift/operators/options' },
  { java: 'concepts/operators/control', rust: 'rust/operators/control' },
  // Any other Rust operator family's page has its counterpart in the Java edition's operators page.
  { only: 'rust', rust: 'rust/operators/*', java: 'concepts/operators' },
  // A page for each command, written in every edition from its CLI's own declarations.
  { java: 'reference/run', rust: 'rust/reference/run', swift: 'swift/reference/run' },
  { java: 'reference/verify', rust: 'rust/reference/verify', swift: 'swift/reference/verify' },
  { java: 'reference/explain', rust: 'rust/reference/explain', swift: 'swift/reference/explain' },
  { java: 'reference/ignore', rust: 'rust/reference/ignore', swift: 'swift/reference/ignore' },
  { java: 'reference/next', rust: 'rust/reference/next', swift: 'swift/reference/next' },
  { java: 'reference/baseline', rust: 'rust/reference/baseline', swift: 'swift/reference/baseline' },
  { java: 'reference/gate-open', rust: 'rust/reference/gate-open', swift: 'swift/reference/gate-open' },
  { java: 'reference/gate-check', rust: 'rust/reference/gate-check', swift: 'swift/reference/gate-check' },
  { java: 'reference/gate-close', rust: 'rust/reference/gate-close', swift: 'swift/reference/gate-close' },
  { java: 'reference/mutants', rust: 'rust/reference/mutants', swift: 'swift/reference/mutants' },
  { java: 'reference/environment', rust: 'rust/reference/environment', swift: 'swift/reference/environment' },
  { java: 'reference/reports', rust: 'rust/reference/reports' },
  { java: 'reference/schemas', rust: 'rust/reference/events' },
  { java: 'reference/errors', rust: 'rust/reference/errors' },
  { java: 'guides/configuration', rust: 'rust/reference/configuration' },
  { java: 'guides/scoping', rust: 'rust/scoping' },
  { java: 'guides/troubleshooting', rust: 'rust/troubleshooting', swift: 'swift/troubleshooting' },
  // Topics whose nearest counterpart is a page that maps back somewhere else.
  { only: 'rust', rust: 'rust/editions', java: 'getting-started/install' },
  { only: 'rust', rust: 'rust/differences-from-java', java: '' },
  { only: 'swift', swift: 'swift/differences-from-java', java: '' },
  { only: 'swift', swift: 'swift/running', java: 'guides/configuration' },
  { only: 'swift', swift: 'swift/concepts/test-runs', java: 'concepts/how-a-run-works' },
  { only: 'swift', swift: 'swift/concepts/xcode', java: 'getting-started/install' },
  // The concepts every edition shares. None has its Swift side yet: each shows its Java side to a
  // Swift reader, with a note, until Swift's docs write theirs.
  { shared: 'concepts/results', stands: { rust: 'concepts/results' }, awaiting: { edition: 'swift', release: '1.5.0' } },
  { shared: 'concepts/coverage-and-mutants', stands: { rust: 'coverage-and-mutants' }, awaiting: { edition: 'swift', release: '1.5.0' } },
  { shared: 'concepts/suggested-tests', stands: { rust: 'concepts/suggested-tests' }, awaiting: { edition: 'swift', release: '1.5.0' } },
  { shared: 'concepts/equivalence', awaiting: { edition: 'swift', release: '1.5.0' } },
  { shared: 'concepts/arid', awaiting: { edition: 'swift', release: '1.5.0' } },
  { shared: 'concepts/flaky-tests', awaiting: { edition: 'swift', release: '1.5.0' } },
  { shared: 'concepts/output', stands: { rust: 'concepts/output' }, awaiting: { edition: 'swift', release: '1.5.0' } },
  { shared: 'concepts/how-a-run-works', stands: { rust: 'concepts/how-a-run-works' }, awaiting: { edition: 'swift', release: '1.5.0' } },
  { shared: 'concepts/ids', stands: { rust: 'concepts/ids' }, awaiting: { edition: 'swift', release: '1.5.0' } },
  { shared: 'concepts/test-first', awaiting: { edition: 'swift', release: '1.5.0' } },
  { shared: 'guides/ci', awaiting: { edition: 'swift', release: '1.5.0' } },
  { shared: 'guides/test-first', stands: { rust: 'test-first' }, awaiting: { edition: 'swift', release: '1.5.0' } },
  { shared: 'guides/test-first-refactor', stands: { rust: 'test-first-refactor' }, awaiting: { edition: 'swift', release: '1.5.0' } },
  { shared: 'guides/test-first-agent', stands: { rust: 'test-first-agent' }, awaiting: { edition: 'swift', release: '1.5.0' } },
  { shared: 'reference/arid', awaiting: { edition: 'swift', release: '1.5.0' } },
];
