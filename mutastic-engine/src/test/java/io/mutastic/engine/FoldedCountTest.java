package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.Policy;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FoldedCountTest {
  /// A class javac won't take is counted as nothing, and the others as they are.
  @Test
  void aClassThatDoesntCompileIsLeftOut() {
    var counted =
        FoldedCount.of(
            List.of(
                new FoldedSources.Folded("a.Broken", "Broken.f()", List.of("int"), "p0 +"),
                new FoldedSources.Folded("a.Fine", "Fine.f()", List.of("int", "int"), "p0 * p1")),
            Policy.NONE);

    assertThat(counted).isEqualTo(Map.of("Fine.f()", 1));
  }

  @Test
  void nothingFoldedHasNothingToCount() {
    assertThat(FoldedCount.of(List.of(), Policy.NONE)).isEmpty();
  }

  /// Only the operators that change an operator: the call that keeps the value, which a
  /// `remove-void-call` would take away, isn't the project's code.
  @Test
  void onlyTheOperatorsThatChangeAnOperatorCount() {
    var counted =
        FoldedCount.of(
            List.of(new FoldedSources.Folded("a.Fine", "Fine.f()", List.of("int"), "-p0")),
            Policy.NONE.withOperators(List.of("all"), List.of()));

    assertThat(counted).isEqualTo(Map.of("Fine.f()", 1));
  }
}
