- **Running in CI shows Jenkins too.** Each of its examples has a Jenkins tab beside GitHub Actions
  and GitLab CI, for the Java, Rust and Swift editions: a declarative `Jenkinsfile` for a
  Multibranch Pipeline in a pinned Docker image, which runs a pull request's changed lines and the
  whole run on other branches, keeps the run record and the build in the workspace, splits a run
  into shares with `matrix` and `stash`, archives the reports and reads `mutation.sarif` with the
  Warnings NG plugin ([Running in CI](https://docs.mutastic.io/guides/ci/)).
