- **The docs no longer call every missed mutant a gap in the tests.** The home page,
  [Coverage and mutants](https://docs.mutastic.io/concepts/coverage-and-mutants/) and
  [Results and the score](https://docs.mutastic.io/concepts/results/) said a mutant the tests miss
  is code nothing checks. It's a change the tests can't tell from your code: a missing check, or a
  change no input could show, or one that shows only where the code never goes. Each page now
  links to where
  [Equivalent mutants](https://docs.mutastic.io/concepts/equivalence/#not-the-same-as-doesnt-matter)
  tells them apart.
