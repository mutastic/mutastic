// Fails the build when the editions' pages don't line up, every edition against the one table,
// src/edition-pages.mjs: a page the edition switch would open that doesn't exist, a row the table
// can't be read by (a column for no edition, a page in two rows), a shared concept that doesn't
// exist or stands for an edition's page that doesn't, an edition's page with no place in its
// sidebar (LAYOUT in its loader, scripts/rust-docs.mjs for Rust), or a shared page its sidebar
// doesn't list. Each would otherwise pass unnoticed: the switch would fall back to an overview, an
// edition's page would sit under "More", and a shared page would be in one sidebar only. It also
// fails when a page a shared concept's side for an edition was written from has changed since (its
// `sources` manifest, see scripts/shared-sources.mjs). A row still waiting for an edition's side
// (`awaiting`) is spared that, and the page it stands for, while the edition's pin is the release
// it names, and fails once it isn't. It also fails where an edition's captured output differs in
// shape from the reference edition's and the contract records no difference for it, or records one
// that now matches (scripts/compare-captures.mjs), and where an edition has no binding in the
// contract, unless its entry says the binding is to come (`contract: 'awaiting'`) and its docs
// aren't published yet.
// A release or CI build (DOCS_VERSION set) stops; a local one says what's wrong and carries on, so
// a page being written can be read.
//
// Run on its own, it checks every edition's docs a build would read, without building the site,
// and exits 1 with what's wrong; with --stale, it prints only the shared pages whose sources
// changed, one to a line, the pages `npm run stamp-shared --` takes. scripts/release-check.sh and
// scripts/docs-pin-rust.sh run it at the pin:
//
//   MUTASTIC_RS_DOCS=pinned node docs/scripts/check-editions.mjs [--stale]
//
// scripts/check-editions.test.mjs proves a third edition joins with its entry and its column alone.
import { existsSync, readdirSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  awaitingOf,
  awaits,
  columnsOf,
  homeOf,
  isPattern,
  listed,
  SHIPPED,
  sharedPaths,
  sharedRows,
  topicRows,
} from '../src/edition-table.mjs';
import { captureProblems } from './compare-captures.mjs';
import { load } from './contract.mjs';
import { pinnedVersion, readPin } from './edition-source.mjs';
import { readManifest, staleSources } from './shared-sources.mjs';

const content = fileURLToPath(new URL('../src/content/docs/', import.meta.url));
const commands = fileURLToPath(new URL('../src/data/commands.json', import.meta.url));
const TABLE = 'src/edition-pages.mjs';

/** Every page of the home edition, and the pages every edition shares, as paths: `concepts/results`. */
export async function homePages(table = SHIPPED) {
  const roots = new Set(table.editions.slice(1).map((edition) => edition.root));
  const paths = new Set(['', 'reference/environment', 'reference/api']);
  const walk = (under) => {
    for (const entry of readdirSync(join(content, under), { withFileTypes: true })) {
      const path = under === '' ? entry.name : `${under}/${entry.name}`;
      if (entry.isDirectory()) {
        if (!roots.has(path)) walk(path);
      } else if (/\.mdx?$/.test(entry.name)) {
        paths.add(path.replace(/\.mdx?$/, '').replace(/(^|\/)index$/, ''));
      }
    }
  };
  walk('');
  if (existsSync(commands)) {
    const { default: model } = await import(/* @vite-ignore */ commands, { with: { type: 'json' } });
    for (const command of model.commands) paths.add(`reference/${command.page}`);
  }
  return paths;
}

/** The labels of the home edition and every edition loaded, `Java and Rust`. */
function named(loaded, table) {
  const ids = new Set([homeOf(table).id, ...Object.keys(loaded)]);
  return listed(table.editions.filter((edition) => ids.has(edition.id)).map((edition) => edition.label));
}

/**
 * Fails, or warns on a local build, when the editions don't line up.
 *
 * @param {Record<string, object>} loaded  each edition's docs in this build but the home one's, by
 *   its id, as its loader returns them: `pages` (every page's path, `rust/concepts/unsafe`),
 *   `unplaced` (pages its sidebar's layout doesn't list), `shared` (pages a shared page stands for
 *   that its docs don't have), `dir` (the docs folder read), `unlisted` (shared pages its sidebar
 *   doesn't list) and `awaiting` (shared pages still waiting for its side)
 */
