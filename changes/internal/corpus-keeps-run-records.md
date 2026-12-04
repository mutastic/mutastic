- **The Corpus workflow keeps mutastic's own run records between runs.** Each entry's
  `last-run.tsv` and `last-runs/*.tsv` are put back after its own tests and kept again after its
  runs, cached by entry and pinned commit, so a catch that changes between runs is named likely
  flaky and watched there, as in a user's CI (decision 27). Its dependencies are still fetched
  fresh.
