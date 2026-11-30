// Whether the page being built is a shared page still waiting for an edition's side: `awaiting`
// the edition on its row in src/edition-pages.mjs, as scripts/edition-docs.mjs found it for that
// edition's docs being built, in src/data/<edition>/awaiting.json. Such a page shows its home
// edition's side to that edition too.
const written = import.meta.glob<string[]>('../data/*/awaiting.json', {
  eager: true,
  import: 'default',
});

/** The shared pages waiting for `edition`'s side, by their route's id. */
function waiting(edition: string): string[] {
  return written[`../data/${edition}/awaiting.json`] ?? [];
}

/**
 * Whether the page whose route is `locals.starlightRoute` waits for `edition`'s side. A page
 * rendered outside a route, as for /llms-full.txt, has no route to ask, and no edition: it shows
 * its home edition's side whatever this says.
 */
export function awaits(locals: App.Locals, edition: string): boolean {
  const pages = waiting(edition);
  if (pages.length === 0) return false;
  try {
    return pages.includes(locals.starlightRoute.id);
  } catch {
    return false;
  }
}