export async function checkEditions(loaded, table = SHIPPED) {
  const problems = await editionProblems(loaded, table);
  if (problems.length === 0) return;
  const message = `The ${named(loaded, table)} editions don't line up:\n  - ${problems.join('\n  - ')}`;
  if (process.env.DOCS_VERSION) throw new Error(message);
  console.warn(`[check-editions] ${message}`);
}

/**
 * What checkEditions finds wrong, each as a sentence. `home` is the home edition's pages,
 * `contract` the editions' contract, `pinned` each edition's pinned version, and `published`
 * whether its pin says "publish", by its id: a test hands in its own.
 */
export async function editionProblems(
  loaded,
  table = SHIPPED,
  {
    home = undefined,
    contract = load(),
    pinned = (id) => pinnedVersion(id, table),
    published = (id) => readPin(id, table)?.publish === true,
  } = {},
) {
  const editions = new Map(table.editions.map((edition) => [edition.id, edition]));
  const homeId = homeOf(table).id;
  const pages = new Map([[homeId, home ?? (await homePages(table))]]);
  for (const [id, docs] of Object.entries(loaded)) pages.set(id, docs.pages);
  const label = (id) => editions.get(id)?.label ?? id;
  const problems = [...tableProblems(table)];
  const need = (id, path, why) => {
    if (!pages.get(id).has(path)) problems.push(`the ${label(id)} page '/${path}' ${why} doesn't exist`);
  };
  for (const row of topicRows(table)) {
    // A column waiting for a later release isn't asked for, nor a pattern, which names no one page.
    const asked = columnsOf(row, table).filter((id) => !awaits(row, id) && !isPattern(row[id]));
    for (const id of asked) {
      if (!pages.has(id)) continue; // that edition's docs aren't in this build
      const others = asked.filter((other) => other !== id).map((other) => `'/${row[other]}'`);
      const why =
        row.only === undefined && others.length > 0
          ? `(paired with ${listed(others)} in ${TABLE})`
          : `named in ${TABLE}`;
      need(id, row[id], why);
    }
  }
  // A shared page is one page, at the home edition's URL, so it needs no pair.
  for (const page of sharedPaths(table)) {
    if (!pages.get(homeId).has(page)) problems.push(`the shared page '/${page}' named in ${TABLE} doesn't exist`);
  }
  for (const [id, docs] of Object.entries(loaded)) {
    const { checkout, loader } = editions.get(id)?.docs ?? {};
    for (const page of docs.shared ?? []) {
      problems.push(`the ${label(id)} page '${page}' a shared page stands for (${TABLE}) isn't in ${checkout}`);
    }
    for (const page of docs.unplaced ?? []) {
      problems.push(`the ${label(id)} page '/${page}' has no place in the ${label(id)} sidebar: add it to LAYOUT in scripts/${loader}`);
    }
    for (const page of docs.unlisted ?? []) {
      problems.push(`the shared page '/${page}' isn't in the ${label(id)} sidebar: add '/${page}' to LAYOUT in scripts/${loader}, where the ${label(homeId)} sidebar has it`);
    }
  }
  problems.push(...awaitingProblems(loaded, table, pinned));
  for (const [id, docs] of Object.entries(loaded)) {
    if (editions.get(id)?.docs?.sources !== undefined) problems.push(...sharedSources(id, docs.dir, docs.awaiting, table));
  }
  // An edition with no binding yet says so (`contract: 'awaiting'`), and is spared only while its
  // docs aren't published: its captures have nothing to be compared by until then.
  for (const [id, edition] of editions) {
    const bound = Object.hasOwn(contract.editions, id);
    const waiting = edition.docs?.contract === 'awaiting';
    if (bound && waiting) {
      problems.push(`the ${label(id)} edition has a binding in public/contract/v1.json now: take contract: 'awaiting' out of its entry in EDITIONS (${TABLE}), so its captures are compared`);
    } else if (!bound && !waiting) {
      problems.push(`the ${label(id)} edition (EDITIONS in ${TABLE}) has no binding in public/contract/v1.json`);
    } else if (!bound && published(id)) {
      problems.push(`the ${label(id)} docs are published (${editions.get(id).docs.pin} says "publish": true), and public/contract/v1.json has no ${label(id)} binding to compare its captures with: add the binding, then take contract: 'awaiting' out of its entry in EDITIONS (${TABLE})`);
    }
  }
  // Each edition's captured output, paired by scenario and masked, against the reference's and the
  // contract's record.
  for (const [id, docs] of Object.entries(loaded)) {
    if (docs.dir !== undefined && Object.hasOwn(contract.editions, id)) problems.push(...captureProblems(docs.dir, id, contract));
  }
  return problems;
}

