package io.mutastic.engine;

import java.util.Optional;

/// A mutant's covering tests' run, and the catcher whose catch didn't repeat, if one didn't.
record Tested(TestWorker.Run run, Optional<String> unconfirmed) {
  /// The same, with `unconfirmed` as the catcher whose catch didn't repeat, unless one after it
  /// didn't either.
  Tested withUnconfirmed(Optional<String> earlier) {
    return new Tested(run, unconfirmed.or(() -> earlier));
  }
}
