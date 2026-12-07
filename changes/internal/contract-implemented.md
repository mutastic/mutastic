- **The contract: an edition can say it has made a pending change on its main.** A pending
  deviation takes `"implemented": true` once the edition's main has the change, ahead of the
  release it targets. The edition's own checks then hold it to the change, while the docs build,
  which reads the edition's docs pinned at a release, still counts the entry until the pin reaches
  the target, and then fails until the edition is taken out of it.
