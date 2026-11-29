- **The editions' contract gains decision 37: tests that write in the working directory run their
  mutants one at a time.** Every worker shares the working directory, so a file the tests keep
  there by a relative path (persistasaurus's SQLite log) is one they delete or rewrite under each
  other, and a test failing for that read as a catch. The edition lists the directory around the
  coverage pass and, when the tests changed it, runs one worker and names the file. N95 holds the
  Rust edition's side, pending for 1.5.0.
