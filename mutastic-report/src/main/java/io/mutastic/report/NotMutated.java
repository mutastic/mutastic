package io.mutastic.report;

import io.mutastic.api.FoldedConstant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/// What every format says of the code mutastic found and didn't mutate (decision 82): in the Java
/// edition, the constant expressions javac works out as it compiles.
public final class NotMutated {
  /// Why such code has no mutants, as every format says it.
  public static final String CONSTANT_REASON =
      "javac works out a constant expression when the class compiles, so the class file has no"
          + " operator to change";

  private NotMutated() {}

  /// ``not mutated: constant (5), in `Pricing.secondsInADay()` (2), `Pricing.bucket()` (1) and 2
  /// more; javac works out …``: the items with the most first, then by name, the first
  /// [FoldedConstant#NAMED] named; none when there's nothing. It quotes the project's names, so an
  /// agent reads it inside the fence.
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
                total, named, more == 0 ? "" : " and %d more".formatted(more), CONSTANT_REASON));
  }
}
