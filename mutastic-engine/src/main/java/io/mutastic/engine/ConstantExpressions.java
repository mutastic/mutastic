package io.mutastic.engine;

import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.ConditionalExpressionTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.PrimitiveTypeTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TypeCastTree;
import com.sun.source.tree.UnaryTree;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/// Which expressions of one source file javac works out as it compiles, as the language's constant
/// expressions are (JLS 15.29), read from the file's trees alone, never compiled: literals, the
/// constant variables the file itself declares, and the operators, casts and conditionals over
/// them. A name declared in another file isn't known, so its expression isn't taken for a constant:
/// what this finds can be too little, never too much. Each is given its type, as javac would, so
/// the same operators can be written down again over values javac can't work out.
final class ConstantExpressions {
  /// The types a constant can have: the primitive types and `String`.
  private static final Set<String> TYPES =
      Set.of("boolean", "byte", "short", "char", "int", "long", "float", "double", "String");

  /// The file's constant variables by name, each with its type, and the classes it declares: a
  /// `Shipping.FREE` names one only when `Shipping` is one of them.
  private final Map<String, String> constants;

  private final Set<String> classes;

  ConstantExpressions(Map<String, String> constants, Set<String> classes) {
    this.constants = Map.copyOf(constants);
    this.classes = Set.copyOf(classes);
  }

  /// `int` for `int`, `String` for `String` or `java.lang.String`: a type a constant can have.
  static Optional<String> constantType(Tree type) {
    var written =
        type instanceof PrimitiveTypeTree primitive
            ? primitive.getPrimitiveTypeKind().name().toLowerCase(java.util.Locale.ROOT)
            : type.toString();
    var simple = written.equals("java.lang.String") ? "String" : written;
    return TYPES.contains(simple) ? Optional.of(simple) : Optional.empty();
  }

  /// The type javac gives `expression`, if it's a constant expression: none when it isn't.
  Optional<String> typeOf(ExpressionTree expression) {
    return switch (expression) {
      case LiteralTree literal -> literalType(literal);
      case ParenthesizedTree parenthesized -> typeOf(parenthesized.getExpression());
      case TypeCastTree cast ->
          typeOf(cast.getExpression()).flatMap(inner -> constantType(cast.getType()));
      case UnaryTree unary ->
          typeOf(unary.getExpression()).flatMap(inner -> unaryType(unary, inner));
      case BinaryTree binary -> binaryType(binary);
      case ConditionalExpressionTree conditional -> conditionalType(conditional);
      case IdentifierTree name -> Optional.ofNullable(constants.get(name.getName().toString()));
      case MemberSelectTree member -> memberType(member);
      default -> Optional.empty();
    };
  }

  /// Whether `expression` is a constant expression with at least one operator in it, which javac
  /// works out to a value, so the class file has no instruction for the operator to change.
  boolean folds(ExpressionTree expression) {
    return typeOf(expression).isPresent() && hasOperator(expression);
  }

  /// The literals and constant variables `expression` is made of, in the order they're written.
  List<ExpressionTree> leaves(ExpressionTree expression) {
    var found = new ArrayList<ExpressionTree>();
    addLeaves(expression, found);
    return found;
  }

  private void addLeaves(ExpressionTree expression, List<ExpressionTree> found) {
    switch (expression) {
      case ParenthesizedTree parenthesized -> addLeaves(parenthesized.getExpression(), found);
      case TypeCastTree cast -> addLeaves(cast.getExpression(), found);
      case UnaryTree unary -> addLeaves(unary.getExpression(), found);
      case BinaryTree binary -> {
        addLeaves(binary.getLeftOperand(), found);
        addLeaves(binary.getRightOperand(), found);
      }
      case ConditionalExpressionTree conditional -> {
        addLeaves(conditional.getCondition(), found);
        addLeaves(conditional.getTrueExpression(), found);
        addLeaves(conditional.getFalseExpression(), found);
      }
      default -> found.add(expression);
    }
  }

