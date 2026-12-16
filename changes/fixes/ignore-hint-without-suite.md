- **The `ignore` and `ignore --propose` commands a run offers run as they're printed after a run
  of another suite.** After `run --suite=allTests`, `or propose:` and `or ignore:` ended in
  `--suite=allTests`, which `ignore` refuses (`ignore doesn't take --suite`, exit 2), as did the
  hint to prune ignores. An ignore holds in every suite, so they now name the module alone; the
  commands that run tests (`verify`, `run --only`, `explain`) still carry the suite.
