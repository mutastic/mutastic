- **The contract: the default branch is where `origin/HEAD` points.** Decision 74 reads it with
  `git symbolic-ref --quiet --short refs/remotes/origin/HEAD`, as mutastic-rs #311 does, so an
  `origin/HEAD` that is a plain commit falls back to `origin/main` and not to `--since=origin`.
