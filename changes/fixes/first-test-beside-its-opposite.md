- **The first test of an `||` is read the right way beside a test with the opposite operator.**
  In `if (a > 0 || b <= 2)`, the card for a mutant of `a > 0` named `a <= 0`, said the wrong
  value, and showed the change in `b <= 2`: the statement had both `>` and `<=`, so the jump was
  taken for javac's usual inverted one. Each test is now read by itself, `a > 0` against `a <= 0`.
