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
      sources: 'src/swift-shared-sources.json',
    },
  },
  {
    id: 'blood',
    label: 'Blood',
    sub: 'pre-alpha',
    root: 'blood',
    docs: {
      pin: 'blood-edition.json',
      env: 'MUTASTIC_BLOOD_DOCS',
      checkout: 'mutastic-blood',
      version: { file: 'mutastic/report.blood', match: '^pub const VERSION: str = "(?<version>[^"]+)"' },
      loader: 'blood-docs.mjs',
      sources: 'src/blood-shared-sources.json',
    },
  },
];

/** On a shared page with no Blood side yet: see `awaiting` below. */
const BLOOD = { edition: 'blood', release: '0.1.1' };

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
  { java: '', rust: 'rust', swift: 'swift', blood: 'blood' },
  { java: 'getting-started/install', rust: 'rust/install', swift: 'swift/install', blood: 'blood/install' },
  { java: 'getting-started/quickstart', rust: 'rust/getting-started', swift: 'swift/getting-started', blood: 'blood/getting-started' },
  { java: 'concepts/operators', rust: 'rust/operators', swift: 'swift/operators', blood: 'blood/operators' },
  // The operator families: the same in every edition, but streams and Optional, which are iterators
  // and Option and Result in Rust, iterators and optionals in Swift; Swift has no control flow's.
  { java: 'concepts/operators/conditions', rust: 'rust/operators/conditions', swift: 'swift/operators/conditions', blood: 'blood/operators/conditions' },
  { java: 'concepts/operators/arithmetic', rust: 'rust/operators/arithmetic', swift: 'swift/operators/arithmetic', blood: 'blood/operators/arithmetic' },
  { java: 'concepts/operators/returns', rust: 'rust/operators/returns', swift: 'swift/operators/returns', blood: 'blood/operators/returns' },
  { java: 'concepts/operators/calls', rust: 'rust/operators/calls', swift: 'swift/operators/calls', blood: 'blood/operators/calls' },
  { java: 'concepts/operators/arguments', rust: 'rust/operators/arguments', swift: 'swift/operators/arguments', blood: 'blood/operators/arguments' },
  { java: 'concepts/operators/library', rust: 'rust/operators/library', swift: 'swift/operators/library', blood: 'blood/operators/library' },
  { java: 'concepts/operators/streams', rust: 'rust/operators/iterators', swift: 'swift/operators/iterators', blood: 'blood/operators/iterators' },
  { java: 'concepts/operators/optional', rust: 'rust/operators/options', swift: 'swift/operators/options', blood: 'blood/operators/options' },
  { java: 'concepts/operators/control', rust: 'rust/operators/control', blood: 'blood/operators/control' },
  // Any other Rust operator family's page has its counterpart in the Java edition's operators page.
  { only: 'rust', rust: 'rust/operators/*', java: 'concepts/operators' },
  // A page for each command, written in every edition from its CLI's own declarations.
  { java: 'reference/run', rust: 'rust/reference/run', swift: 'swift/reference/run', blood: 'blood/reference/run' },
  { java: 'reference/verify', rust: 'rust/reference/verify', swift: 'swift/reference/verify', blood: 'blood/reference/verify' },
  { java: 'reference/explain', rust: 'rust/reference/explain', swift: 'swift/reference/explain', blood: 'blood/reference/explain' },
  { java: 'reference/ignore', rust: 'rust/reference/ignore', swift: 'swift/reference/ignore', blood: 'blood/reference/ignore' },
  { java: 'reference/next', rust: 'rust/reference/next', swift: 'swift/reference/next', blood: 'blood/reference/next' },
  { java: 'reference/baseline', rust: 'rust/reference/baseline', swift: 'swift/reference/baseline', blood: 'blood/reference/baseline' },
  { java: 'reference/gate-open', rust: 'rust/reference/gate-open', swift: 'swift/reference/gate-open', blood: 'blood/reference/gate-open' },
  { java: 'reference/gate-check', rust: 'rust/reference/gate-check', swift: 'swift/reference/gate-check', blood: 'blood/reference/gate-check' },
  { java: 'reference/gate-close', rust: 'rust/reference/gate-close', swift: 'swift/reference/gate-close', blood: 'blood/reference/gate-close' },
  { java: 'reference/mutants', rust: 'rust/reference/mutants', swift: 'swift/reference/mutants', blood: 'blood/reference/mutants' },
  { java: 'reference/environment', rust: 'rust/reference/environment', swift: 'swift/reference/environment', blood: 'blood/reference/environment' },
  { java: 'reference/reports', rust: 'rust/reference/reports' },
  { java: 'reference/schemas', rust: 'rust/reference/events' },
  { java: 'reference/errors', rust: 'rust/reference/errors', swift: 'swift/reference/errors' },
  { java: 'guides/configuration', rust: 'rust/reference/configuration' },
  { java: 'guides/scoping', rust: 'rust/scoping' },
  { java: 'guides/troubleshooting', rust: 'rust/troubleshooting', swift: 'swift/troubleshooting', blood: 'blood/troubleshooting' },
  // Topics whose nearest counterpart is a page that maps back somewhere else.
  { only: 'rust', rust: 'rust/editions', java: 'getting-started/install' },
  { only: 'rust', rust: 'rust/differences-from-java', java: '' },
  { only: 'swift', swift: 'swift/differences-from-java', java: '' },
  { only: 'swift', swift: 'swift/running', java: 'guides/configuration' },
  { only: 'swift', swift: 'swift/concepts/xcode', java: 'getting-started/install' },
  { only: 'blood', blood: 'blood/differences', java: '' },
  { only: 'blood', blood: 'blood/running', java: 'guides/configuration' },
  { only: 'blood', blood: 'blood/concepts/test-runs', java: 'concepts/how-a-run-works' },
  { only: 'blood', blood: 'blood/equivalence', java: 'concepts/equivalence' },
  { only: 'blood', blood: 'blood/arid', java: 'reference/arid' },
  // The concepts every edition shares. None has its Blood side yet: each shows its Java side to a
  // Blood reader, with a note.
  { shared: 'concepts/results', stands: { rust: 'concepts/results', swift: 'concepts/results' }, awaiting: BLOOD },
  { shared: 'concepts/coverage-and-mutants', stands: { rust: 'coverage-and-mutants', swift: 'concepts/coverage-and-mutants' }, awaiting: BLOOD },
  { shared: 'concepts/suggested-tests', stands: { rust: 'concepts/suggested-tests', swift: 'concepts/suggested-tests' }, awaiting: BLOOD },
  { shared: 'concepts/equivalence', stands: { swift: 'concepts/equivalence' }, awaiting: BLOOD },
  { shared: 'concepts/arid', awaiting: BLOOD },
  { shared: 'concepts/flaky-tests', awaiting: BLOOD },
  { shared: 'concepts/output', stands: { rust: 'concepts/output' }, awaiting: BLOOD },
  { shared: 'concepts/how-a-run-works', stands: { rust: 'concepts/how-a-run-works', swift: 'concepts/test-runs' }, awaiting: BLOOD },
  { shared: 'concepts/ids', stands: { rust: 'concepts/ids', swift: 'concepts/ids' }, awaiting: BLOOD },
  { shared: 'concepts/test-first', awaiting: BLOOD },
  { shared: 'guides/ci', stands: { swift: 'ci' }, awaiting: BLOOD },
  { shared: 'guides/test-first', stands: { rust: 'test-first', swift: 'test-first' }, awaiting: BLOOD },
  { shared: 'guides/test-first-refactor', stands: { rust: 'test-first-refactor', swift: 'test-first-refactor' }, awaiting: BLOOD },
  { shared: 'guides/test-first-agent', stands: { rust: 'test-first-agent', swift: 'test-first-agent' }, awaiting: BLOOD },
  { shared: 'reference/arid', stands: { swift: 'arid' }, awaiting: BLOOD },
];
