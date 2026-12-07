- **The contract: a test that fails only after mutated runs left files.** Decision 79 runs a test
  that fails on its own after the mutants once more in a clean copy of the working directory; one
  that passes there is named `left files`, its catches count and the run isn't failed for it. The
  events schema gains `run-finished`'s `leftFiles`, and N107 records each edition as pending.
