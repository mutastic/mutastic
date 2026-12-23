package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.engine.KotlinTokens.Kind;
import io.mutastic.engine.KotlinTokens.Text;
import io.mutastic.engine.KotlinTokens.Token;
import java.util.List;
import org.junit.jupiter.api.Test;

class KotlinTokensTest {
  private static List<String> texts(String source) {
    return KotlinTokens.of(source).stream().map(Token::text).toList();
  }

  /// Words, numbers, operators the longest first; no comments, nested or not, and no shebang.
  @Test
  void readsWordsNumbersAndOperators() {
    assertThat(texts("#!/usr/bin/env kotlin\nval x = a?.b ?: 1_000L..<2 // c\n/* d /* e */ f */ g"))
        .containsExactly("val", "x", "=", "a", "?.", "b", "?:", "1_000L", "..<", "2", "g");
    assertThat(texts("a===b!==c::d->e!!.f`if` .5 0x1F 1e-3f #"))
        .containsExactly(
            "a", "===", "b", "!==", "c", "::", "d", "->", "e", "!!", ".", "f", "if", ".5", "0x1F",
            "1e-3f", "#");
    assertThat(texts("#!only")).isEmpty();
    assertThat(texts("`open")).containsExactly("open");
  }

  /// Whether a line break, or any space, comes before each token.
  @Test
  void keepsWhatComesBeforeEachToken() {
    var tokens = KotlinTokens.of("a\n/* x\n */ b c@d");

    assertThat(tokens)
        .extracting(Token::lineBefore)
        .containsExactly(false, true, false, false, false);
    assertThat(tokens).extracting(Token::joined).containsExactly(false, false, false, true, true);
  }

  /// A string is one token, its templates each its own tokens; a character is one too.
  @Test
  void readsStringsWithTheirTemplates() {
    var tokens = KotlinTokens.of("\"a\\\"${b + \"}\"} $c\" \"\"\"r${d}\"\"\"\" 'x' '\\''");

    assertThat(tokens)
        .extracting(Token::kind)
        .containsExactly(Kind.STRING, Kind.STRING, Kind.CHARACTER, Kind.CHARACTER);
    assertThat(tokens.get(0).templates()).hasSize(1);
    assertThat(tokens.get(0).templates().getFirst())
        .extracting(Token::text)
        .containsExactly("b", "+", "\"}\"");
    assertThat(tokens.get(1).text()).isEqualTo("\"\"\"r${d}\"\"\"\"");
    assertThat(tokens.get(3).text()).isEqualTo("'\\''");
    assertThat(texts("\"open")).containsExactly("\"open");
    assertThat(texts("'open")).containsExactly("'open");
    assertThat(texts("\"${a")).containsExactly("\"${a");
  }

  /// Where each bracket closes, or the end when none does; `<…>` as type parameters close.
  @Test
  void findsWhereBracketsClose() {
    var text = Text.of(KotlinTokens.of("f(a[b]) { c } ( ] )"));

    assertThat(text.close(1)).isEqualTo(6);
    assertThat(text.close(3)).isEqualTo(5);
    assertThat(text.close(7)).isEqualTo(9);
    assertThat(text.close(10)).isEqualTo(11);
    assertThat(text.at(-1)).isSameAs(KotlinTokens.END);
    assertThat(text.at(text.size())).isSameAs(KotlinTokens.END);
    assertThat(Text.of(KotlinTokens.of("(")).close(0)).isEqualTo(1);
    var angles = KotlinTokens.of("<A<B>, C> x < y = z");
    assertThat(KotlinTokens.angles(angles, 0)).isEqualTo(8);
    assertThat(KotlinTokens.angles(angles, 9)).isEqualTo(10);
    assertThat(KotlinTokens.angles(KotlinTokens.of("< { >"), 0)).isEqualTo(1);
    assertThat(KotlinTokens.angles(KotlinTokens.of("< ; >"), 0)).isEqualTo(1);
  }

  /// A comment to the end, with no line break after it, or one never closed, ends the tokens; a
  /// line break in a block comment is one before the next token.
  @Test
  void readsCommentsToTheirEnd() {
    assertThat(texts("a // end")).containsExactly("a");
    assertThat(texts("a /* never closed")).containsExactly("a");
    assertThat(KotlinTokens.of("a /* x\n */ b").get(1).lineBefore()).isTrue();
    assertThat(KotlinTokens.of("a /* x */ b").get(1).lineBefore()).isFalse();
  }

  /// A template's braces nest; a raw string has no escapes, and ends at its last `"`.
  @Test
  void readsWhatsInStringsAsKotlinDoes() {
    var template = KotlinTokens.of("\"${ run { 1 } }\" x").getFirst().templates().getFirst();
    assertThat(template).extracting(Token::text).containsExactly("run", "{", "1", "}");
    assertThat(texts("\"\"\"a\\\"\"\" b")).containsExactly("\"\"\"a\\\"\"\"", "b");
    assertThat(texts("\"a\\\"\" b")).containsExactly("\"a\\\"\"", "b");
    assertThat(texts("\"\"\"\"a\"\"\"\" b")).containsExactly("\"\"\"\"a\"\"\"\"", "b");
    assertThat(texts("\"\"\"a\"\"\"")).containsExactly("\"\"\"a\"\"\"");
    assertThat(texts("\"a\"\"b\"")).containsExactly("\"a\"", "\"b\"");
    assertThat(texts("\"${ a { b } c }\" d").getLast()).isEqualTo("d");
  }

  /// An operator Kotlin doesn't have is a character of its own; a `.` after a word, with nothing
  /// after it, is no number.
  @Test
  void readsWhatItDoesntKnowACharacterAtATime() {
    assertThat(texts("a ^~ b")).containsExactly("a", "^", "~", "b");
    assertThat(texts("a.")).containsExactly("a", ".");
    assertThat(texts("a.b")).containsExactly("a", ".", "b");
  }

  /// A word is no operator, and an operator no word, though their text is the same.
  @Test
  void tellsAWordFromAnOperator() {
    var word = KotlinTokens.of("`+`").getFirst();
    var operator = KotlinTokens.of("+").getFirst();

    assertThat(word.is("+")).isFalse();
    assertThat(word.isWord("+")).isTrue();
    assertThat(operator.isWord("+")).isFalse();
    assertThat(operator.is("+")).isTrue();
  }

  /// `<` that no `>` closes before the end, a `{`, a `=` or a `;` is no type's.
  @Test
  void takesAnglesOnlyWhereATypesAre() {
    assertThat(KotlinTokens.angles(KotlinTokens.of("< A"), 0)).isEqualTo(1);
    assertThat(KotlinTokens.angles(KotlinTokens.of("< a = b >"), 0)).isEqualTo(1);
    assertThat(KotlinTokens.angles(KotlinTokens.of("x < y"), 1)).isEqualTo(2);
  }

  @Test
  void findsWhereABracketOpens() {
    var text = Text.of(KotlinTokens.of("f(a[b]) }"));

    assertThat(text.open(6)).isEqualTo(1);
    assertThat(text.open(5)).isEqualTo(3);
    assertThat(text.open(7)).isEqualTo(-1);
    assertThat(text.open(0)).isEqualTo(-1);
  }
}
