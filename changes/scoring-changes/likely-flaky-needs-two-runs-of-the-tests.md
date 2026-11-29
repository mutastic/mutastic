- **A mutant no test reached in the last run no longer makes the test that catches it now likely
  flaky.** A mutant's result counted as changed since the last run with the same code whenever it
  was caught in one run and not the other, so a record whose mutants were all not covered (two
  runs that raced, say) named every test that now caught one likely flaky, and their catches were
  lost. A result now counts as changed only between two runs that both ran the mutant's tests:
  caught, timed out or missed each time. See [Flaky
  tests](https://docs.mutastic.io/concepts/flaky-tests/).
