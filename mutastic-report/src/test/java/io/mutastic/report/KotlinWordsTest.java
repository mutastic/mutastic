package io.mutastic.report;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/// The names a Kotlin card quotes, as the line writes them; what a null check's card says is
/// checked by running it, in `KotlinShapesTest`.
class KotlinWordsTest {
  private static String written(String words, String line) {
    return KotlinNames.on(line).apply(words);
  }

  @Test
  void aGetterTheLineReadsAsAPropertyIsTheProperty() {
    assertThat(written("`iv.getIndex() > 0` is always true", "else if (iv.index > 0) append()"))
        .isEqualTo("`iv.index > 0` is always true");
    assertThat(
            written(
                "`value.getClass().getSuperclass().isEnum()` is always true",
                "} else if (value.javaClass.superclass.isEnum) {"))
        .isEqualTo("`value.javaClass.superclass.isEnum` is always true");
  }

  @Test
  void aGetterTheLineCallsStaysACall() {
    assertThat(written("`box.getSize() > 0` is always true", "if (box.getSize() > 0) {"))
        .isEqualTo("`box.getSize() > 0` is always true");
  }

  @Test
  void aCompanionsMemberIsReachedThroughItsClass() {
    assertThat(written("`Debug.Companion.getVerbose()` is always false", "if (Debug.verbose) {"))
        .isEqualTo("`Debug.verbose` is always false");
  }

  @Test
  void anEqualityIsTheLinesEquals() {
    assertThat(
            written(
                "`Intrinsics.areEqual(ignored, Boolean.valueOf(0))` is always false",
                "(ignored != null || ignored == false)"))
        .isEqualTo("`ignored == false` is always false");
    assertThat(written("`Intrinsics.areEqual(f(a, b), c)` is always true", "if (f(a, b) == c)"))
        .isEqualTo("`f(a, b) == c` is always true");
  }

  @Test
  void thisIsLeftOutOnlyWhereTheLineLeavesItOut() {
    assertThat(written("`this.getPaddingLeft() != null`", "if (paddingLeft != null ||"))
        .isEqualTo("`paddingLeft != null`");
    assertThat(written("`this.getSize() > 0`", "if (this.size > 0)")).isEqualTo("`this.size > 0`");
  }

  @Test
  void wordsOutsideBackticksAreLeftAlone() {
    assertThat(written("no test needs getIndex() here", "iv.index"))
        .isEqualTo("no test needs getIndex() here");
  }

  @Test
  void aNameWithADollarIsTheOneTheLineHas() {
    assertThat(
            written("the call to `appendJsonStringImpl$indent()` is removed", "indent(result, 1)"))
        .isEqualTo("the call to `indent()` is removed");
    assertThat(written("the call to `foundValue$klaxon()` is removed", "world.foundValue()"))
        .isEqualTo("the call to `foundValue()` is removed");
    assertThat(written("`Shapes$Kind.ROUND`", "if (kind == Shapes.Kind.ROUND)"))
        .isEqualTo("`Shapes.Kind.ROUND`");
    assertThat(written("`a$b()`", "neither here")).isEqualTo("`a$b()`");
    assertThat(written("the string `\"a$b\"` becomes `\"\"`", "val s = \"a$b\" + b"))
        .isEqualTo("the string `\"a$b\"` becomes `\"\"`");
  }
}
