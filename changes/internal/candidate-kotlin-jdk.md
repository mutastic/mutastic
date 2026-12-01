- **The candidate runs kotlin-source-roots on a JDK its Gradle takes.** Its Gradle 8.6, which Kotlin
  1.9 needs, runs on JDK 21 at most, so on the candidate's JDK 25 the run stopped before checking
  the sample's source roots. Its copy now names a JDK 17 as Gradle's, as KotlinSourceRootsTest does.
