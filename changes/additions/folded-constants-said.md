- **A run says what javac worked out before mutastic saw it.** javac works out a constant expression
  as it compiles, so `return 60 * 1000;` is `return 60000;` in the class file, with no `*` left to
  change, and a run made no mutant there without a word. The summary's Left out row, the agent
  format and `mutants` now say ``not mutated: constant (4), in `Timeouts.forConnection()` (3), …``,
  counted by the run's operators from the Java sources, and `run-finished` has `notMutated`'s `const`
  and `constIn`, as the Rust edition gives its const code's. They stay out of the score. A constant
  from another file isn't counted, so the count is never too high; a field's value, a constructor
  and a static initialiser were never mutated, and still aren't counted
  ([Results](https://docs.mutastic.io/concepts/results/#skipped-mutants)).
