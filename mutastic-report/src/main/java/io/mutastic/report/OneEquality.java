package io.mutastic.report;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/// The one test an `IFEQ` or `IFNE` with no operands can be, read from its statement: `++seen %
/// 10`, `!=` and `0` in `if (++seen % 10 != 0 || kept >= 3) {`.
///
/// Such a jump tests a value against zero, as javac compiles `x != 0` (or `a != b` on longs or
/// doubles): an `==` or `!=` with no `null` on a side. The jump is that one only when the statement
/// has just one, and each of its other tests compares, so that none is a `boolean` tested on its
/// own, which compiles to the same jumps. Otherwise nothing: which test the jump is can't be told.
///
/// @param sides the two sides, as written
/// @param token `==` or `!=`
record OneEquality(List<String> sides, String token) {
  /// Whether a jump of this opcode goes when this test holds: `IFNE` for `!=`, `IFEQ` for `==`.
  boolean heldBy(String opcode) {
    return token.equals(opcode.equals("IFNE") ? "!=" : "==");
  }

  /// An `==` or `!=` between two values, spaced as the source is formatted.
  private static final Pattern EQUALITY =
      Pattern.compile("(?<!\\bnull) (?<token>[!=]=) (?!null\\b)");

  /// An `==` or `!=` with `null` on a side: a jump of its own, `IFNULL` or `IFNONNULL`.
  private static final Pattern WITH_NULL = Pattern.compile("\\bnull [!=]= | [!=]= null\\b");

  /// What a test that isn't a `boolean` on its own has: a comparison.
  private static final Pattern COMPARES = Pattern.compile(" (?:[<>]=?|[!=]=|instanceof) ");

  /// What separates a statement's tests: a connector, or a `?` or `:` of a conditional.
  private static final Pattern BETWEEN_TESTS = Pattern.compile("\\|\\||&&|\\?|:");

  /// What stops a side: a bitwise operator binds less tightly than `==`, so with one there the side
  /// can't be read off.
  private static final Pattern LOOSER = Pattern.compile("(?<![&|])[&|^](?![&|=])");

  /// The statement's one `==` or `!=`, if it has one and its other tests compare.
  static Optional<OneEquality> in(String statement) {
    var code = Code.masked(statement);
    var found = EQUALITY.matcher(code);
    if (!found.find()) {
      return Optional.empty();
    }
    var token = found.group("token");
    int start = found.start("token");
    int end = found.end("token");
    if (found.find() || !everyTestCompares(code)) {
      return Optional.empty();
    }
    var left = statement.substring(leftEnd(code, start), start).strip();
    var right = statement.substring(end, rightEnd(code, end)).strip();
    left = left.replaceFirst("^return\\s+", "");
    if (left.isEmpty() || right.isEmpty() || LOOSER.matcher(left + " " + right).find()) {
      return Optional.empty();
    }
    return Optional.of(new OneEquality(List.of(left, right), token));
  }

  private static boolean everyTestCompares(String code) {
    return BETWEEN_TESTS
        .splitAsStream(WITH_NULL.matcher(code).replaceAll(" == "))
        .allMatch(test -> COMPARES.matcher(test).find());
  }

  /// Where the side before `at` starts: after the bracket, connector or other mark that ends it.
  private static int leftEnd(String code, int at) {
    int depth = 0;
    int index = at - 1;
    for (; index >= 0; index--) {
      char character = code.charAt(index);
      if (character == ')') {
        depth++;
      } else if (character == '(') {
        if (depth-- == 0) {
          break;
        }
      } else if (depth == 0 && ends(code, index)) {
        break;
      }
    }
    return index + 1;
  }

  /// Where the side after `from` ends: at the bracket, connector or other mark that ends it.
  private static int rightEnd(String code, int from) {
    int depth = 0;
    int index = from;
    for (; index < code.length(); index++) {
      char character = code.charAt(index);
      if (character == '(') {
        depth++;
      } else if (character == ')') {
        if (depth-- == 0) {
          break;
        }
      } else if (depth == 0 && ends(code, index)) {
        break;
      }
    }
    return index;
  }

  /// A character that ends a side: a connector's, `?`, `:`, `,`, `;`, `{`, a lambda's `->`, or an
  /// `=` that assigns.
  private static boolean ends(String code, int index) {
    char character = code.charAt(index);
    char before = at(code, index - 1);
    char after = at(code, index + 1);
    return switch (character) {
      case '>' -> before == '-';
      case '&', '|' -> before == character || after == character;
      case '=' -> "=!<>".indexOf(before) < 0 && after != '=';
      default -> "?:,;{".indexOf(character) >= 0;
    };
  }

  /// The character at `index`, or a space past either end.
  private static char at(String code, int index) {
    return index >= 0 && index < code.length() ? code.charAt(index) : ' ';
  }
}
