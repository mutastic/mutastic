package io.mutastic.api;

/// A kind of change mutastic makes: one of its own ([BuiltIn]), or one a plugin or rules file adds
/// ([Mutator], or for a change to a class as a whole [ClassMutator]). How each finds its sites and
/// rewrites them is the engine's, or the mutator's own.
///
/// Operators work on two kinds of site, counted apart: instructions (arithmetic, branches, returns)
/// and calls. A new operator never shifts the ids of existing mutants.
public sealed interface Operator permits BuiltIn, Mutator, ClassMutator {
  /// `mutastic/boundary`, `stream/remove-stage`: how reports, rules and `--operators` name it.
  String id();

  /// What it changes, and when a test misses that, in plain words: for `mutastic explain`.
  String explanation();

  /// Whether it works on call sites rather than instruction sites.
  boolean onCalls();

  /// Which set of operators it's in: what runs unless `--operators` says otherwise.
  Tier tier();

  /// The tiers operators come in. A run takes `defaults` unless told otherwise; `stronger` adds the
  /// operators that find more but cost more, or need more care to read; `extended` holds the
  /// operators on modern APIs (streams, `Optional`, switch arms, regular expressions, exceptions),
  /// chosen on top of another set: `--operators=defaults,extended`.
  enum Tier {
    /// `defaults`: the operators a run takes unless told otherwise.
    DEFAULTS,
    /// `stronger`: operators that find more but cost more, or need more care to read.
    STRONGER,
    /// `extended`: operators on modern APIs, chosen on top of another set.
    EXTENDED;

    /// `defaults`, `stronger`, `extended`: as `--operators` and a rules file's `tier:` take it.
    public String word() {
      return name().toLowerCase(java.util.Locale.ROOT);
    }
  }
}