  private static boolean hasOperator(ExpressionTree expression) {
    return switch (expression) {
      case ParenthesizedTree parenthesized -> hasOperator(parenthesized.getExpression());
      case TypeCastTree cast -> hasOperator(cast.getExpression());
      case UnaryTree unary -> true;
      case BinaryTree binary -> true;
      case ConditionalExpressionTree conditional -> true;
      default -> false;
    };
  }

  /// A literal's type; `null` isn't a constant.
  private static Optional<String> literalType(LiteralTree literal) {
    return switch (literal.getKind()) {
      case INT_LITERAL -> Optional.of("int");
      case LONG_LITERAL -> Optional.of("long");
      case FLOAT_LITERAL -> Optional.of("float");
      case DOUBLE_LITERAL -> Optional.of("double");
      case BOOLEAN_LITERAL -> Optional.of("boolean");
      case CHAR_LITERAL -> Optional.of("char");
      case STRING_LITERAL -> Optional.of("String");
      default -> Optional.empty();
    };
  }

  /// `-x`, `+x` and `~x` promote a smaller whole number to `int`; `!x` takes a `boolean`. `++` and
  /// `--` change a variable, and no constant is one.
  private static Optional<String> unaryType(UnaryTree unary, String operand) {
    return switch (unary.getKind()) {
      case UNARY_MINUS, UNARY_PLUS ->
          isNumeric(operand) ? Optional.of(promoted(operand)) : Optional.empty();
      case BITWISE_COMPLEMENT ->
          isWhole(operand) ? Optional.of(promoted(operand)) : Optional.empty();
      case LOGICAL_COMPLEMENT ->
          operand.equals("boolean") ? Optional.of("boolean") : Optional.empty();
      default -> Optional.empty();
    };
  }

  private Optional<String> binaryType(BinaryTree binary) {
    var left = typeOf(binary.getLeftOperand());
    var right = typeOf(binary.getRightOperand());
    if (left.isEmpty() || right.isEmpty()) {
      return Optional.empty();
    }
    return BinaryTypes.of(binary.getKind(), left.get(), right.get());
  }

  /// `c ? a : b` with both sides of one type, or two numbers, promoted: the cases javac's rules
  /// agree on without the finer ones for `byte`, `short` and `char` constants that fit.
  private Optional<String> conditionalType(ConditionalExpressionTree conditional) {
    var condition = typeOf(conditional.getCondition());
    var whenTrue = typeOf(conditional.getTrueExpression());
    var whenFalse = typeOf(conditional.getFalseExpression());
    if (!condition.equals(Optional.of("boolean")) || whenTrue.isEmpty() || whenFalse.isEmpty()) {
      return Optional.empty();
    }
    if (whenTrue.equals(whenFalse)) {
      return whenTrue;
    }
    return isNumeric(whenTrue.get()) && isNumeric(whenFalse.get())
        ? Optional.of(BinaryTypes.promoted(whenTrue.get(), whenFalse.get()))
        : Optional.empty();
  }

  /// `Shipping.FREE`, a constant of a class this file declares; `this.FREE` is no constant.
  private Optional<String> memberType(MemberSelectTree member) {
    return member.getExpression() instanceof IdentifierTree owner
            && classes.contains(owner.getName().toString())
        ? Optional.ofNullable(constants.get(member.getIdentifier().toString()))
        : Optional.empty();
  }

  static boolean isNumeric(String type) {
    return !type.equals("boolean") && !type.equals("String");
  }

  static boolean isWhole(String type) {
    return isNumeric(type) && !type.equals("float") && !type.equals("double");
  }

  /// `int` for a `byte`, `short` or `char`, which arithmetic widens: the type as it's worked on.
  static String promoted(String type) {
    return switch (type) {
      case "byte", "short", "char" -> "int";
      default -> type;
    };
  }
}
