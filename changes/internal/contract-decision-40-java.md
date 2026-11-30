- **The Java edition's side of decision 40 is its coverage pass.** It runs every test one at a time
  in the build's declaration order, so it is decision 40's probe, and a test that fails there is
  named flaky and left out, or stops the run: stricter than decision 40, so Java never has suspects
  or the note. N97 records it as an engine difference, in place of N96, which held only the Java
  edition's side once the Rust edition had done its own.
