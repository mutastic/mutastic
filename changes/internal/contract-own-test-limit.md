- **The editions' contract says a hung test stops at its own limit.** Decision 26 gave a run of a
  mutant's tests the sum of their limits, so a test that hung kept the run going to that sum, up to
  the ceiling: jsoup's corpus run went past its 15 minutes. Where the runner runs one test at a time
  and can tell which is running, a test past its own limit now stops the run once it's past the
  10 s floor, as the Rust edition does near unsafe code since mutastic-rs #235.
