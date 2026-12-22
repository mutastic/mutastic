package io.mutastic.report;

import io.mutastic.api.FoldedConstant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/// What every format says of the code mutastic found and didn't mutate (decision 82): in the Java
/// edition, the constant expressions javac and kotlinc work out as they compile.
public final class NotMutated {
  /// Why such code has no mutants, as every format says it, when javac worked it all out.
  public static final String CONSTANT_REASON =
      "javac works out a constant expression when the class compiles, so the class file has no"
          + " operator to change";

  /// Why, when kotlinc worked it all out.
  public static final String KOTLIN_REASON =
      "kotlinc works out a constant expression when the class compiles, so the class file has no"
          + " operator to change";

  /// Why, when each worked some out.
  public static final String BOTH_REASON =
      "javac and kotlinc work out constant expressions when the classes compile, so the class"
          + " files have no operator to change";

  private NotMutated() {}

  /// ``not mutated: constant (5), in `Pricing.secondsInADay()` (2), `Pricing.bucket()` (1) and 2
  /// more; javac works out …``, or kotlinc, or both: the items with the most first, then by name,
  /// the first [FoldedConstant#NAMED] named; none when there's nothing. It quotes the project's
  /// names, so an agent reads it inside the fence.
  public static Optional<String> constants(List<FoldedConstant> folded) {
    int total = FoldedConstant.total(folded);
    if (total == 0) {
      return Optional.empty();
    }
    var named =
        folded.stream()
            .limit(FoldedConstant.NAMED)
            .map(item -> "`%s` (%d)".formatted(Untrusted.value(item.item()), item.mutants()))
            .collect(Collectors.joining(", "));
    int more = Math.max(0, folded.size() - FoldedConstant.NAMED);
    return Optional.of(
        "not mutated: constant (%d), in %s%s; %s"
            .formatted(
                total, named, more == 0 ? "" : " and %d more".formatted(more), reason(folded)));
  }

  /// Why, by the compilers that worked them out.
  private static String reason(List<FoldedConstant> folded) {
    var compilers = folded.stream().map(FoldedConstant::compiler).distinct().toList();
    if (compilers.size() > 1) {
      return BOTH_REASON;
    }
    return compilers.contains(FoldedConstant.Compiler.KOTLINC) ? KOTLIN_REASON : CONSTANT_REASON;
  }
}
