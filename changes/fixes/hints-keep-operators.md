- **The hints after a run keep its `--operators`.** After `mutastic run --operators=stronger`, the
  `hint:` line offered `mutastic next .`, which walks the default operators' misses: some were
  never in the run, and the ones only the stronger set makes were left out. `next`, and the
  cheaper `run --since=…` a long run offers, now carry the run's `--operators` as it was typed.
