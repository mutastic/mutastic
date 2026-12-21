- **Pull requests are held to mutastic on their own lines.** A new Mutants workflow runs the
  released mutastic on the lines a pull request or merge queue entry changes in the modules the
  Nightly runs, in shares sized to their mutants, and its `mutants` check fails on a miss that
  isn't in the build's baseline, now committed. `scripts/protect-main.sh` keeps main's required
  checks, `mutants` among them, and `--check` says whether main is protected as it says.
