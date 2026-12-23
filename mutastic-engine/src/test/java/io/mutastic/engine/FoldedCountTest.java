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

  /// A warning isn't an error: a parameter of a type to be removed, which javac warns of but
  /// compiles.
  @Test
  void aClassJavacWarnsOfIsCounted() {
    var counted =
        FoldedCount.of(
            List.of(
                new FoldedSources.Folded(
                    "a.Warned", "Warned.f()", List.of("int", "SecurityManager"), "p0 * p0")),
            Policy.NONE);

    assertThat(counted).isEqualTo(Map.of("Warned.f()", 1));
  }

  @Test
  void anExpressionNoOperatorChangesIsntThere() {
    var counted =
        FoldedCount.of(
            List.of(
                new FoldedSources.Folded("a.Fine", "Fine.not()", List.of("int"), "~p0"),
                new FoldedSources.Folded("a.Fine", "Fine.f()", List.of("int", "int"), "p0 * p1")),
            Policy.NONE);

    assertThat(counted).isEqualTo(Map.of("Fine.f()", 1));
  }

  /// Whichever class javac comes to first, the one with an error is the only one left out.
  @Test
  void aClassThatDoesntCompileAfterOneThatDoesIsLeftOut() {
    var counted =
        FoldedCount.of(
            List.of(
                new FoldedSources.Folded("a.Fine", "Fine.f()", List.of("int", "int"), "p0 * p1"),
                new FoldedSources.Folded("b.Broken", "Broken.f()", List.of("int"), "p0 - true")),
            Policy.NONE);

    assertThat(counted).isEqualTo(Map.of("Fine.f()", 1));
  }

  @Test
  void nothingFoldedHasNothingToCount() {
    assertThat(FoldedCount.of(List.of(), Policy.NONE)).isEmpty();
    assertThat(
            FoldedCount.of(
                List.of(),
                Policy.NONE,
                () -> {
                  throw new AssertionError("javac started with nothing to count");
                }))
        .isEmpty();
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
