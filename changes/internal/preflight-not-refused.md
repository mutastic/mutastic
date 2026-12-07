- **The release preflight no longer takes a test that checks a run didn't fail for one that
  expects a refusal.** `CodeSourceTest` checks `samples/code-source` finishes with no
  `run-failed`, and the preflight read the words `run-failed` as an expected refusal and stopped
  1.5.1.
