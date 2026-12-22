package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/// The type javac gives a constant expression, read from the tree alone, and none for what isn't
/// one: each case is `v`'s value in a class that declares the constants `I` (`int`), `L` (`long`),
/// `B` (`byte`), `C` (`char`), `D` (`double`), `S` (`String`) and `T` (`boolean`), and the variable
/// `x`, which isn't one.
class ConstantExpressionsTest {

  @ParameterizedTest(name = "{0} is {1}")
  @CsvSource(
      delimiter = ';',
      quoteCharacter = '`',
      nullValues = "none",
      value = {
        "1 ; int",
        "1L ; long",
        "1f ; float",
        "1.0 ; double",
        "true ; boolean",
        "'a' ; char",
        "\"a\" ; String",
        "null ; none",
        "(1) ; int",
        "(byte) 1 ; byte",
        "(String) \"a\" ; String",
        "(java.lang.String) S ; String",
        "(Object) 1 ; none",
        "(int) x ; none",
        "-I ; int",
        "L + 1 ; long",
        "1 + x ; none",
        "T ? 1 : x ; none",
        "T ? 1 : \"a\" ; none",
        "T ? \"a\" : 1 ; none",
        "1f & 1 ; none",
        "-B ; int",
        "+C ; int",
        "-D ; double",
        "-T ; none",
        "~I ; int",
        "~L ; long",
        "~D ; none",
        "!T ; boolean",
        "!I ; none",
        "I + 1 ; int",
        "I + L ; long",
        "I + 1f ; float",
        "I + D ; double",
        "B + C ; int",
        "S + I ; String",
        "I + S ; String",
        "T + I ; none",
        "I - T ; none",
        "I * 2 ; int",
        "I / 2 ; int",
        "I % 2 ; int",
        "I << L ; int",
        "L >> 1 ; long",
        "I >>> 1 ; int",
        "D << 1 ; none",
        "I << D ; none",
        "I < L ; boolean",
        "I <= 1 ; boolean",
        "I > 1 ; boolean",
        "I >= 1 ; boolean",
        "I < T ; none",
        "I == L ; boolean",
        "T != false ; boolean",
        "S == \"s\" ; none",
        "I & 1 ; int",
        "I ^ L ; long",
        "T | false ; boolean",
        "I & T ; none",
        "D & 1 ; none",
        "T && true ; boolean",
        "T || I ; none",
        "T ? 1 : 2 ; int",
        "T ? 1 : L ; long",
        "T ? 'a' : 1.5 ; double",
        "T ? S : \"b\" ; String",
        "T ? S : 1 ; none",
        "I ? 1 : 2 ; none",
        "T ? x : 1 ; none",
        "Shapes.MAX ; int",
        "Shapes.MAX + 1 ; int",
        "Other.MAX ; none",
        "this.I ; none",
        "x ; none",
        "x + 1 ; none",
        "Math.abs(1) ; none",
        "I++ ; none",
      })
  void typeOf(String expression, String type) {
    var parsed = ParsedClass.withValue(expression);

    assertThat(parsed.constants().typeOf(parsed.value())).isEqualTo(Optional.ofNullable(type));
  }

  @ParameterizedTest(name = "{0} folds: {1}")
  @CsvSource(
      delimiter = ';',
      quoteCharacter = '`',
      value = {
        "1 + 2 ; true",
        "I ; false",
        "(I) ; false",
        "(byte) 1 ; false",
        "(int) (1 + 2) ; true",
        "-I ; true",
        "T ? 1 : 2 ; true",
        "x + 1 ; false",
      })
  void folds(String expression, boolean folds) {
    var parsed = ParsedClass.withValue(expression);

    assertThat(parsed.constants().folds(parsed.value())).isEqualTo(folds);
  }

  /// The literals and constants it's made of, in the order written, through casts, parentheses and
  /// every operator.
  @ParameterizedTest(name = "{0}")
  @CsvSource(
      delimiter = ';',
      quoteCharacter = '`',
      value = {
        "(1 + I) * (byte) -B ; 1,I,B",
        "T ? L : ~2 ; T,L,2",
        "Shapes.MAX ; Shapes.MAX",
      })
  void leaves(String expression, String leaves) {
    var parsed = ParsedClass.withValue(expression);

    assertThat(parsed.constants().leaves(parsed.value()).stream().map(Object::toString))
        .containsExactly(leaves.split(","));
  }
}
