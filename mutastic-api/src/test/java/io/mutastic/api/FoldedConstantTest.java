package io.mutastic.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

class FoldedConstantTest {
  /// The most first, then by name, whatever order they come in; an item with none isn't one.
  @Test
  void itemsComeWithTheMostFirstThenByName() {
    var folded =
        FoldedConstant.byMost(
            new TreeMap<>(
                Map.of(
                    "Timeouts.week()", 1,
                    "Timeouts.forConnection()", 3,
                    "Limits.bucket()", 1,
                    "Limits.none()", 0)));

    assertThat(folded)
        .containsExactly(
            new FoldedConstant("Timeouts.forConnection()", 3),
            new FoldedConstant("Limits.bucket()", 1),
            new FoldedConstant("Timeouts.week()", 1));
  }

  @Test
  void theTotalIsEveryItemsMutants() {
    assertThat(
            FoldedConstant.total(
                List.of(new FoldedConstant("A.a()", 3), new FoldedConstant("B.b()", 2))))
        .isEqualTo(5);
    assertThat(FoldedConstant.total(List.of())).isZero();
  }
}
