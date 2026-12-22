- **A run says what kotlinc worked out, as it does for javac.** kotlinc works out a constant
  expression as it compiles, so `60 * 1000` in a function, or `LIMIT + 1` where `LIMIT` is a
  `const val`, is a value in the class file, with no operator left to change. The Left out row, the
  agent format, `mutants` and `run-finished`'s `notMutated` now count them from the Kotlin sources
  too, read without the Kotlin compiler, and say ``kotlinc works out a constant expression when the
  class compiles``. A constant from another file isn't counted, nor one named in a lambda, in a
  function with a receiver or in a class that extends one from another file, where the name could
  be a member's, so the count is never too high
  ([Results](https://docs.mutastic.io/concepts/results/#skipped-mutants)).
