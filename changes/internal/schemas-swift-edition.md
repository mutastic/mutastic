- **The events and report schemas name the Swift edition.** `edition` in `mutastic.events/v1`
  and in mutation.json's `mutastic.report/v1` additions takes `swift` beside `java` and `rust`, a
  new enum value, which keeps v1 readers working; the contract's hashes of both moved with them.
  Found when mutastic-swift's contract check began checking its events against the schema.
