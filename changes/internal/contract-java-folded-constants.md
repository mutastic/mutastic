- **The contract: Java says what javac works out.** Decision 82 gains the Java edition's rule: a
  constant expression javac works out in a method's or a lambda's body has no operator left to
  change, so the run counts the mutants it would have had, by the run's operators, names the
  methods and keeps them out of the score, as `not mutated: constant (N), in …` and `notMutated`'s
  `const` and `constIn`. N114 records that Java's count reads only the constants a file declares
  itself and never counts a field's value, so it can be lower than Rust's for code alike.
