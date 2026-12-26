- **The contract: a test the coverage pass stopped isn't called flaky.** The events schema's
  `flakyEvidence` has an optional `stopped`, the time limit and how long the test took when it
  passed, which the Rust and Swift editions send. N115 records that Java stops the run there
  instead (mutastic-rs#387).
