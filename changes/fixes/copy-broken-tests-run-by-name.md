- **A test only its renamed copy fails runs by its own name, so the run goes on.** A test class in
  a package your code also uses runs as a copy (`DiffResultTest__m1`), and a test that hands a
  class nested in it to code that prints its name, as commons-lang's `DiffResultTest` does through
  `ToStringBuilder`, saw the copy's name and stopped the run on a red baseline, though its class
  file showed nothing mutastic could act on. A test that fails the coverage pass and its reruns as a
  copy now runs once more by its class's own name, with the classes it refers to, and if it passes
  3 times in a row its class runs so for the rest of the run, with no `exclude-tests:` needed. One
  that still fails stops the run as before. Such a class's static initialiser runs once in each
  worker, so a mutant its tests miss runs again in a fresh class loader, and counts as caught there
  only if the test that catches it also passes there with no mutant ([A test sees its class under
  another name](https://docs.mutastic.io/guides/troubleshooting/#a-test-sees-its-class-under-another-name)).
