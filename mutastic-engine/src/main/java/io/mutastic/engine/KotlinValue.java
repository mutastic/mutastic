package io.mutastic.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/// What a Kotlin expression is, as far as kotlinc working it out: a constant, written again in Java
/// over its leaves, or something else, holding the largest constant expressions with an operator in
/// it.
sealed interface KotlinValue {
  /// Where a leaf goes in [Constant#java], before each is given its parameter's name.
  char LEAF = '\0';

  /// Nothing kotlinc works out.
  KotlinValue NONE = new Other(List.of());

  /// The constant expressions with an operator in `values`, the largest: what kotlinc works out.
  static KotlinValue other(KotlinValue... values) {
    return new Other(Stream.of(values).flatMap(value -> value.folded().stream()).toList());
  }

  /// The largest constant expressions in this with an operator, each one kotlinc works out.
  List<Constant> folded();

  /// A constant expression.
  ///
  /// @param type its Java type, `int` or `String`
  /// @param java how Java writes it, with [#LEAF] for each literal or constant
  /// @param leaves the type of each, in order
  /// @param operator whether it has an operator, so kotlinc works something out
  /// @param refused whether it divides a whole number by what may be zero, which kotlinc leaves,
  ///   and everything over it with it
  /// @param nonZero whether it's a whole number literal other than zero
  record Constant(
      String type,
      String java,
      List<String> leaves,
      boolean operator,
      boolean refused,
      boolean nonZero)
      implements KotlinValue {
    public Constant {
      leaves = List.copyOf(leaves);
    }

    /// A literal or a constant's name, of `type`.
    static Constant leaf(String type, boolean nonZero) {
      return new Constant(type, String.valueOf(LEAF), List.of(type), false, false, nonZero);
    }

    @Override
    public List<Constant> folded() {
      return operator && !refused ? List.of(this) : List.of();
    }

    /// `this kotlin right`, of `type`.
    Constant with(String kotlin, Constant right, String type) {
      var leaves = new ArrayList<>(this.leaves);
      leaves.addAll(right.leaves);
      boolean division = (kotlin.equals("/") || kotlin.equals("%")) && !right.nonZero;
      return new Constant(
          type,
          "(" + java + " " + KotlinOperators.java(kotlin) + " " + right.java + ")",
          leaves,
          true,
          refused || right.refused || (division && KotlinOperators.isWhole(type)),
          false);
    }

    /// `kotlin this`, `-x`, of `type`; `inv` is `~`.
    Constant unary(String kotlin, String type) {
      var java = kotlin.equals("inv") ? "~" : kotlin;
      return new Constant(type, "(" + java + this.java + ")", leaves, true, refused, false);
    }

    /// How Java writes it, each leaf a parameter: `p0 * p1`.
    String written() {
      var written = new StringBuilder();
      int leaf = 0;
      for (int at = 0; at < java.length(); at++) {
        if (java.charAt(at) == LEAF) {
          written.append('p').append(leaf++);
        } else {
          written.append(java.charAt(at));
        }
      }
      return written.toString();
    }
  }

  /// Anything else.
  ///
  /// @param folded the largest constant expressions with an operator in it
  record Other(List<Constant> folded) implements KotlinValue {
    public Other {
      folded = List.copyOf(folded);
    }
  }
}
