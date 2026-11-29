- **The editions' contract's decision 27 counts a changed result only between two runs of the
  mutant's tests.** A mutant not covered in the last run and caught in this one, or the other way,
  named its catching test likely flaky, though no test ran on it in one of the two: a stale
  share's record, all not covered, made every catch in the next share read as flaky and its
  mutants as not covered. Now a change counts only when both runs ran the mutant's tests, each
  time `Killed`, `Timeout` or `Survived`.
