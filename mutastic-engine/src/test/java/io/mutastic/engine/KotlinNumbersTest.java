package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class KotlinNumbersTest {
  @Test
  void endsWhereTheLiteralDoes() {
    assertThat(KotlinNumbers.end("x 0xFF_00L y", 2)).isEqualTo(10);
    assertThat(KotlinNumbers.end("0B1010u.", 0)).isEqualTo(7);
    assertThat(KotlinNumbers.end("1.5e+3F)", 0)).isEqualTo(7);
    assertThat(KotlinNumbers.end("1.e", 0)).isEqualTo(1);
    assertThat(KotlinNumbers.end("2.toLong()", 0)).isEqualTo(1);
    assertThat(KotlinNumbers.end("3E7", 0)).isEqualTo(3);
    assertThat(KotlinNumbers.end("4e", 0)).isEqualTo(2);
    assertThat(KotlinNumbers.end("5", 0)).isEqualTo(1);
    assertThat(KotlinNumbers.end("6.", 0)).isEqualTo(1);
    assertThat(KotlinNumbers.end("0X1F)", 0)).isEqualTo(4);
    assertThat(KotlinNumbers.end("0b11)", 0)).isEqualTo(4);
    assertThat(KotlinNumbers.end("1+2", 0)).isEqualTo(1);
    assertThat(KotlinNumbers.end("2ex", 0)).isEqualTo(2);
  }

  /// An `Int` when it fits one, else a `Long`, as kotlinc types a literal with no suffix.
  @Test
  void typesEachAsKotlincDoes() {
    assertThat(KotlinNumbers.type("2147483647")).hasValue("int");
    assertThat(KotlinNumbers.type("2147483648")).hasValue("long");
    assertThat(KotlinNumbers.type("0x7FFF_FFFF")).hasValue("int");
    assertThat(KotlinNumbers.type("0xFFFFFFFF")).hasValue("long");
    assertThat(KotlinNumbers.type("0b11")).hasValue("int");
    assertThat(KotlinNumbers.type("0xFf")).hasValue("int");
    assertThat(KotlinNumbers.type("0xE")).hasValue("int");
    assertThat(KotlinNumbers.type("1L")).hasValue("long");
    assertThat(KotlinNumbers.type("1f")).hasValue("float");
    assertThat(KotlinNumbers.type("1.5F")).hasValue("float");
    assertThat(KotlinNumbers.type("1.5")).hasValue("double");
    assertThat(KotlinNumbers.type("1e3")).hasValue("double");
    assertThat(KotlinNumbers.type("3u")).isEqualTo(Optional.empty());
    assertThat(KotlinNumbers.type("3UL")).isEmpty();
  }

  @Test
  void knowsAWholeNumberOtherThanZero() {
    assertThat(KotlinNumbers.isWholeNonZero("2")).isTrue();
    assertThat(KotlinNumbers.isWholeNonZero("0x10L")).isTrue();
    assertThat(KotlinNumbers.isWholeNonZero("0b1")).isTrue();
    assertThat(KotlinNumbers.isWholeNonZero("0")).isFalse();
    assertThat(KotlinNumbers.isWholeNonZero("0x0")).isFalse();
    assertThat(KotlinNumbers.isWholeNonZero("0L")).isFalse();
    assertThat(KotlinNumbers.isWholeNonZero("2.0")).isFalse();
    assertThat(KotlinNumbers.isWholeNonZero("2u")).isFalse();
  }
}
