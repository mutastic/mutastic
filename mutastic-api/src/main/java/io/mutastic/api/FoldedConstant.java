package io.mutastic.api;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

/// A method with code javac works out as it compiles, a constant expression such as `60 * 60 * 24`,
/// so the class file has its value and no operator to change: how many mutants the run's operators
/// would have made of it, which aren't made (decision 82). They're out of the score.
///
/// @param item the method, as mutastic names one: `Pricing.discount()`; for a lambda in other code,
///   the field whose value it's in (`Pricing.RULE`), the constructor (`new Pricing()`), or the
///   class, for an initialiser block
/// @param mutants how many mutants it would have had, at least 1
@Internal
public record FoldedConstant(String item, int mutants) {
  /// How many items the text formats name before they count the rest.
  public static final int NAMED = 5;

  /// Each item of `counts` with mutants, the most first, then by name.
  public static List<FoldedConstant> byMost(Map<String, Integer> counts) {
    return counts.entrySet().stream()
        .filter(entry -> entry.getValue() > 0)
        .map(entry -> new FoldedConstant(entry.getKey(), entry.getValue()))
        .sorted(
            Comparator.comparingInt(FoldedConstant::mutants)
                .reversed()
                .thenComparing(FoldedConstant::item))
        .toList();
  }

  /// How many mutants `folded` would have had in all.
  public static int total(List<FoldedConstant> folded) {
    return folded.stream().mapToInt(FoldedConstant::mutants).sum();
  }
}
