- **The Swift docs install the Swift edition as released.** docs.mutastic.io's Swift pages, pinned
  at 1.5.0's docs, said the Swift edition wasn't released yet, and had its readers build it from
  source and run it by its path. They now show mutastic-swift's 1.5.1 docs, fixed: install with
  `curl -fsSL https://mutastic.io/install.sh | sh`, and `mutastic` fetches the Swift edition the
  first time it runs in a SwiftPM package or an Xcode project.
