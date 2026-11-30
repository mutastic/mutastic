- **The editions' contract has decision 42: a call to the project's own method that only writes
  output is arid.** `logRequest(r)`, whose body is only `log.info(…)`, was counted at every call
  site while the log line inside it was skipped. Both editions now skip such a call as
  `mutastic:output`: Java by the bytecode, never by a name, `arid: only calls a method that only
  writes output`; Rust by the source, `arid: only calls a function that only writes output`, with
  a value only fed to one as `arid: only feeds …`. The Rust binding gains those reasons; the Java
  binding gains its own with the Java edition's rule.
