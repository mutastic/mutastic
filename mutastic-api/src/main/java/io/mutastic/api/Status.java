package io.mutastic.api;

/// What happened to a mutant. Reports say "caught" and "missed"; the JSONL stream uses the
/// mutation-testing report schema's names, so it folds into tools that read that schema.
@Internal
public enum Status {
  /// A test failed with the mutant in.
  CAUGHT("Killed"),
  /// Every test that reaches the mutant still passes: a gap in the tests.
  MISSED("Survived"),
  /// The tests didn't finish in time, usually a loop that no longer ends. Counts as caught.
  TIMED_OUT("Timeout"),
  /// No test reaches the mutant's line.
  NOT_COVERED("NoCoverage"),
  /// Never run, for the reason on the mutant: left out of the score.
  SKIPPED("Ignored"),
  /// Every test that reaches the mutant's line passed without running its code, as when something
  /// kept for the whole test JVM, a security provider's registration say, held the class from
  /// before the mutant was in: the tests never met it. Left out of the score (decision 71).
  NOT_REACHED("NotReached");

  private final String schemaName;

  Status(String schemaName) {
    this.schemaName = schemaName;
  }

  /// The mutation-testing report schema's name for it, `Killed`: what the JSONL stream writes.
  public String schemaName() {
    return schemaName;
  }

  /// Whether the tests noticed the change.
  public boolean detected() {
    return this == CAUGHT || this == TIMED_OUT;
  }
}
