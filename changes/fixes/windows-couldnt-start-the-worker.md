- **A test worker Windows couldn't start is started once more, and the run says what happened.**
  Every "test worker didn't start" in CI since 26 Nov was a worker JVM Windows ended with status
  -1073741502 (0xC0000142) as many processes started at once, not one still starting after 30
  seconds. mutastic now names it, and starts the worker once more, a second later, before it says
  the tests can't run.
