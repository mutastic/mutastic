- **A build of modules takes each module into one baseline.** `mutastic baseline :core` after
  `mutastic baseline :app` stopped with "there's a baseline already", so a build of modules could
  baseline only one. Each module is now taken into the build's baseline once, beside the others,
  which stay as they were; the file lists its `modules:`, and each entry its `module:`, so
  `--prune` on one module drops only that module's. A run of one module no longer counts the other
  modules' mutants as caught, and at a build's root, the commands offered for each module are the
  command typed, `mutastic baseline :app`, not `mutastic run :app`.
