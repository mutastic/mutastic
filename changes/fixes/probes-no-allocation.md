- **A test that asserts code allocates nothing passes under mutastic, as it does without it.** The
  coverage pass records the whole-number arguments each method starts with. It boxed each one
  outside -128..127 into a `Long` on every call, a value it had already seen included, so a
  method called with the same date each time allocated 24 bytes a call it doesn't. A test
  measuring allocation failed during coverage. The values are now kept in plain arrays, and
  recording one allocates nothing.
