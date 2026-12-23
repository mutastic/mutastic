package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/// The types kotlinc gives an operator over constants, each case checked by compiling it.
class KotlinOperatorsTest {
  @Test
  void writesKotlinsInfixFunctionsAsJavasOperators() {
    assertThat(KotlinOperators.java("shl")).isEqualTo("<<");
    assertThat(KotlinOperators.java("shr")).isEqualTo(">>");
    assertThat(KotlinOperators.java("ushr")).isEqualTo(">>>");
    assertThat(KotlinOperators.java("and")).isEqualTo("&");
    assertThat(KotlinOperators.java("or")).isEqualTo("|");
    assertThat(KotlinOperators.java("xor")).isEqualTo("^");
    assertThat(KotlinOperators.java("*")).isEqualTo("*");
  }

  @Test
  void knowsWhatKotlincWorksOut() {
    for (var folded :
        new String[] {
          "+", "-", "*", "/", "%", "<", ">", "<=", ">=", "==", "!=", "&&", "||", "shl", "xor"
        }) {
      assertThat(KotlinOperators.folds(folded)).as(folded).isTrue();
    }
    for (var left : new String[] {"===", "!==", "?:", "..", "to", "in", "until"}) {
      assertThat(KotlinOperators.folds(left)).as(left).isFalse();
    }
  }

  @Test
  void typesArithmetic() {
    assertThat(KotlinOperators.type("+", "int", "int")).hasValue("int");
    assertThat(KotlinOperators.type("+", "byte", "short")).hasValue("int");
    assertThat(KotlinOperators.type("*", "byte", "byte")).hasValue("int");
    assertThat(KotlinOperators.type("*", "int", "long")).hasValue("long");
    assertThat(KotlinOperators.type("/", "int", "double")).hasValue("double");
    assertThat(KotlinOperators.type("%", "float", "int")).hasValue("float");
    assertThat(KotlinOperators.type("-", "long", "int")).hasValue("long");
    assertThat(KotlinOperators.type("+", "String", "int")).hasValue("String");
    assertThat(KotlinOperators.type("+", "int", "String")).isEmpty();
    assertThat(KotlinOperators.type("+", "char", "int")).hasValue("char");
    assertThat(KotlinOperators.type("+", "char", "long")).isEmpty();
    assertThat(KotlinOperators.type("+", "char", "char")).isEmpty();
    assertThat(KotlinOperators.type("+", "int", "char")).isEmpty();
    assertThat(KotlinOperators.type("-", "char", "char")).hasValue("int");
    assertThat(KotlinOperators.type("-", "char", "int")).hasValue("char");
    assertThat(KotlinOperators.type("-", "char", "long")).isEmpty();
    assertThat(KotlinOperators.type("*", "boolean", "int")).isEmpty();
    assertThat(KotlinOperators.type("*", "int", "boolean")).isEmpty();
    assertThat(KotlinOperators.type("*", "char", "int")).isEmpty();
  }

  @Test
  void typesComparisonsAndEquality() {
    assertThat(KotlinOperators.type("<", "int", "double")).hasValue("boolean");
    assertThat(KotlinOperators.type("<=", "char", "char")).hasValue("boolean");
    assertThat(KotlinOperators.type(">", "char", "int")).isEmpty();
    assertThat(KotlinOperators.type(">=", "int", "char")).isEmpty();
    assertThat(KotlinOperators.type("<", "String", "String")).isEmpty();
    assertThat(KotlinOperators.type("<", "boolean", "boolean")).isEmpty();
    assertThat(KotlinOperators.type("==", "boolean", "boolean")).hasValue("boolean");
    assertThat(KotlinOperators.type("!=", "long", "long")).hasValue("boolean");
    assertThat(KotlinOperators.type("==", "int", "long")).hasValue("boolean");
    assertThat(KotlinOperators.type("==", "String", "String")).isEmpty();
    assertThat(KotlinOperators.type("==", "char", "int")).isEmpty();
    assertThat(KotlinOperators.type("==", "int", "boolean")).isEmpty();
    assertThat(KotlinOperators.type("&&", "boolean", "boolean")).hasValue("boolean");
    assertThat(KotlinOperators.type("||", "boolean", "int")).isEmpty();
    assertThat(KotlinOperators.type("&&", "int", "boolean")).isEmpty();
  }

  @Test
  void typesKotlinsBitwiseFunctions() {
    assertThat(KotlinOperators.type("shl", "long", "int")).hasValue("long");
    assertThat(KotlinOperators.type("ushr", "int", "int")).hasValue("int");
    assertThat(KotlinOperators.type("shr", "int", "long")).isEmpty();
    assertThat(KotlinOperators.type("shl", "byte", "int")).isEmpty();
    assertThat(KotlinOperators.type("and", "int", "int")).hasValue("int");
    assertThat(KotlinOperators.type("or", "boolean", "boolean")).hasValue("boolean");
    assertThat(KotlinOperators.type("xor", "long", "long")).hasValue("long");
    assertThat(KotlinOperators.type("and", "int", "long")).isEmpty();
    assertThat(KotlinOperators.type("or", "double", "double")).isEmpty();
  }

  @Test
  void typesUnaryOperators() {
    assertThat(KotlinOperators.unary("-", "short")).hasValue("int");
    assertThat(KotlinOperators.unary("-", "byte")).hasValue("int");
    assertThat(KotlinOperators.unary("+", "double")).hasValue("double");
    assertThat(KotlinOperators.unary("-", "char")).isEmpty();
    assertThat(KotlinOperators.unary("!", "boolean")).hasValue("boolean");
    assertThat(KotlinOperators.unary("!", "int")).isEmpty();
    assertThat(KotlinOperators.unary("inv", "long")).hasValue("long");
    assertThat(KotlinOperators.unary("inv", "byte")).isEmpty();
    assertThat(KotlinOperators.isWhole("int")).isTrue();
    assertThat(KotlinOperators.isWhole("long")).isTrue();
    assertThat(KotlinOperators.isWhole("short")).isFalse();
  }
}
