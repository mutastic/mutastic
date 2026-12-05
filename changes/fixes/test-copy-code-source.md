- **A test beside its code finds its own classes' home.** A test class in a package its code
  also uses runs as a renamed copy, and that copy, and every class nested in it, had a code source
  with no location, where the build's test JVM gives the test classes' directory: a test that
  builds a class path from it, as commons-lang's memory test does, failed before any mutant and
  stopped the run. They now have the test classes' directory, as the project's own classes do.
