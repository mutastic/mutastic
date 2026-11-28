- **Code in a source root the build generates is skipped as generated.** A code generator that
  writes into the build's own directory and adds that directory as a source root (Netflix DGS's
  `build/generated`, an annotation processor's `target/generated-sources/annotations`) wrote code no
  test is meant to reach, and its mutants counted as not covered. They're now skipped as generated
  (`in build/generated, which the build generates`), as code with `@Generated` is. The build
  directory is read from the build's layout, where its classes are compiled to, not from its name.
  A score can rise: a Spring Boot 2.6 project with DGS codegen goes from 19.0% to 26.8%.
