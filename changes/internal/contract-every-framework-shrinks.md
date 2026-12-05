- **The contract: every framework shrinks as the build has it.** Decision 25 no longer turns a
  framework's shrinking off on a mutant's run (Java's `QT_SHRINKS` and Kotest's
  `PropertyTesting.defaultShrinkingMode`, Rust's `PROPTEST_MAX_SHRINK_ITERS`), as decision 31
  already said of proptastic, and records the time it costs. A caught input is as the person's
  shrinking leaves it in every run, so a run of mutants named by id no longer runs the property
  again for it, and the worker's `SHRINK` command is gone. The events schema's `caughtInput` says
  so.
