- **A Kotlin class's mutants are placed in its own file.** Two kinds of Kotlin module lost the
  roots their code is compiled from. One on a Kotlin plugin older than 1.7, which keeps
  `src/main/kotlin` only in its own model, not on the source set; one on Kotlin Multiplatform with
  the `java` plugin, whose `java` source set has only the JVM target's directories, not
  `commonMain`. Their mutants showed only a package path, or, when another file of the package
  mentioned the class, were placed in that file (a `JsonObject` in `PathMatcher.kt`). Both roots
  are now read, and a class whose class file names its source file is placed in that file or none.
