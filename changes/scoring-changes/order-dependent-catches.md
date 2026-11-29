- **A test that fails after another, without the full suite, no longer catches mutants.** A
  mutant's tests run apart from the rest, fastest first, so a test that trips on a static another
  left set failed there whatever the mutant did, and counted as a catch: an equivalent mutant could
  read as caught. Now a catch counts only if its test passes with no mutant in among the same tests
  in the same order, in a class loader of its own, checked once for each list of tests that
  catches anything. Where it doesn't, and the test passes in the full suite, the mutant is judged
  on the full suite, and the test is named `! order-dependent: …` and in `run-finished`'s
  `orderDependent` (decision 36). The false-catch guard now runs each test it checks in a class
  loader of its own too, so such a test is no longer named flaky, failing on its own, when it only
  failed after another. Scores can fall where such catches were false.
