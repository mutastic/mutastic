- **The editions' contract: the Swift edition writes an Xcode project's suggested tests.** S13 is
  gone: an Xcode project's missed mutants get `suggestedTest` and `suggestion`, as a SwiftPM
  package's do, from probes written into the scheme's test targets and run through `xcodebuild`.
