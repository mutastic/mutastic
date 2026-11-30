- **Decision 42 says how the Swift edition decides an output-only call.** By the source of every
  file of the package: a function that returns nothing and can't wait, throw, change its arguments
  or be replaced, whose body only writes output, and every function of the package by its name does
  the same; its calls are `arid: only calls a function that only writes output`, as in the Rust
  edition, and the values given to them `arid: only feeds …`.
