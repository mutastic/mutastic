- **The contract: what every edition's docs owe.** Decision 84 adds the contract's `docs`
  section, D1 to D8: the repository's files, the README's headings, links and output, CONTRIBUTING's
  headings, the latest release in main's changelog, doc comments and the API reference, and the
  site's editions lining up. Each binding's `docs` block keeps a deviation for one it doesn't meet,
  and `docs/scripts/docs-check.mjs`, which every edition runs in its CI, fails on one that doesn't
  hold without it (`just docs-check`).
