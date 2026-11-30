- **The editions' contract gains decision 41: one run at a time in a module's work directory.**
  The Java and Rust editions each held a lock there already, and waited for another run, saying
  so; the decision words what they share, so a second run waits the same way in every edition:
  `mutastic: waiting for another mutastic run on this package to finish (<dir>/lock)`. Found on
  the Swift edition, where two runs on one package raced on its work directory and one failed with
  a bare "No such file or directory". N99 holds the Java edition's fallback where the file system
  can't lock, pending for 1.6.0.
