- **The engine's Nightly shares run on two workers again.** The engine's tests kept what they
  compile and run in the module's `build/tmp`, the tests' working directory, so on a fresh checkout
  the coverage pass made thousands of files there and every share ran its mutants one at a time
  (decision 37). They're kept in the repository's `build/tmp` now.
