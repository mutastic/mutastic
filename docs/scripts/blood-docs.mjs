// The Blood edition's pages, read from mutastic-blood when the site is built, as
// scripts/edition-docs.mjs reads every edition's: what's the Blood edition's own here is its
// sidebar. Which mutastic-blood is read: MUTASTIC_BLOOD_DOCS, a docs/ folder or `pinned`, else the
// release docs/blood-edition.json pins.
//
// Its commands come as data, docs/commands.json, written from its own `--help`. The shared pages
// have no Blood side yet, so what's particular to Blood is on its own pages.
import { editionLoader } from './edition-docs.mjs';

/** The Blood edition's sidebar: the same groups, order and labels as the other editions'. */
const LAYOUT = [
  ['Getting started', [['', 'Overview'], ['install', 'Install'], ['getting-started', 'Quickstart'], ['running', 'Running on your project']]],
  ['Concepts', [
    ['/concepts/results', 'Results and the score'],
    ['/concepts/coverage-and-mutants', 'Coverage and mutants'],
    ['/concepts/suggested-tests', 'Suggested tests'],
    ['/concepts/equivalence', 'Equivalent mutants'],
    ['equivalence', 'Equivalent mutants in Blood'],
    ['/concepts/arid', 'Arid mutants'],
    ['/concepts/flaky-tests', 'Flaky tests'],
    ['/concepts/output', 'Output'],
    ['/concepts/how-a-run-works', 'How a run works'],
    ['concepts/test-runs', 'How the tests are run'],
    ['/concepts/ids', 'Mutant ids'],
    ['/concepts/test-first', 'Working test-first'],
  ]],
  ['Operators', [
    ['operators', 'All operators'],
    ['operators/conditions', 'Conditions'],
    ['operators/arithmetic', 'Arithmetic'],
    ['operators/returns', 'Returns and errors'],
    ['operators/calls', 'Calls and writes'],
    ['operators/arguments', 'Arguments'],
    ['operators/library', 'Library functions'],
    ['operators/iterators', 'Collections'],
    ['operators/options', 'Options'],
    ['operators/control', 'Control flow'],
  ]],
  // A page for each command from commands.json comes first, then Environment and exit codes: see
  // reference() in scripts/edition-docs.mjs.
  ['Reference', [['/reference/arid', 'Arid rules'], ['arid', 'Arid rules in Blood']]],
  ['Guides', [
    ['/guides/test-first', 'Working test-first'],
    ['/guides/test-first-refactor', 'Working test-first: the refactor'],
    ['/guides/test-first-agent', 'Working test-first: with an agent'],
    ['/guides/ci', 'Running in CI'],
  ]],
  ['Help', [['troubleshooting', 'Troubleshooting'], ['differences', 'Differences from the others']]],
];

const loader = editionLoader('blood', LAYOUT);

/** The mutastic-blood docs folder to read, or undefined when there's none. */
export const source = loader.source;

/** The loader scripts/check-editions.mjs and astro.config.mjs call, as `loader` in EDITIONS names it. */
export const editionDocs = loader.editionDocs;
