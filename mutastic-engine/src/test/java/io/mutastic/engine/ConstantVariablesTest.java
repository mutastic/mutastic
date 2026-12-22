package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/// Which names a file declares as constants, by the type each has: `v`'s value is the name asked
/// about.
class ConstantVariablesTest {
  @Test
  void aFinalVariableWithAConstantValueIsOne() {
    assertThat(typeOf("final int A = 1; Object v = A;")).isEqualTo("int");
  }

  /// The variable's type, not its value's: `long`, though `1` is an `int`.
  @Test
  void itHasItsDeclaredType() {
    assertThat(typeOf("final long A = 1; Object v = A;")).isEqualTo("long");
  }

  @Test
  void oneDeclaredAfterTheConstantItNamesIsOne() {
    assertThat(typeOf("final int A = Z + 1; final int Z = 2; Object v = A;")).isEqualTo("int");
  }

  @Test
  void anInterfacesFieldIsFinalWithoutSayingSo() {
    assertThat(typeOf("interface K { int A = 1; } Object v = K.A;")).isEqualTo("int");
  }

  @Test
  void anAnnotationsFieldIsToo() {
    assertThat(typeOf("@interface K { int A = 1; } Object v = K.A;")).isEqualTo("int");
  }

  @Test
  void aVariableThatIsntFinalIsntOne() {
    assertThat(typeOf("static int A = 1; Object v = A;")).isEqualTo("none");
  }

  @Test
  void oneOfAnotherTypeIsntOne() {
    assertThat(typeOf("final Integer A = 1; Object v = A;")).isEqualTo("none");
  }

  @Test
  void oneWithoutAValueIsntOne() {
    assertThat(typeOf("final int A; Fixture() { A = 1; } Object v = A;")).isEqualTo("none");
  }

  @Test
  void oneWhoseValueIsntConstantIsntOne() {
    assertThat(typeOf("final int A = Math.abs(1); Object v = A;")).isEqualTo("none");
  }

  /// Two that name each other are never worked out.
  @Test
  void aCycleIsntOne() {
    assertThat(typeOf("final int A = Z; final int Z = A; Object v = A;")).isEqualTo("none");
  }

  /// A name given to something else too may mean that where it's used.
  @Test
  void aNameTheFileGivesAParameterIsntOne() {
    assertThat(typeOf("final int A = 1; void f(int A) {} Object v = A;")).isEqualTo("none");
  }

  /// Declared twice as constants of one type, it's one wherever it's used.
  @Test
  void twoConstantsOfOneTypeAndName() {
    assertThat(typeOf("final int A = 1; class N { final int A = 2; } Object v = A;"))
        .isEqualTo("int");
  }

  @Test
  void twoConstantsOfOneNameAndTwoTypesArent() {
    assertThat(typeOf("final int A = 1; class N { final long A = 2; } Object v = A;"))
        .isEqualTo("none");
  }

  /// One of two by a name isn't constant, so the name may mean it.
  @Test
  void aConstantAndAFinalThatIsntOneArent() {
    assertThat(typeOf("final int A = 1; class N { final int A = Math.abs(2); } Object v = A;"))
        .isEqualTo("none");
  }

  @Test
  void aLocalConstantIsOne() {
    assertThat(typeOf("void f() { final int A = 1; } Object v = A;")).isEqualTo("int");
  }

  @Test
  void aLambdasParameterIsntOne() {
    assertThat(
            typeOf(
                "final int A = 1; java.util.function.IntUnaryOperator f = A -> 2; Object v = A;"))
        .isEqualTo("none");
  }

  private static String typeOf(String members) {
    var parsed = ParsedClass.of("class Fixture { " + members + " }");
    return parsed.constants().typeOf(parsed.value()).orElse("none");
  }
}
