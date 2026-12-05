- **A test that failed on its copy's name says so.** A test class in its code's package runs as a
  renamed copy, and a test that compared a class's name with the one the build gives it failed,
  rightly, but its message named the copy as the build names it, so both sides read the same:
  `expected: <DiffResultTest.EmptyClass> but was: <DiffResultTest.EmptyClass>`. Such a message is
  now left as the test made it, `but was: <DiffResultTest__m1.EmptyClass>`, and
  [troubleshooting](https://docs.mutastic.io/guides/troubleshooting/#a-test-sees-its-class-under-another-name)
  says why and what to do.
