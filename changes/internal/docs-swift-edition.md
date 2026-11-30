- **The docs site reads the Swift edition's pages, still unpublished.** `EDITIONS` has Swift's
  entry, pinned by `docs/swift-edition.json` to mutastic-swift's docs (1.5.0, `"publish": false`,
  so a release or CI build leaves the section out), with its loader, `scripts/swift-docs.mjs`, and
  its sidebar. `PAGES` gives Swift its column: its install, quickstart, operator families,
  commands and troubleshooting, and rows of its own (running, how its tests are run, Xcode
  projects, differences from Java). Every shared concept waits for its Swift side, and shows its
  Java side to a Swift reader with a note. What was Rust-only is now every edition's: the loader
  (`scripts/edition-docs.mjs`), `EditionOutput`, `EditionAwaiting` and `lib/awaiting.ts` behind
  `RustOutput` and `RustAwaiting`, `EditionTabs` with a tab for each edition,
  `src/pages/[edition]/reference/[page].astro`, `stamp-shared --edition=`, and the config, which
  loads every edition's section. Swift's entry says `contract: 'awaiting'` until the contract has
  its binding, so its captures aren't compared yet; once its docs are published without one, or
  once the binding is there, the build says so. Without the Swift pages, the site builds byte for
  byte as before.
