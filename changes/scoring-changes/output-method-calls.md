- **A call to the code's own method that only writes output is skipped as arid.** `logRequest(r)`,
  whose body is only `log.info("got {}", r)`, had its log line skipped but its call counted at every
  call site. The call is now skipped too, as `arid: only calls a method that only writes output`,
  and a value worked out only for it, as `arid: only feeds a method that only writes output`. It's
  decided by the bytecode, never by a name: the method returns nothing and only writes output, or
  calls another such method, behind a log level's or a flag's check at most; it stores no field and
  calls no other code of the project's; the call can run no other method; and what it's given has
  no side effect. Kotlin's `log(s) { if (Debug.verbose) println(s) }` is one. Scores can rise where
  a project logs through its own methods; `mutate:` and `@DoMutate` bring the calls back with
  `mutastic:output`. See [Arid code](https://docs.mutastic.io/reference/arid/#output).
