- **The GitLab examples for Java install git.** Their image, `eclipse-temurin`, has none, so the
  changed-lines job's `git fetch` of the target branch failed before mutastic ran. Each Java job in
  [Running in CI](https://docs.mutastic.io/guides/ci/)'s GitLab examples now installs `git` with
  `curl`.
