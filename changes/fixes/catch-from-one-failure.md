- **A catch is described by one failure.** When several cases of a parameterized test failed, a
  `mutant-finished` event named the first failing case with `caughtCase` and `caughtInput`, but
  gave the last one's exception and origin as `caughtWith` and `failureOrigin`: an assertion's
  catch could read as an `ArithmeticException` in the test. Every field now comes from the first
  failure, the case it names.
