- **A run takes less time, most of all where many tests reach each mutant.** JUnit started afresh
  for every test, which took longer than most tests do. A mutant's tests now run together, and any
  that doesn't pass there runs again on its own, which decides as before. On shares of real
  projects, repeat runs took about a quarter less time (jcommander and jopt-simple) or a little less
  (klaxon), with the same mutants caught and missed. Two smaller savings are in there too: a check
  that a catch is real isn't repeated for another mutant with the same first tests, and a mutant
  that hangs beside others isn't waited out twice, only when it runs again on its own.
