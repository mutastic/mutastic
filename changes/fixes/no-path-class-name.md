- **A name no path can have isn't a class of the project, as the JDK says.** A name with a
  character the file system refuses, which commons-lang's fuzz test asks its context loader for,
  threw `InvalidPathException` from the worker's own loaders where the JDK's throw
  `ClassNotFoundException`, so the test failed before any mutant and stopped the run.
