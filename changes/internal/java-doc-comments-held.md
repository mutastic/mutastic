- **Public code can't go in without a doc comment.** `checkDocComments`, part of `just check`, fails
  on a public declaration that has none, and names its file and line. It never asks for `@param` or
  `@return`. With it, the Java edition meets the contract's D6, its last docs requirement pending.
