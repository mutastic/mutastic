package io.mutastic.engine;

import static io.mutastic.engine.ConstantExpressions.isNumeric;
import static io.mutastic.engine.ConstantExpressions.isWhole;

import com.sun.source.tree.Tree;
import java.util.Optional;

/// The type of a binary operator's result over two constants, as javac gives it: none where the
/// operator doesn't apply to them, or where javac doesn't work it out (`==` between two strings).
final class BinaryTypes {
  private BinaryTypes() {}

  static Optional<String> of(Tree.Kind operator, String left, String right) {
    return switch (operator) {
      case PLUS -> plus(left, right);
      case MULTIPLY, DIVIDE, REMAINDER, MINUS -> numeric(left, right);
      case LEFT_SHIFT, RIGHT_SHIFT, UNSIGNED_RIGHT_SHIFT ->
          isWhole(left) && isWhole(right)
              ? Optional.of(ConstantExpressions.promoted(left))
              : Optional.empty();
      case LESS_THAN, GREATER_THAN, LESS_THAN_EQUAL, GREATER_THAN_EQUAL ->
          numeric(left, right).map(type -> "boolean");
      case EQUAL_TO, NOT_EQUAL_TO -> equality(left, right);
      case AND, XOR, OR -> bitwise(left, right);
      case CONDITIONAL_AND, CONDITIONAL_OR -> booleans(left, right);
      default -> Optional.empty();
    };
  }

  /// The wider of two numbers' types, a smaller whole number widened to `int`.
  static String promoted(String left, String right) {
    for (var wider : new String[] {"double", "float", "long"}) {
      if (left.equals(wider) || right.equals(wider)) {
        return wider;
      }
    }
    return "int";
  }

  private static Optional<String> plus(String left, String right) {
    return left.equals("String") || right.equals("String")
        ? Optional.of("String")
        : numeric(left, right);
  }

  private static Optional<String> numeric(String left, String right) {
    return isNumeric(left) && isNumeric(right)
        ? Optional.of(promoted(left, right))
        : Optional.empty();
  }

  private static Optional<String> equality(String left, String right) {
    return numeric(left, right).map(type -> "boolean").or(() -> booleans(left, right));
  }

  private static Optional<String> bitwise(String left, String right) {
    return isWhole(left) && isWhole(right)
        ? Optional.of(promoted(left, right))
        : booleans(left, right);
  }

  private static Optional<String> booleans(String left, String right) {
    return left.equals("boolean") && right.equals("boolean")
        ? Optional.of("boolean")
        : Optional.empty();
  }
}
