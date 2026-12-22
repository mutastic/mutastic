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

  /// Each compiler's items, merged, still the most first, then by name; javac's unless said.
  @Test
  void itemsKeepTheCompilerThatWorkedThemOut() {
    var kotlin =
        FoldedConstant.byMost(Map.of("TimeoutsKt.week()", 2), FoldedConstant.Compiler.KOTLINC);
    var java = FoldedConstant.byMost(Map.of("Limits.bucket()", 3, "Limits.c()", 2));

    assertThat(FoldedConstant.byMost(java.reversed().stream().toList()))
        .containsExactly(java.toArray(FoldedConstant[]::new));
    assertThat(kotlin)
        .containsExactly(
            new FoldedConstant("TimeoutsKt.week()", 2, FoldedConstant.Compiler.KOTLINC));
    assertThat(java.getFirst().compiler()).isEqualTo(FoldedConstant.Compiler.JAVAC);
    assertThat(FoldedConstant.Compiler.KOTLINC.named()).isEqualTo("kotlinc");
    assertThat(FoldedConstant.Compiler.JAVAC.named()).isEqualTo("javac");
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
