package io.mutastic.report;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.FoldedConstant;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class NotMutatedTest {
  @Test
  void namesEachItemWithItsCountAndSaysWhy() {
    var folded =
        List.of(
            new FoldedConstant("Timeouts.forConnection()", 3),
            new FoldedConstant("Timeouts.week()", 1));

    assertThat(NotMutated.constants(folded))
        .hasValue(
            "not mutated: constant (4), in `Timeouts.forConnection()` (3), `Timeouts.week()` (1);"
                + " javac works out a constant expression when the class compiles, so the class"
                + " file has no operator to change");
  }

  /// kotlinc's are said to be kotlinc's; when each compiler worked some out, both are named.
  @Test
  void namesTheCompilerThatWorkedThemOut() {
    var kotlin = new FoldedConstant("Timeouts.week()", 1, FoldedConstant.Compiler.KOTLINC);
    var java = new FoldedConstant("Limits.bucket()", 2, FoldedConstant.Compiler.JAVAC);

    assertThat(NotMutated.constants(List.of(kotlin)))
        .hasValue(
            "not mutated: constant (1), in `Timeouts.week()` (1); kotlinc works out a constant"
                + " expression when the class compiles, so the class file has no operator to"
                + " change");
    assertThat(NotMutated.constants(List.of(java, kotlin)))
        .hasValueSatisfying(line ->
            assertThat(line)
                .endsWith(
                    "`Timeouts.week()` (1); javac and kotlinc work out constant expressions when"
                        + " the classes compile, so the class files have no operator to change"));
  }

  /// Five are named, then how many more.
  @Test
  void namesFiveThenCountsTheRest() {
    var folded =
        IntStream.rangeClosed(1, 7)
            .mapToObj(at -> new FoldedConstant("A.m" + at + "()", 1))
            .toList();

    assertThat(NotMutated.constants(folded))
        .hasValueSatisfying(line ->
            assertThat(line)
                .startsWith("not mutated: constant (7), in `A.m1()` (1), ")
                .contains("`A.m5()` (1) and 2 more; javac")
                .doesNotContain("A.m6()"));
  }

  @Test
  void fiveAreNamedWithNoMore() {
    var folded =
        IntStream.rangeClosed(1, 5)
            .mapToObj(at -> new FoldedConstant("A.m" + at + "()", 1))
            .toList();

    assertThat(NotMutated.constants(folded))
        .hasValueSatisfying(line -> assertThat(line).contains("`A.m5()` (1); javac"));
  }

  @Test
  void nothingFoldedSaysNothing() {
    assertThat(NotMutated.constants(List.of())).isEmpty();
  }

  /// A name is the project's text: what can't be seen in it is escaped.
  @Test
  void aNameIsEscaped() {
    assertThat(NotMutated.constants(List.of(new FoldedConstant("A.b\u202Ec()", 1))))
        .hasValueSatisfying(line -> assertThat(line).contains("`A.b\\u202ec()` (1)"));
  }
}
