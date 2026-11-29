- **The editions' contract says when a catch by an order-dependent test counts.** Decision 39: a
  catch counts only if its test passes with no mutant in among the same tests in the same order,
  checked once per list of tests; where it doesn't, the mutant is judged on the full suite and the
  test is named order-dependent, in `run-finished`'s `orderDependent` and mutation.json's
  `mutastic.orderDependent`. Each edition makes the change in its own pull request.
