// The Swift edition's pages, read from mutastic-swift when the site is built, as
// scripts/edition-docs.mjs reads every edition's: what's the Swift edition's own here is its
// sidebar. Which mutastic-swift is read: MUTASTIC_SWIFT_DOCS, a docs/ folder or `pinned`, else
// the release docs/swift-edition.json pins, whose commit's Cargo.toml has to say its version; a
// release or CI build shows it only once the pin says "publish": true.
//
// Its commands come as data, docs/commands.json, written from the Swift CLI's own declarations,
// for src/pages/swift/reference/[page].astro. No shared page has a Swift side yet: each waits for
// it (`awaiting` on its row in src/edition-pages.mjs), and shows its Java side to a Swift reader,
// with a note.
import { editionLoader } from './edition-docs.mjs';

/**
 * The Swift edition's sidebar: the same groups, in the same order and under the same names, as the
 * Java and Rust editions', and the same label wherever a page is the same topic. The shared pages
 * are listed by their own path from the site's root, as mutastic-swift has none they stand for.
 */
const LAYOUT = [
  ['Getting started', [['', 'Overview'], ['install', 'Install'], ['getting-started', 'Quickstart'], ['running', 'Running on your project']]],
  ['Concepts', [
    ['/concepts/results', 'Results and the score'],
    ['/concepts/coverage-and-mutants', 'Coverage and mutants'],
    ['/concepts/suggested-tests', 'Suggested tests'],
    ['/concepts/equivalence', 'Equivalent mutants'],
    ['/concepts/arid', 'Arid mutants'],
    ['/concepts/flaky-tests', 'Flaky tests'],
    ['/concepts/output', 'Output'],
    ['/concepts/how-a-run-works', 'How a run works'],
    ['/concepts/ids', 'Mutant ids'],
    ['/concepts/test-first', 'Working test-first'],
    ['concepts/test-runs', 'How the tests are run'],
    // Until the shared Coverage and mutants page stands for it.
    ['concepts/coverage-and-mutants', 'Coverage and mutants, in Swift'],
    // Until the shared Results and Equivalent mutants pages stand for them.
    ['concepts/results', 'Results, in Swift'],
    ['concepts/equivalence', 'Equivalent mutants, in Swift'],
    ['concepts/xcode', 'Xcode projects'],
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
    ['operators/options', 'Optionals'],
  ]],
  // A page for each command from commands.json comes first, then Environment and exit codes: see
  // reference() in scripts/edition-docs.mjs.
  ['Reference', [['reference/errors', 'Errors'], ['/reference/arid', 'Arid rules']]],
  ['Guides', [
    ['/guides/test-first', 'Working test-first'],
    ['/guides/test-first-refactor', 'Working test-first: the refactor'],
    ['/guides/test-first-agent', 'Working test-first: with an agent'],
    ['/guides/ci', 'Running in CI'],
  ]],
  ['Help', [['troubleshooting', 'Troubleshooting'], ['differences-from-java', 'Differences from Java']]],
];

// The plan the Swift edition is being built to is for its contributors: it stays on GitHub.
const loader = editionLoader('swift', LAYOUT, { leftOut: ['plan.md'] });

/** The mutastic-swift docs folder to read, or undefined when there's none. */
export const source = loader.source;

/** The loader scripts/check-editions.mjs and astro.config.mjs call, as `loader` in EDITIONS names it. */
export const editionDocs = loader.editionDocs;
