package io.mutastic.report;

import java.util.function.UnaryOperator;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/// What the bytecode calls a Kotlin line's code, as the line writes it: `iv.getIndex()` is
/// `iv.index`, `Debug.Companion.getVerbose()` is `Debug.verbose`, `Intrinsics.areEqual(a, b)` is `a
/// == b`, and `this.` is left out where the line leaves it out. Each is changed only in the code a
/// card quotes, between backticks, and only where the line has the source's form: a name the line
/// doesn't have stays the bytecode's, which is true, if less plain.
final class KotlinNames {
  private static final Pattern QUOTED = Pattern.compile("`(?<code>[^`]+)`");

  /// A companion's member, reached through the class: `Debug.Companion.getVerbose()`.
  private static final Pattern COMPANION = Pattern.compile("\\.Companion\\.");

  /// A getter with no arguments, `getIndex()` or `isEnum()`, that the line may read as a property.
  private static final Pattern GETTER =
      Pattern.compile("\\b(?<prefix>get|is)(?<rest>[A-Z]\\w*)\\(\\)");

  /// A call with no arguments that the line reads as a property, `l.size()` for `l.size`.
  private static final Pattern NO_ARGUMENTS = Pattern.compile("\\.(?<name>[a-z]\\w*)\\(\\)");

  /// A name with a `$` kotlinc gave it: a local function, `render$indent`; an `internal` one,
  /// `foundValue$klaxon`; a nested class, `Outer$Inner`.
  private static final Pattern DOLLAR = Pattern.compile("\\b(?<outer>\\w+)\\$(?<inner>\\w+)\\b");

  private static final Pattern ARE_EQUAL = Pattern.compile("Intrinsics\\.areEqual\\(");

  /// A boolean boxed for a comparison, `Boolean.valueOf(0)`, as the line writes it.
  private static final Pattern BOXED_BOOLEAN =
      Pattern.compile("Boolean\\.valueOf\\((?<bit>[01])\\)");

  private KotlinNames() {}

  /// The card's words with the code they quote as `line` writes it.
  static UnaryOperator<String> on(String line) {
    return words -> QUOTED.matcher(words).replaceAll(quoted -> quote(written(quoted, line)));
  }

  private static String quote(String code) {
    return Matcher.quoteReplacement("`" + code + "`");
  }

  private static String written(MatchResult quoted, String line) {
    var code = quoted.group("code");
    code = COMPANION.matcher(code).replaceAll(".");
    // A `$` in a string is the string's, a template's or a character's: not a name of kotlinc's.
    if (code.indexOf('"') < 0) {
      code =
          DOLLAR.matcher(code).replaceAll(name -> Matcher.quoteReplacement(undollared(name, line)));
    }
    code = areEqual(code, line);
    code =
        GETTER.matcher(code).replaceAll(getter -> Matcher.quoteReplacement(property(getter, line)));
    code =
        NO_ARGUMENTS
            .matcher(code)
            .replaceAll(call -> Matcher.quoteReplacement(asProperty(call, line)));
    if (line.contains(".javaClass")) {
      code = code.replace(".getClass()", ".javaClass");
    }
    if (line.contains("this.")) {
      return code;
    }
    code = code.startsWith("this.") ? code.substring("this.".length()) : code;
    return code.replace("(this.", "(").replace(" this.", " ");
  }

  /// `render$indent` as `indent`, `foundValue$klaxon` as `foundValue`, and `Outer$Inner` as
  /// `Outer.Inner`: whichever the line has.
  private static String undollared(MatchResult name, String line) {
    var outer = name.group("outer");
    var inner = name.group("inner");
    if (line.contains(outer + "." + inner)) {
      return outer + "." + inner;
    }
    if (Pattern.compile("\\b" + Pattern.quote(inner) + "\\b").matcher(line).find()) {
      return inner;
    }
    boolean outerOnly = Pattern.compile("\\b" + Pattern.quote(outer) + "\\b").matcher(line).find();
    return outerOnly ? outer : name.group();
  }

  /// `getIndex()` as `index`, and `isEnum()` as `isEnum`, when the line reads it so.
  private static String property(MatchResult getter, String line) {
    var rest = getter.group("rest");
    var property =
        getter.group("prefix").equals("is")
            ? "is" + rest
            : Character.toLowerCase(rest.charAt(0)) + rest.substring(1);
    boolean readAsProperty =
        Pattern.compile("\\b" + Pattern.quote(property) + "\\b(?!\\s*\\()").matcher(line).find();
    return readAsProperty && !line.contains(getter.group()) ? property : getter.group();
  }

  private static String asProperty(MatchResult call, String line) {
    var name = call.group("name");
    boolean readAsProperty =
        Pattern.compile("\\." + Pattern.quote(name) + "\\b(?!\\s*\\()").matcher(line).find();
    return readAsProperty && !line.contains("." + name + "(") ? "." + name : call.group();
  }

  /// `Intrinsics.areEqual(a, b)` as `a == b`: kotlinc's `==` on two objects, which is `equals` with
  /// `null` allowed on either side, the same thing the line says.
  private static String areEqual(String code, String line) {
    var at = ARE_EQUAL.matcher(code);
    boolean compares = line.contains("==") || line.contains("!=");
    if (!at.find() || !compares) {
      return code;
    }
    int open = at.end() - 1;
    int close = closing(code, open);
    if (close < 0) {
      return code;
    }
    int comma = topLevelComma(code, open + 1, close);
    if (comma < 0) {
      return code;
    }
    var left = boxed(code.substring(open + 1, comma).strip());
    var right = boxed(code.substring(comma + 1, close).strip());
    return code.substring(0, at.start()) + left + " == " + right + code.substring(close + 1);
  }

  private static String boxed(String operand) {
    var bit = BOXED_BOOLEAN.matcher(operand);
    return bit.matches() ? (bit.group("bit").equals("1") ? "true" : "false") : operand;
  }

  /// Where the bracket at `open` closes, or -1.
  private static int closing(String code, int open) {
    int depth = 0;
    for (int at = open; at < code.length(); at++) {
      char character = code.charAt(at);
      if (character == '(') {
        depth++;
      } else if (character == ')' && --depth == 0) {
        return at;
      }
    }
    return -1;
  }

  /// The comma between `from` and `to` that's in no bracket of its own, or -1.
  private static int topLevelComma(String code, int from, int to) {
    int depth = 0;
    for (int at = from; at < to; at++) {
      char character = code.charAt(at);
      if (character == '(') {
        depth++;
      } else if (character == ')') {
        depth--;
      } else if (character == ',' && depth == 0) {
        return at;
      }
    }
    return -1;
  }
}
