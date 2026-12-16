package io.mutastic.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.api.Test;

/// A test beside its display name (decision 83): the name quoted and escaped as a Java string, as
/// proptastic's failure header shows it, so what's hidden in it can't hide or reorder the line.
class ShownNamesTest {
  @Test
  void aDisplayNameFollowsTheTestQuoted() {
    assertThat(ShownNames.of("SortTest#keepsSize", Optional.of("sorting keeps every element")))
        .isEqualTo("SortTest#keepsSize (\"sorting keeps every element\")");
    assertThat(ShownNames.of("SortTest#keepsSize", Optional.empty()))
        .isEqualTo("SortTest#keepsSize");
  }

  @Test
  void quotesBackslashesAndControlCharactersAreJavasEscapes() {
    assertThat(ShownNames.literal("a \"b\" \\ c\nd\te\rf\bg\fh\u001bi"))
        .isEqualTo("\"a \\\"b\\\" \\\\ c\\nd\\te\\rf\\bg\\fh\\u001bi\"");
  }

  /// A bidi override and a tag character, past `ffff`, are escaped as Java writes them: the latter
  /// as its two UTF-16 halves.
  @Test
  void invisibleCharactersAreEscaped() {
    assertThat(
            ShownNames.literal(
                "a" + Character.toString(0x202E) + "b" + Character.toString(0xE0041) + "c"))
        .isEqualTo("\"a\\u202eb\\udb40\\udc41c\"");
  }

  @Test
  void aLongNameIsCutAsAnyValueIs() {
    assertThat(ShownNames.literal("x".repeat(250)))
        .isEqualTo("\"" + "x".repeat(200) + "…(50 more chars)\"");
  }

  @Test
  void whatIsShownAsIsStaysSo() {
    assertThat(ShownNames.literal("größer → 100 €")).isEqualTo("\"größer → 100 €\"");
  }
}
