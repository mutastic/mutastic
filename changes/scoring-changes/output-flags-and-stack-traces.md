- **A flag that only decides whether output is written is skipped as arid, and so is
  `printStackTrace()`.** A log level's check around nothing but output was skipped; a flag read for
  the same now is too: a boolean field, `if (verbose)`, or a Kotlin property, `if (Debug.verbose)
  println(s)`, read through a getter that only gives the field and can't be overridden. A getter
  that does more keeps the check counted. `e.printStackTrace()` prints to `System.err`, and is
  output like a `System.err` print. kotlinc's `println("… $x")`, which puts `System.out` under the
  text it built, is now known as a print to the console too. Scores can rise where a project logs
  this way. See [Arid code](https://docs.mutastic.io/reference/arid/#output).
