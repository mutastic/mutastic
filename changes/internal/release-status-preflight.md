- **`just release-status X.Y.Z` shows every release gate, and `release-prepare` refuses early.**
  release-status reads, through `gh` alone, the Nightly, both editions' corpus and this one's on
  the candidate, both candidates, the release pull requests' checks, the `stage` and `release`
  environments, the `release tags` rulesets, Central's month and the contract's pending entries,
  one line a gate; mutastic-rs keeps the same script. `release-prepare` now runs
  `scripts/release-preflight.sh` first, which refuses on a `release` environment with no
  reviewer, an environment deploying from more than `v*` tags, a missing tag ruleset or secret, a
  new sample a test expects refused that the candidate doesn't list, or a key the guide's
  every-key example has that the kept every-key file lacks. Its commit body for X.Y.0 fits 72
  columns again, and corpus.yml titles a run on another version `Corpus on <version>`. Both are
  tested against a stand-in for `gh`.
