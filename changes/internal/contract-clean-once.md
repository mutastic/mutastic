- **The editions' contract's decision 39 runs a selection's clean check once, and up to 3 times
  only where order can change a result.** Every distinct selection that caught anything ran up
  to 3 times with no mutant in, so a real catch, whose tests pass there, cost 3 more runs: base64's
  share took 345 s for 137 s, with no result changed. Now it's once, and up to 3 times in a run
  that is order-sensitive (decision 40) or has a likely-flaky test. N98 holds the Java edition's
  side, pending for 1.5.0.
