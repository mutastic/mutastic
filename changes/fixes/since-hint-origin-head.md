- **The `--since` hint names the default branch where `origin/HEAD` is a commit.** A clone whose
  `origin/HEAD` is a plain commit, not a pointer to a branch, was offered `--since=origin`; it now
  falls back to `origin/main`, then `origin/master`, as when `origin/HEAD` is missing.
