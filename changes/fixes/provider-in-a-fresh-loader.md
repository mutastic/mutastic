- **A mutant of a class the JDK makes from a project's own security provider is caught.** A test
  that registers a provider with `Security.addProvider` and asks for its algorithm by name, as
  `KEM.getInstance("Kyber", "BCPQC.KEM")` does, while keeping something in a static, had its catches
  run again in a fresh class loader. The provider list is the JVM's, and `addProvider` ignores a
  name already there, so that run got the provider the earlier runs had registered, never the
  mutant, and every catch looked stale: the mutants were reported missed. A run in a fresh loader
  now starts without the project's providers, and puts them back after.
