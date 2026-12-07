- **A boundary card's fix names only what a test can pass in.** "Test `score()` with `best = 3`"
  asked for a value of a local, or of a parameter the method changes before comparing, which no
  test can choose. The fix names a value only for a parameter, or a field reached from one, that
  the method leaves as it came, set to a constant; otherwise it reads "add a test of `score()`
  where `best` equals `3`, and assert the result".
