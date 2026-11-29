- **`just start-here` says what the repository is, and `just run` needs no command or sample.** A
  newcomer gets the problem mutastic solves, three commands to try, the main modules and what to
  read next, from `.github/start-here.txt`. `just run` runs mutastic on samples/pricing, as
  mutastic-swift does: the command is run unless the first word names another, and the sample goes
  last unless an argument names a build, so `just run explain m855c8e3c` works as typed. `just
  justfile-check` fails when the start-here text names a recipe or a path that isn't here, or a file
  shows a second run.
