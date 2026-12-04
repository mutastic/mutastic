- **`--fail-on-new` keeps a `--threshold` given with it.** With both, the run passes only when no
  miss is new and the score reaches the threshold, and a failure names which didn't hold, so a
  score floor no longer needs a second run (decision 72). `--fail-on-new` alone sets the threshold
  aside as before; a build plugin's threshold counts as given.
