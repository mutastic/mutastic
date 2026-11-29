- **The editions' contract has the arid rule `mutastic:c-results`, for the Rust edition.** A check
  that only stops the program when a C call failed, `if rc != 0 { panic!(…) }` after a `libc`
  call, is arid there: no test can make the C library fail. Decision 36 says what it skips, and
  N94 says why the Java edition has none: bytecode calls no C function, bar JNI. The Arid rules
  page gains its section, and `mutastic.yaml`'s schema takes the id.
