- **The editions' contract checks a catch's test more than once, and alone.** Decision 36: a
  selection runs with no mutant in until its catching tests fail there, up to 3 times, as a
  runner that runs tests side by side orders them differently each run; and a test that fails
  there in the full suite too, but passes on its own, is no catch. Found on swift-log, where one
  test's false catch of an equivalent mutant still counted. Each edition makes the change in its
  own pull request.
