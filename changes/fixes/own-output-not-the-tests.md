- **A run whose output goes to a file in the project runs its mutants side by side.** `mutastic
  run > out.jsonl` grew that file all through the coverage pass, so the run said the tests wrote
  it and ran every mutant on one worker: hours instead of minutes on a large project. The files the
  run's own output and errors go to are now left out, on Linux and macOS, as its work directory is.
