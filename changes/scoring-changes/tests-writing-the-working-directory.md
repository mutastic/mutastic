- **Tests that write a file in the working directory no longer make false catches side by side.**
  Every worker starts in the module's directory, so tests that keep a file there by a relative
  path, as persistasaurus keeps its SQLite execution log and deletes it before each test, had
  workers delete each other's file: tests failed for the clash, and mutants no test catches read as
  caught, with no flaky test named. mutastic now lists the working directory before and after the
  coverage pass, and when the tests made, changed or deleted a file there, runs the mutants on one
  worker and says so: `tests write execution_log.db in the working directory, so mutants ran one
  at a time`. Such a run is slower, and its score can fall to what the tests really catch. See [How
  a run works](https://docs.mutastic.io/concepts/how-a-run-works/).
