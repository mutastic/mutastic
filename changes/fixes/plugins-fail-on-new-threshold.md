- **`failOnNew` from the Gradle and Maven plugins passes a build with old misses.** Both plugins
  always gave the command their default threshold of 80, and a run on new misses holds the score to
  any threshold it's given, so a project scoring under 80 failed however few of its misses were new.
  They now pass a threshold only when the build or the command line sets one.
