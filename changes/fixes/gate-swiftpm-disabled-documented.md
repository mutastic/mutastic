- **The gate page says how the Swift edition's next release sees a test turned off in a SwiftPM
  package.** It reads the package's test sources for `.disabled(…)` and `XCTSkip`, so one more
  turned off holds the task. The page said such a test could pass unnoticed.
