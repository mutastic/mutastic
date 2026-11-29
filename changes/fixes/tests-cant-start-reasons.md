- **A run that can't start says why: every test left out, or a Java the JDK no longer compiles.**
  When `--exclude-tests` or `exclude-tests:` left out every test, the run stopped saying mutastic
  runs tests on the JUnit Platform, as if JUnit were missing; it now says every test was left out,
  with the names that did it. A build javac refuses with `Source option 5 is no longer supported`
  was blamed on the Maven or Gradle on the `PATH`; it's now `build-jdk`, saying it's the JDK and
  to raise the build's source and target, or its release, to the version javac names.
