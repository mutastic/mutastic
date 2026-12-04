- **A project's classes have their code source in the test worker.** The worker defined them with
  none, so `X.class.getProtectionDomain().getCodeSource()` was null where the build's test JVM gives
  the classes directory or jar. Code that finds its own files from it, as Spring Boot's
  `ApplicationHome` and many libraries do, failed only under mutastic: 47 of proptastic's own tests
  did. Each class now has the code source of the root its class file is in.
