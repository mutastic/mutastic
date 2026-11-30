// Gives each page the sidebar of its own edition. The sidebar is configured as a group for each
// edition, by its label (`Java`, `Rust`), then the groups every edition shares. A page gets its own
// edition's group's contents and the shared groups. A shared page (the coding agents') gets every
// edition's, and the reader's last edition picks which is shown (components/Sidebar.astro).
// Previous and next stay within the page's own edition; a concept every edition shares has each
// edition's, and the reader's edition shows one (components/Pagination.astro).
//
// With only the home edition's pages, its group is opened out and nothing else changes.
import { defineRouteMiddleware } from '@astrojs/starlight/route-data';
import { editionOf, editions, pagePath, switchLinks, type Edition, type EditionInfo, type SwitchLink } from './editions';

type Entry = App.Locals['starlightRoute']['sidebar'][number];
type Link = Extract<Entry, { type: 'link' }>;
type Pagination = App.Locals['starlightRoute']['pagination'];

export interface EditionPanes {
  edition: Edition;
  /** The editions whose pages are in this build, the home one first. */
  editions: EditionInfo[];
  /** Each edition's sidebar, by its id. */
  groups: Record<string, Entry[]>;
  shared: Entry[];
  links: Record<string, SwitchLink>;
  /** On a concept every edition shares, previous and next in each edition's sidebar. */
  pagination?: Record<string, Pagination>;
}

const group = (entries: Entry[], label: string) =>
  entries.find((entry) => entry.type === 'group' && entry.label === label) as
    | Extract<Entry, { type: 'group' }>
    | undefined;

const flatten = (entries: Entry[]): Link[] =>
  entries.flatMap((entry) => (entry.type === 'group' ? flatten(entry.entries) : [entry]));

export const onRequest = defineRouteMiddleware((context) => {
  const route = context.locals.starlightRoute;
  const found = editions.flatMap((edition) => {
    const entries = group(route.sidebar, edition.label);
    return entries === undefined ? [] : [{ edition, group: entries }];
  });
  if (found[0]?.edition !== editions[0]) return;
  const groups = Object.fromEntries(found.map(({ edition, group }) => [edition.id, group.entries]));
  const own = new Set(found.map(({ group }) => group));
  const shared = route.sidebar.filter((entry) => !own.has(entry as Extract<Entry, { type: 'group' }>));
  const path = pagePath(context.url.pathname, import.meta.env.BASE_URL);
  // Starlight marks only the first link to this page as current; a shared concept is in every
  // edition's group, and is current in each.
  const every = flatten(route.sidebar);
  const current = every.find((link) => link.isCurrent)?.href;
  for (const link of every) if (link.href === current) link.isCurrent = true;
  const home = found[0].edition.id;
  const of = editionOf(path);
  const edition = found.length === 1 ? home : of === 'shared' || Object.hasOwn(groups, of) ? of : home;

  route.sidebar = [...(edition === 'shared' ? groups[home] : groups[edition]), ...shared];

  // Previous and next, from the page's own edition only, keeping a page's own say over them.
  const data = route.entry.data as { prev?: unknown; next?: unknown };
  const around = (entries: Entry[]): Pagination | undefined => {
    const links = flatten(entries);
    const at = links.findIndex((link) => link.isCurrent);
    if (at === -1) return undefined;
    return {
      prev: data.prev === false || at === 0 ? undefined : links[at - 1],
      next: data.next === false || at === links.length - 1 ? undefined : links[at + 1],
    };
  };
  const none: Pagination = { prev: undefined, next: undefined };
  const within = found.map(({ edition }) => [edition.id, around(groups[edition.id])] as const);
  const inEach = Object.fromEntries(within);
  const firstFound = within.map(([, pagination]) => pagination).find((pagination) => pagination !== undefined);
  route.pagination = (edition === 'shared' ? (around(shared) ?? firstFound) : inEach[edition]) ?? none;

  if (found.length === 1) return;
  (context.locals as { editionPanes?: EditionPanes }).editionPanes = {
    edition,
    editions: found.map(({ edition }) => edition),
    groups,
    shared,
    links: switchLinks(
      path,
      import.meta.env.BASE_URL,
      found.map(({ edition }) => edition.id),
    ),
    pagination:
      edition === 'shared' && within.every(([, pagination]) => pagination !== undefined)
        ? (inEach as Record<string, Pagination>)
        : undefined,
  };
});
