- **The progress line moves while mutants run again after a false catch.** Once a test that
  caught mutants turned out to fail on its own, every mutant it reached ran again with no count
  shown: the line kept the last count of the tests' check, `checking 33/34`, for as long as that
  took, hours on a large project. Running them again is now a step of its own, counted mutant by
  mutant, as it is for a test named likely flaky; and the tests' check ends on its total.
