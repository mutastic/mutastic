package io.mutastic.api;

import java.util.List;

/// A test that failed with no mutant in among the tests a mutant ran, in their order, where the
/// full suite passes (decision 39): one that trips on what a test before it left behind. Its
/// failures there weren't catches, and those mutants were judged on the full suite instead. Not
/// flaky: its other catches count.
///
/// @param after the tests listed before it where it first failed that way; when it was listed
///   first, the others there
/// @param mutants the mutants judged on the full suite because it failed without them, by id, in
///   the order found
@Internal
public record OrderDependent(String test, List<String> after, List<String> mutants) {
  /// Copies `after` and `mutants`, so lists changed later don't change it.
  public OrderDependent {
    after = List.copyOf(after);
    mutants = List.copyOf(mutants);
  }
}
