- **The HTML report names a JUnit test that takes a parameter.** Its Tests view showed every such
  test as the last part of its parameter types: `Path)` for
  `LookupTest#aNamedUnitIsPinned(java.nio.file.Path)`. The name is now read from before the
  parameters, and they're shown by their simple names, as JUnit does: `aNamedUnitIsPinned(Path)`,
  `ranks(String[], List<String>, Entry)`. The tests that ran a mutant are listed the same way,
  `LookupTest#aNamedUnitIsPinned(Path)`.
