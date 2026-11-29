- **The editions' contract gains decision 40: in a run whose tests fail one at a time in
  declaration order with no mutant in, a catch by one of those tests counts only if it fails alone
  with the mutant too.** Tests side by side, or in an order that changes, can fail after another
  leaves a global set, whatever the mutant does, and the run of the same tests without it can
  pass: swift-log's equivalent md41c000f read as caught one run in seven. The edition runs the
  suite one at a time once, names the tests that fail there, and runs such a test alone with the
  mutant before its failure counts; it isn't named flaky, and its other catches stand. N96 holds
  the Java and Rust editions' sides, pending for 1.5.0.
