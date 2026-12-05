- **A name that's no class isn't found, as the JDK says.** Asked for a class by a name of
  thousands of dotted parts, the worker overflowed its stack, and by a name with a character no
  path may have, it threw `InvalidPathException` from a library directory, where the JDK's loaders
  throw `ClassNotFoundException`: a test that expects that, as commons-lang's fuzz tests do, failed
  before any mutant and stopped the run.
