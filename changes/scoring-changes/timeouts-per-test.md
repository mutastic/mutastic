- **A mutant is timed out by each test's own time, under a ceiling `timeout-ceiling:` sets.** A
  mutant's tests could run for 1.25 times their coverage-pass times added up, and 4 seconds, so a
  mutant that made a fast test a few seconds slower, without hanging it, was timed out and counted
  as caught. Each test now has five times its own time and a second, added up as a worker runs them
  one at a time, and a run is never stopped before ten seconds; no mutant's tests run past the
  ceiling, ten minutes or twenty times the suite's own time when that's longer. `timeout-ceiling:`
  in `mutastic.yaml` sets it, a whole number with its unit, `30m`, `90s` or `2h`, and a mutant
  stopped there is timed out with a note that says so: `its tests ran for the most a mutant's tests
  may, 30m00s (timeout-ceiling:)`. A mutant that only slowed its tests can now finish, and be caught
  or missed, so check a threshold on a suite whose tests a mutant slows; a loop that never ends in a
  fast test now runs for ten seconds before it's stopped, not four, as the Rust edition's do
  ([How a run works](https://docs.mutastic.io/concepts/how-a-run-works/#each-mutant-against-the-tests-that-reach-it)).
