package io.mutastic.engine;

import java.util.Map;
import java.util.Optional;

/// The operators kotlinc works out over constants, the type each gives and how Java writes it, so
/// the same operation can be written again over values javac can't work out. A comparison or an
/// equality of strings, `===` and `?:` aren't among them: kotlinc calls a method for a string's,
/// and leaves the others.
final class KotlinOperators {
  /// Kotlin's infix functions on whole numbers and booleans, as Java writes them.
  private static final Map<String, String> INFIX =
      Map.of("shl", "<<", "shr", ">>", "ushr", ">>>", "and", "&", "or", "|", "xor", "^");

  private KotlinOperators() {}

  /// How Java writes the operator `kotlin`.
  static String java(String kotlin) {
    return INFIX.getOrDefault(kotlin, kotlin);
  }

  /// Whether kotlinc works out `kotlin` over constants.
  static boolean folds(String kotlin) {
    return INFIX.containsKey(kotlin)
        || switch (kotlin) {
          case "+", "-", "*", "/", "%", "<", ">", "<=", ">=", "==", "!=", "&&", "||" -> true;
          default -> false;
        };
  }

  /// The type of `left kotlin right`, if kotlinc works it out.
  static Optional<String> type(String kotlin, String left, String right) {
    return switch (kotlin) {
      case "+" -> plus(left, right);
      case "-" -> minus(left, right);
      case "*", "/", "%" -> numeric(left, right);
      case "<", ">", "<=", ">=" -> compared(left, right);
      case "==", "!=" -> equal(left, right);
      case "&&", "||" -> both(left, right, "boolean");
      case "shl", "shr", "ushr" -> shifted(left, right);
      default -> bitwise(left, right);
    };
  }

  /// The type of `-x`, `+x` or `!x`, or of `x.inv()` as `~`.
  static Optional<String> unary(String kotlin, String operand) {
    return switch (kotlin) {
      case "-", "+" -> isNumber(operand) ? Optional.of(promoted(operand)) : Optional.empty();
      case "!" -> both(operand, operand, "boolean");
      default -> isWhole(operand) ? Optional.of(operand) : Optional.empty();
    };
  }

  /// `String + anything` is a string; `Char + Int` a character.
  private static Optional<String> plus(String left, String right) {
    if (left.equals("String")) {
      return Optional.of("String");
    }
    if (left.equals("char")) {
      return right.equals("int") ? Optional.of("char") : Optional.empty();
    }
    return numeric(left, right);
  }

  /// `Char - Char` is an `Int`; `Char - Int` a character.
  private static Optional<String> minus(String left, String right) {
    if (left.equals("char")) {
      return switch (right) {
        case "char" -> Optional.of("int");
        case "int" -> Optional.of("char");
        default -> Optional.empty();
      };
    }
    return numeric(left, right);
  }

  private static Optional<String> numeric(String left, String right) {
    return isNumber(left) && isNumber(right)
        ? Optional.of(BinaryTypes.promoted(promoted(left), promoted(right)))
        : Optional.empty();
  }

  private static Optional<String> compared(String left, String right) {
    boolean characters = left.equals("char") && right.equals("char");
    return characters || (isNumber(left) && isNumber(right))
        ? Optional.of("boolean")
        : Optional.empty();
  }

  private static Optional<String> equal(String left, String right) {
    boolean same = left.equals(right) && !left.equals("String");
    return same || (isNumber(left) && isNumber(right)) ? Optional.of("boolean") : Optional.empty();
  }

  private static Optional<String> shifted(String left, String right) {
    return isWhole(left) && right.equals("int") ? Optional.of(left) : Optional.empty();
  }

  /// `and`, `or` and `xor`, on two `Int`s, two `Long`s or two booleans.
  private static Optional<String> bitwise(String left, String right) {
    return left.equals(right) && (isWhole(left) || left.equals("boolean"))
        ? Optional.of(left)
        : Optional.empty();
  }

  private static Optional<String> both(String left, String right, String type) {
    return left.equals(type) && right.equals(type) ? Optional.of(type) : Optional.empty();
  }

  /// `byte`, `short`, `int`, `long`, `float` or `double`: not a character, as Kotlin's isn't one.
  private static boolean isNumber(String type) {
    return switch (type) {
      case "byte", "short", "int", "long", "float", "double" -> true;
      default -> false;
    };
  }

  /// `int` or `long`, the types Kotlin's bitwise functions are on.
  static boolean isWhole(String type) {
    return type.equals("int") || type.equals("long");
  }

  private static String promoted(String type) {
    return type.equals("byte") || type.equals("short") ? "int" : type;
  }
}
