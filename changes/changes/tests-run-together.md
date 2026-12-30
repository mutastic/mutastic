- **A run takes less time, most of all where many tests reach each mutant.** JUnit started afresh
  for every test, which took longer than most tests do. A mutant's tests now run together, and any
  that doesn't pass there runs again on its own, which decides as before. On shares of real
  projects, repeat runs went from 45 to 36 seconds (klaxon), 49 to 22 (jcommander) and 35 to 26
  (jopt-simple), with the same mutants caught and missed. Two smaller savings are in there too: a
  check that a catch is real isn't repeated for another mutant with the same first tests, and a
  mutant that hangs beside others isn't waited out twice, only when it runs again on its own.
