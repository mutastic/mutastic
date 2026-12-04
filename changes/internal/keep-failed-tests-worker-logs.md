- **A failed end-to-end test keeps mutastic's logs.** The CLI's tests run mutastic on a sample in a
  temporary directory that JUnit deletes after the test, and with it the worker's log a failure
  points to. A failed test's logs are now copied to `mutastic-cli/build/reports/worker-logs/`,
  which CI uploads with the reports.
