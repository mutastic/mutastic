- **The contract: a test that fails only after earlier runs left files.** Decision 79 runs a test
  that fails on its own after the mutants once more in a clean copy of the working directory; one
  that passes there is named `left files` and doesn't fail the run, though its catches still don't
  count. The events schema gains `run-finished`'s `leftFiles`, and N107 records each edition as
  pending.
