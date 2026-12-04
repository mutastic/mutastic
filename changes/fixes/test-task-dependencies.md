- **What a Gradle test task depends on is built first.** mutastic built a module's test classes,
  not the rest of what its `test` task depends on, so tests that read a file a task of the build
  makes (proptastic's TLC jar, fetched by its `fetchTlaTools`) failed in mutastic's coverage pass
  on a fresh checkout, and nowhere else. That task's other dependencies now run too, but never
  another test task. Maven's `test-compile` phase already ran them.
