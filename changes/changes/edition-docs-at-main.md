- **The Rust and Swift pages show their editions' main.** docs.mutastic.io's Rust pages were pinned
  at 1.5.4's docs and its Swift pages at 1.5.5's. They now show what each edition's main has, and
  the shared pages say it too: a test that fails only for files a run left behind is named
  `left files` and doesn't fail the run, a test stopped at the coverage pass's 5 minutes is named
  `too slow` rather than flaky, a boundary the test before it already decides is skipped as
  equivalent, and in Rust, a `cfg!` the build already decides.
