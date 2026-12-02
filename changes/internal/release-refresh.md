- **`just release-prepare --refresh X.Y.Z` brings a release branch up to main.** It merges main in,
  keeping what was edited by hand on the branch, gathers the release's section again with main's new
  entries, moves the Rust pin when a commit is named, and pushes, so the pull request stays open and
  nothing is force-pushed. 1.4.0's release pull requests were closed and made again twice instead.
