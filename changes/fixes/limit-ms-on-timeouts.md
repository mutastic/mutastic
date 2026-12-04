- **A timed-out mutant's `mutant-finished` says the limit its tests were stopped at.** `limitMs` is
  the group's limit, a test's own (at least the 10-second floor), or what was left under the
  ceiling, so beside `durationMs` it tells a mutant stopped at its limit from one whose run went on
  far past it. The Rust edition already wrote it.
