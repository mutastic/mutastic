- **`mutastic baseline --from-shards=DIR`.** A baseline is taken, or with `--prune` pruned, from a run
  split into shares, from the results they kept, running no mutant, so a project whose run is longer
  than a CI job can take one in CI (decision 73).
