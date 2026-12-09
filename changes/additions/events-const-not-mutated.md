- **The events schema has `run-finished`'s `notMutated.const` and `notMutated.constIn`.** The Rust
  edition makes no mutants in const code, which is worked out when a crate compiles, so a run can't
  switch it; it now counts them, by the item they're in, and says so in the summary. Every edition
  is to say what code it finds but can't mutate (the editions' contract, decision 82); Java's
  folded constants and Swift's property values are still to come
  ([#487](https://github.com/mutastic/mutastic/issues/487)).
