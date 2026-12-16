- **A run whose every test failed in the coverage pass says so, and names them.** A test that
  fails in the coverage pass and passes when run again on its own is left out as likely flaky.
  When that was every test, as with a lone `@TestFactory` checking what a call allocates, the run
  said "no test ran", which sent the reader to how tests are found. It now stops as a red
  baseline, exit 3, naming each test and what it failed with, as `worker.log` does.
