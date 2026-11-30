- **The editions' contract: the Swift edition gives a caught mutant's `failureOrigin`.** S4 no
  longer lists it, and S7 records why a catch by a thrown error is `unknown` there, where the Java
  and Rust editions say `code` or `test`: a Swift error carries no stack, and neither test library
  says where it was thrown.
