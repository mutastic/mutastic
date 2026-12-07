- **A mutant its tests pass without running is not reached, out of the score.** Something kept for
  the whole test JVM, such as a security provider's registration, can hold a class from before the
  mutant was in, so its tests pass without ever meeting it. mutastic now puts a probe in the mutated
  code, and such a mutant is `NotReached` (decision 71): left out of the score, counted in the
  summary, and shown with what to do, not counted as missed. A score with such mutants rises.
