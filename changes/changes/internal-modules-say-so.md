- **Maven Central says which modules are mutastic's own.** The POMs of `mutastic-engine`,
  `mutastic-worker`, `mutastic-report`, `mutastic-gradle`, `mutastic-maven` and
  `mutastic-maven-extension` now start their description with "Internal to mutastic, not for
  direct use", as they're published only for the command and the build plugins to fetch. Plugins
  are written against `mutastic-api`; Gradle and Maven builds apply the `io.mutastic` plugin or
  `mutastic-maven-plugin`.
