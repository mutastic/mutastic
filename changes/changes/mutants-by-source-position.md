- **`mutastic mutants` lists mutants by where they are in the source.** The list goes by file,
  then line, then column, where it went in the order the classes' bytecode has them, so `18:7`
  comes before `18:20`. Only the order changes: the same mutants, with the same ids, and no score
  moves. The Rust edition will list them the same way.
