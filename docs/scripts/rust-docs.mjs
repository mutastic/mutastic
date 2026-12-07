// The Rust edition's pages, read from mutastic-rs when the site is built, as
// scripts/edition-docs.mjs reads every edition's: what's the Rust edition's own here is its
// sidebar. Which mutastic-rs is read: MUTASTIC_RS_DOCS, a docs/ folder or `pinned`, else the
// release docs/rust-edition.json pins, whose commit's Cargo.toml has to say its version.
//
// Its commands come as data, docs/commands.json, written from the Rust CLI's own declarations,
// for src/pages/rust/reference/[page].astro. The shared pages show the Rust edition's output from
// its captures, copied to src/data/rust/captures/ (see components/RustOutput.astro).
import { editionLoader } from './edition-docs.mjs';

/**
 * The Rust edition's sidebar: the same groups, in the same order and under the same names, as the
 * Java edition's in astro.config.mjs, and the same label wherever a page is the same topic
 * ("Install", "Quickstart", "Results and the score"). A page this doesn't list, a new one in
 * mutastic-rs, is still shown, under "More", until it's given its place here.
 */
const LAYOUT = [
  ['Getting started', [['', 'Overview'], ['install', 'Install'], ['getting-started', 'Quickstart'], ['editions', 'Java and Rust together']]],
  // A page both editions share is listed by its mutastic-rs page, which it stands for, or by its
  // own path from the site's root when mutastic-rs has none, or the pinned release has none yet
  // (`awaiting` on its row in src/edition-pages.mjs): '/concepts/flaky-tests'.
  ['Concepts', [
    ['concepts/results', 'Results and the score'],
    ['coverage-and-mutants', 'Coverage and mutants'],
    ['concepts/suggested-tests', 'Suggested tests'],
    ['/concepts/equivalence', 'Equivalent mutants'],
    ['/concepts/arid', 'Arid mutants'],
    ['/concepts/flaky-tests', 'Flaky tests'],
    ['concepts/output', 'Output'],
    ['concepts/how-a-run-works', 'How a run works'],
    ['concepts/ids', 'Mutant ids'],
    ['concepts/next', 'Working through misses'],
    ['/concepts/test-first', 'Working test-first'],
    ['concepts/unsafe', 'Unsafe code'],
    ['concepts/profiles', 'Profiles'],
  ]],
  ['Operators', [
    ['operators', 'All operators'],
    ['operators/conditions', 'Conditions'],
    ['operators/arithmetic', 'Arithmetic'],
    ['operators/returns', 'Returns and errors'],
    ['operators/calls', 'Calls and writes'],
    ['operators/arguments', 'Arguments'],
    ['operators/library', 'Library methods'],
    ['operators/iterators', 'Iterators'],
    ['operators/options', 'Option and Result'],
    ['operators/control', 'Control flow'],
  ]],
  // A page for each command from commands.json comes first, then Environment and exit codes: see
  // reference() in scripts/edition-docs.mjs.
  ['Reference', [['reference/errors', 'Errors'], ['reference/reports', 'Report files'], ['reference/events', 'Events'], ['reference/configuration', 'Configuration'], ['/reference/arid', 'Arid rules'], ['reference/compatibility', 'Compatibility']]],
  ['Guides', [['scoping', 'Changed lines, members and shares'], ['test-first', 'Working test-first'], ['test-first-refactor', 'Working test-first: the refactor'], ['test-first-agent', 'Working test-first: with an agent'], ['/guides/ci', 'Running in CI'], ['faster-runs', 'Faster runs']]],
  ['Help', [['troubleshooting', 'Troubleshooting'], ['differences-from-java', 'Differences from Java']]],
];

const loader = editionLoader('rust', LAYOUT);

/** The mutastic-rs docs folder to read, or undefined when there's none. */
export const source = loader.source;

/** The shared pages the Rust sidebar doesn't list. */
export const sharedUnlisted = loader.sharedUnlisted;

/** The Rust edition's pages, sidebar and the rest, as scripts/edition-docs.mjs gives them. */
export const rustDocs = loader.editionDocs;

/** The loader scripts/check-editions.mjs and astro.config.mjs call, as `loader` in EDITIONS names it. */
export const editionDocs = loader.editionDocs;
