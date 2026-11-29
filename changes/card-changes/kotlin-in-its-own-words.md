- **A Kotlin card says what the line says, not what kotlinc compiled it to.** A null check kotlinc
  keeps on the stack read "the `==` check is always false" on a line with no `==`. Now it's "the
  `?.` call never runs", "the `?:` default is never used", "`requireNotNull` lets a `null`
  through", and, from an older kotlinc, "the `as` cast lets a `null` through" or "the `!!` always
  throws a `NullPointerException`". Where a line has two such checks that kotlinc could have
  compiled to the same jump, as in `a?.b ?: c`, the card keeps the jump's words rather than guess.
  And the code a card quotes reads as the line does: `iv.index` for `iv.getIndex()`,
  `Debug.verbose` for `Debug.Companion.getVerbose()`, `a == b` for `Intrinsics.areEqual(a, b)`,
  `indent()` for a local function's `render$indent()`, and no `this.` where the line has none.
