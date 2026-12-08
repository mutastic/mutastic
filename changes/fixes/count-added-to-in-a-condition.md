- **A condition that adds to a count as it reads it gets the card its test does.** In `if (++seen
  % 10 != 0 || kept >= 3)`, a mutant that never jumps makes `++seen % 10 != 0` always false, but
  the card said the whole condition was always true: written in by hand, that mutant was caught,
  so the real one looked like a false survivor. The card now names the test and says which way it
  goes, `++seen % 10 != 0` is always false, in an `||` or an `&&`, first or last, with `==` or
  `!=`. Where the test can't be told apart from another in the statement, the card says one check
  in the condition now always goes the same way, and no more.
