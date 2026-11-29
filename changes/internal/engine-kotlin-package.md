- **The engine's Kotlin code is a part of its own, `io.mutastic.engine.kotlin`.** What kotlinc
  writes that isn't in the source (data class methods, `lateinit` checks, default-argument
  stand-ins, coroutine state, Compose's machinery, kotlinc's names) moved out of the engine's flat
  package, and the bytecode helpers it shares with the core into `io.mutastic.engine.code`.
  ArchitectureTest holds both: a part uses only the api and `engine.code`, and `engine.code` names
  nothing else of the engine. Nothing a run does changes.
