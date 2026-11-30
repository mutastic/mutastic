// Reading src/edition-pages.mjs: which edition a page is, which page is the same topic in another
// edition, and where each side of the edition switch goes. Plain JavaScript, so the site
// (editions.ts), the build's checks (scripts/check-editions.mjs) and their tests read the table
// the same way. Every function takes the table, `{ editions, pages }`, the shipped one by default,
// so a test can hand it another edition.
import { EDITIONS, PAGES } from './edition-pages.mjs';

/** The table as shipped. */
export const SHIPPED = { editions: EDITIONS, pages: PAGES };

/** The home edition: its pages are the site's own, at the root. */
export const homeOf = (table = SHIPPED) => table.editions[0];

/** The edition whose id is `id`, or undefined. */
export const editionById = (id, table = SHIPPED) => table.editions.find((edition) => edition.id === id);

/** The editions a row waits for, each with the release it waits after: `[{ edition, release }]`. */
export const awaitingOf = (row) => [row.awaiting ?? []].flat();

/** Whether the row's column for `edition` waits for a later release of it. */
export const awaits = (row, edition) => awaitingOf(row).some((entry) => entry.edition === edition);

/** The rows of shared concepts. */
export const sharedRows = (table = SHIPPED) => table.pages.filter((row) => row.shared !== undefined);

/** The rows of topics, each with a page in one edition or more. */
export const topicRows = (table = SHIPPED) => table.pages.filter((row) => row.shared === undefined);

/** Every shared concept's path: `concepts/results`. */
export const sharedPaths = (table = SHIPPED) => sharedRows(table).map((row) => row.shared);

/** The editions a topic row has a column for, in the table's order of editions. */
export const columnsOf = (row, table = SHIPPED) =>
  table.editions.map((edition) => edition.id).filter((id) => row[id] !== undefined);

/** A column that stands for every page under it: `rust/operators/*`. */
export const isPattern = (path) => path.endsWith('/*');

/** Whether `path` is a page both editions share: a coding agents' page or a shared concept. */
export function isShared(path, table = SHIPPED) {
  return /^agents(\/|$)/.test(path) || path === '404' || sharedPaths(table).includes(path);
}

/** The edition a page belongs to by its path, or 'shared'. */
export function editionOf(path, table = SHIPPED) {
  for (const edition of table.editions.slice(1)) {
    if (path === edition.root || path.startsWith(`${edition.root}/`)) return edition.id;
  }
  if (isShared(path, table)) return 'shared';
  return homeOf(table).id;
}

/**
 * The row that leads from `path` in edition `from`: the row whose column for `from` is the page,
 * and isn't waiting, in a row that's every edition's or `from`'s only; else one whose column for
 * `from` is a pattern the page is under.
 */
export function rowFrom(path, from, table = SHIPPED) {
  const leads = (row) => !awaits(row, from) && (row.only === undefined || row.only === from);
  const rows = topicRows(table).filter(leads);
  const exact = rows.find((row) => row[from] === path);
  if (exact !== undefined) return exact;
  return rows.find((row) => isPattern(row[from] ?? '') && path.startsWith(row[from].slice(0, -1)));
}

/** The page on the same topic as `path` (in edition `from`) in edition `to`, or undefined. */
export function counterpart(path, from, to, table = SHIPPED) {
  const row = rowFrom(path, from, table);
  if (row === undefined || awaits(row, to)) return undefined;
  const there = row[to];
  return there === undefined || isPattern(there) ? undefined : there;
}

/** A path as a link under the site's base. */
function linker(base) {
  const root = base.replace(/\/$/, '');
  return (to) => `${root}/${to === '' ? '' : `${to}/`}`;
}

/**
 * Where each side of the switch goes from this page, by edition id, for the editions `present`
 * (the ones whose pages are in this build): `{ java: { href }, rust: { href, note } }`. A side's
 * `note` is said when its edition has no page on this topic, so the switch opens its overview.
 */
export function switchLinks(path, base, present = undefined, table = SHIPPED) {
  const url = linker(base);
  const editions = table.editions.filter((edition) => present === undefined || present.includes(edition.id));
  const edition = editionOf(path, table);
  const links = {};
  // On a shared page the switch changes the sidebar and the tabs in place; without script, a
  // shared concept stays where it is, and an agents' page opens the edition's overview.
  if (edition === 'shared') {
    const concept = sharedPaths(table).includes(path);
    for (const { id, root } of editions) links[id] = { href: url(concept ? path : root) };
    return links;
  }
  for (const { id, label, root } of editions) {
    if (id === edition) {
      links[id] = { href: url(path) };
      continue;
    }
    const there = counterpart(path, edition, id, table);
    links[id] =
      there === undefined
        ? { href: url(root), note: `The ${label} edition has no page on this topic: this opens its overview.` }
        : { href: url(there) };
  }
  return links;
}

/** `Java`, `Java and Rust`, `Java, Rust and Swift`. */
export function listed(words, and = 'and') {
  return words.length < 2 ? words.join('') : `${words.slice(0, -1).join(', ')} ${and} ${words.at(-1)}`;
}
