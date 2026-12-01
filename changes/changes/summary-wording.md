- **The summary's Classes row gives its total only beside both counts.** `0 clean | 7 with misses (7)`
  said the count twice: it's now `0 clean | 7 with misses`, and `3 clean`, while `1 clean | 1 with misses (2)`
  keeps it. A PASS at `--threshold=0` says `with no threshold to reach.`, not `with no threshold
  set.`, which read wrong once the threshold was set to 0.