/** What makes the table unreadable: a key for no edition, an `only` or `awaiting` for none of the row's, a page in two rows. */
export function tableProblems(table = SHIPPED) {
  const ids = table.editions.map((edition) => edition.id);
  const problems = [];
  const where = (row) => `the row ${JSON.stringify(row)} in ${TABLE}`;
  const leads = new Map(ids.map((id) => [id, new Map()]));
  const shared = new Set();
  for (const row of table.pages) {
    const keys = Object.keys(row).filter((key) => !['only', 'awaiting', 'shared', 'stands'].includes(key));
    for (const key of keys) if (!ids.includes(key)) problems.push(`${where(row)} has a column '${key}', which isn't an edition in EDITIONS`);
    const columns = columnsOf(row, table);
    for (const { edition, release } of awaitingOf(row)) {
      if (!ids.includes(edition)) problems.push(`${where(row)} awaits '${edition}', which isn't an edition in EDITIONS`);
      else if (row.shared === undefined && !columns.includes(edition)) problems.push(`${where(row)} awaits ${edition}, and has no column for it`);
      if (typeof release !== 'string') problems.push(`${where(row)} awaits ${edition} with no release: the version its pin names now`);
    }
    if (row.shared !== undefined) {
      if (columns.length > 0 || row.only !== undefined) problems.push(`${where(row)} is a shared concept and a topic: give it 'stands', not columns`);
      for (const id of Object.keys(row.stands ?? {})) if (!ids.includes(id)) problems.push(`${where(row)} stands for a page of '${id}', which isn't an edition in EDITIONS`);
      if (shared.has(row.shared)) problems.push(`the shared page '/${row.shared}' has two rows in ${TABLE}`);
      shared.add(row.shared);
      continue;
    }
    if (row.only !== undefined && !columns.includes(row.only)) problems.push(`${where(row)} is ${row.only}'s only, and has no column for it`);
    if (columns.length < 2) problems.push(`${where(row)} names one edition's page: a page with no counterpart needs no row`);
    for (const id of columns) {
      if (isPattern(row[id]) && row.only !== id) problems.push(`${where(row)} has the pattern '${row[id]}' for ${id}, which only the row's own edition (only: ${id}) may have`);
      if (row.only !== undefined && row.only !== id) continue; // a nearest page, one way: it leads nowhere
      const seen = leads.get(id);
      if (seen?.has(row[id])) problems.push(`the ${id} page '/${row[id]}' leads from two rows in ${TABLE}: the switch can follow one`);
      seen?.set(row[id], row);
    }
  }
  return problems;
}

/** Each row waiting for an edition whose pin has moved on from the release it names. */
function awaitingProblems(loaded, table, pinned) {
  const problems = [];
  for (const row of table.pages) {
    for (const { edition, release } of awaitingOf(row)) {
      if (!Object.hasOwn(loaded, edition)) continue;
      const pin = pinned(edition);
      if (release === pin) continue;
      const label = table.editions.find((e) => e.id === edition)?.label ?? edition;
      const page = row.shared ?? row[homeOf(table).id] ?? row[columnsOf(row, table).find((id) => id !== edition)];
      const what = row.shared === undefined ? ` for '/${row[edition]}'` : '';
      problems.push(`'/${page}' waits in ${TABLE}${what} in the ${label} release after ${release}, and the pin is ${pin} now: take its awaiting out`);
    }
  }
  return problems;
}

