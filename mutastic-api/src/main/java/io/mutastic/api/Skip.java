package io.mutastic.api;

import java.util.Locale;

/// Why a mutant doesn't run. Skipped mutants stay in the report with their reason and out of the
/// score.
///
/// @param reason in words, after the kind: `trivial getter of name`
public record Skip(Kind kind, String reason) {
  /// What the skip claims: `GENERATED`, `EQUIVALENT` and `UNVIABLE` are facts about the bytecode
  /// (an unviable change wouldn't load, or would never finish); `ARID` is a judgement that the
  /// mutant isn't worth a test; `USER` is the project's own decision.
  public enum Kind {
    /// Code a compiler or a tool wrote, not the source: a try-with-resources close, code marked
    /// `@Generated`.
    GENERATED,
    /// The change can't be told apart from the original.
    EQUIVALENT,
    /// The change wouldn't load, or would never finish.
    UNVIABLE,
    /// Code a test could check but shouldn't have to.
    ARID,
    /// The project's own decision.
    USER
  }

  /// `arid: trivial getter of name`, as reports show it: the kind first, so it can be counted.
  @Override
  public String toString() {
    return kind.name().toLowerCase(Locale.ROOT) + ": " + reason;
  }
}
