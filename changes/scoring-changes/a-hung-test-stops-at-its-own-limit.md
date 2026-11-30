- **A test that hangs stops at its own limit, not at the run's.** A mutant's tests may take their
  limits added up, and a worker gave the whole run that sum: a test that hung kept the run going to
  it, up to the ten-minute ceiling, so a mutant hundreds of tests reach took that long to time out.
  jsoup's run went from about six minutes to past fifteen. The worker now says each test as it
  starts, and once a run is past the 10 s floor, a test past its own limit (five times its own time
  and a second) stops it. A mutant that timed out still does, sooner.
