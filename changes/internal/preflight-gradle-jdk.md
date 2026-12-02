- **The release preflight finds a sample whose Gradle can't run on the candidate's JDK.** A sample on
  a Gradle before 9.1 needs a JDK named for it in the candidate run, or to be listed as refused, as
  1.5.0's kotlin-source-roots showed only once the candidate failed on it.
