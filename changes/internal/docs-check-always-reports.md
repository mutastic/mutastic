- **The docs check reports on every pull request and in the merge queue.** It ran only when docs/
  changed, so it couldn't be required, and 1.5.0's #370 merged with the docs build red. Now a pull
  request that leaves the docs alone passes it at once, and the merge queue and main always build
  them, which is where a pin moved past the shared pages' stamps shows. The queue never deploys.
