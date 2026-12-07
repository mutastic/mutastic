- **The Jenkins examples count new issues against the branch a change targets.** Without a
  reference build, Warnings NG compared each build with the job's last, so a pull request's first
  build had all its issues new and the next none. Each `Jenkinsfile` in
  [Running in CI](https://docs.mutastic.io/guides/ci/) now calls the Git Forensics plugin's
  `discoverGitReferenceBuild()` before `recordIssues`.
