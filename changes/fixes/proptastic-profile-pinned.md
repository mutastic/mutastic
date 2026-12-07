- **A run's result no longer hangs on the proptastic settings in your shell or build.**
  `PROPTASTIC_PROFILE`, `PROPTASTIC_TRIES` and the rest reached every test process, so with
  `PROPTASTIC_PROFILE=nightly` set the same code caught a mutant more and took longer. Every test
  process now runs proptastic with the `local` profile, the tries each test asks for, no time budget,
  the default certainty, shrinking on, and without the redraws that tell which values of a
  counterexample mattered, which mutastic never reads.
