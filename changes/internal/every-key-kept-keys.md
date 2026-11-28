- **1.4.1's kept every-key `mutastic.yaml` has `timeout-ceiling` and a rule's `arid`.** The
  release preflight refused 1.5.0 while the file lacked a key the Configuration guide's every-key
  example has: `timeout-ceiling`, new in #272, and `rules[].arid`, missed earlier. Both are in, as
  the guide has them, with the file's `.read` written again by `just ids`, so the hold after 1.5.0
  keeps them.
