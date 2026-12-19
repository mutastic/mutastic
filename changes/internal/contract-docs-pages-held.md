- **The contract: the docs pages' output, held as the README's is.** D3 now reads each page of an
  edition's docs folder (`pages` in its binding's `docs` block) as well as its README: a block
  after an `<!-- output: NAME -->` marker is lines of that capture. The site shows the capture
  itself, but GitHub shows the page's copy, and 98 of the Rust edition's 154 had drifted.