/** Each source of a shared page that changed in `edition`'s docs at `dir`, as staleSources gives it. */
function staleShared(edition, dir, awaiting = [], table = SHIPPED) {
  const shared = new Set(sharedPaths(table));
  const file = table.editions.find((e) => e.id === edition)?.docs?.sources;
  if (file === undefined) return [];
  // A page waiting for the edition's side has none in these docs yet: its sources are the next release's.
  return staleSources(dir, file).filter(({ page, gone }) => shared.has(page) && !(gone && awaiting.includes(page)));
}

/** Each shared page whose sources in `edition`'s docs changed since it was written, or that has none recorded. */
function sharedSources(edition, dir, awaiting = [], table = SHIPPED) {
  const { label, docs } = table.editions.find((e) => e.id === edition);
  const manifest = readManifest(docs.sources);
  const shared = new Set(sharedRows(table).map((row) => row.shared));
  const problems = [];
  for (const page of shared) {
    if (!manifest[page]) problems.push(`the shared page '/${page}/' names no ${label} sources in ${docs.sources}`);
  }
  for (const page of Object.keys(manifest)) {
    if (!shared.has(page)) problems.push(`'${page}' in ${docs.sources} isn't a shared page (a shared row in ${TABLE})`);
  }
  if (dir === undefined) return problems;
  const stale = staleShared(edition, dir, awaiting, table);
  for (const { page, source, commit, gone } of stale) {
    const file = `docs/${source.split('#')[0]}`;
    const what = source.includes('#') ? `the section '#${source.split('#')[1]}' of ${file}` : file;
    const diff = commit ? `; see what changed: git -C ~/Code/${docs.checkout} diff ${commit.slice(0, 7)} -- ${file}` : '';
    problems.push(
      gone
        ? `the shared page '/${page}/' was written from ${docs.checkout}'s ${what}, which isn't there any more${diff}`
        : `the shared page '/${page}/' was written from ${docs.checkout}'s ${what}, which has changed since${diff}`,
    );
  }
  if (stale.length > 0) {
    const pages = [...new Set(stale.map(({ page }) => page))].join(' ');
    problems.push(`once the shared page says what ${docs.checkout} now does, record its sources again: npm run stamp-shared -- ${pages}`);
  }
  return problems;
}

/** Every edition's docs a build would read, by its id, each from its loader; exits 1 when one has none. */
async function loadAll(table = SHIPPED) {
  const loaded = {};
  // What the loaders say goes to stderr, so the standard output is only the answer.
  const log = console.log;
  console.log = console.error;
  try {
    for (const edition of table.editions.slice(1)) {
      if (edition.docs?.loader === undefined) continue;
      const { editionDocs } = await import(/* @vite-ignore */ `./${edition.docs.loader}`);
      let docs;
      try {
        docs = editionDocs();
      } catch (error) {
        console.error(`[check-editions] ${error.message}`);
        process.exit(1);
      }
      if (docs === undefined) {
        console.error(`[check-editions] no ${edition.label} docs to read: set ${edition.docs.env} (pinned, or a docs/ folder)`);
        process.exit(1);
      }
      loaded[edition.id] = docs;
    }
  } finally {
    console.log = log;
  }
  return loaded;
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const loaded = await loadAll();
  if (process.argv.includes('--stale')) {
    const pages = new Set();
    for (const [id, docs] of Object.entries(loaded)) {
      for (const { page } of staleShared(id, docs.dir, docs.awaiting)) pages.add(page);
    }
    for (const page of pages) console.log(page);
  } else {
    const problems = await editionProblems(loaded);
    if (problems.length > 0) {
      console.error(`The ${named(loaded, SHIPPED)} editions don't line up:\n  - ${problems.join('\n  - ')}`);
      process.exit(1);
    }
    const from = Object.entries(loaded).map(([id, docs]) => `the ${SHIPPED.editions.find((e) => e.id === id).label} docs from ${docs.dir}`);
    console.log(`[check-editions] the editions line up, with ${listed(from)}`);
  }
}
