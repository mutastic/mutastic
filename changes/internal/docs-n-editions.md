- **The docs site takes a third edition without editing another's pages.**
  `docs/src/edition-pages.mjs` is now `EDITIONS`, an entry per edition with where its docs come
  from (its pin, variable, repository and loader), and `PAGES`, one table with a column per
  edition, where a row is every edition's topic, one edition's `only` with each other's nearest
  page, or a shared concept; `awaiting: { edition, release }` replaces `AWAITING_PAIRS` and
  `AWAITING_RUST`. The edition switch, the sidebar, previous and next, and the page's edition chip
  run over every edition in the build. `check-editions.mjs` checks each edition's pages, sidebar,
  shared sources and captures against the table and the contract, and fails on a row it can't
  read or an edition with no contract binding. `docs/scripts/check-editions.test.mjs` proves a
  dummy Swift edition joins with its entry and its column. Every page links, and every check
  passes or fails, as before.
