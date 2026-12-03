- **proptastic's settings reach the test JVM by its `PROPTASTIC_*` variables.** Every test JVM a
  run starts has `PROPTASTIC_REPLAY=false`, `PROPTASTIC_EVENTS=false`, `PROPTASTIC_CORPUS=off` and
  `PROPTASTIC_COLOR=never` in its environment, over the test task's own, the names proptastic now
  gives every setting in every language, and the ones the Rust edition already used. The
  `-Dproptastic.*` forms are given only where your build sets one, as proptastic reads a system
  property first. Shrinking stays the system property `proptastic.shrink=false`: mutastic turns it
  off and on between tests inside the one running JVM, whose environment can't change once it has
  started. A run still writes none of your files.
