package io.mutastic.engine;

import io.mutastic.engine.KotlinTokens.Kind;
import io.mutastic.engine.KotlinTokens.Text;
import io.mutastic.engine.KotlinTokens.Token;
import io.mutastic.engine.KotlinValue.Constant;
import java.util.ArrayList;
import java.util.Optional;
import java.util.Set;

/// Kotlin code read for the constant expressions kotlinc works out in it: statements, and in them
/// expressions by Kotlin's precedence, the largest constant one with an operator each. Code it
/// doesn't follow is read as something that isn't a constant, so a misreading can lose one, but
/// can't join two values kotlinc doesn't.
final class KotlinCode {
  /// Where code is.
  ///
  /// @param file the file, which keeps what's found and reads the classes declared in code
  /// @param scope what a name means in it
  /// @param item what it's counted in, `TimeoutsKt.week()`
  /// @param lambda whether it's in a lambda or a function with a receiver, whose members a name may
  ///   mean
  /// @param mutated whether mutastic mutates it: not a property's value, an `init` block or a
  ///   constructor, though a lambda in one is
  record Where(
      KotlinSources file, KotlinScope scope, String item, boolean lambda, boolean mutated) {
    Where inLambda() {
      return new Where(file, scope, item, true, true);
    }

    /// A function declared in code, a method of its own, so mutated.
    Where function(boolean extension) {
      return new Where(file, scope, item, lambda || extension, true);
    }
  }

  /// A binary operator.
  ///
  /// @param tokens how many tokens it takes: 2 for `!in` and `!is`
  private record Operator(String text, int precedence, int tokens) {}

  /// Words that start no expression and are no infix function's name.
  private static final Set<String> KEYWORDS =
      Set.of(
          "as",
          "break",
          "by",
          "catch",
          "class",
          "constructor",
          "continue",
          "do",
          "else",
          "finally",
          "for",
          "fun",
          "get",
          "import",
          "in",
          "init",
          "interface",
          "is",
          "object",
          "package",
          "set",
          "typealias",
          "val",
          "var",
          "where",
          "while");

  /// What a type's written with besides names: `Map<K, V>?`, `Box<*>`, `(@A Int) -> Unit`.
  private static final Set<String> IN_TYPES = Set.of(".", ",", "?", "*", "->", "@", ":");

  /// What can start an operand besides a word or a literal, as after an infix function's name.
  private static final Set<String> STARTS = Set.of("(", "-", "+", "!");

  /// What a line can start with and go on the line before.
  private static final Set<String> GOES_ON = Set.of("&&", "||", "?:");

  private static final int INFIX = 7;
  private static final int TYPED = 11;

  private final Text text;
  private final int end;
  private final boolean lines;
  private final Where where;
  private int at;

  private KotlinCode(Text text, int from, int to, boolean lines, Where where) {
    this.text = text;
    this.at = from;
    this.end = to;
    this.lines = lines;
    this.where = where;
  }

  /// Reads the statements from `from` to `to`, keeping what kotlinc works out in them. A line break
  /// ends a statement, as outside brackets.
  static void statements(Text text, int from, int to, Where where) {
    new KotlinCode(text, from, to, true, where).statements();
  }

  /// Reads the code inside brackets from `from` to `to`, where a line break ends nothing.
  static void bracketed(Text text, int from, int to, Where where) {
    new KotlinCode(text, from, to, false, where).statements();
  }

  /// The type of the constant expression from `from` to `to`, if it's one kotlinc works out.
  static Optional<String> type(Text text, int from, int to, Where where) {
    var value = new KotlinCode(text, from, to, true, where).expression(0);
    return value instanceof Constant constant ? Optional.of(constant.type()) : Optional.empty();
  }

  /// The token at `index`, or none past the code's end.
  private Token token(int index) {
    return index < end ? text.at(index) : KotlinTokens.END;
  }

  private void statements() {
    while (token(at).kind() != Kind.END) {
      int start = at;
      statement();
      if (at == start) {
        at++;
      }
    }
  }

  /// A statement: a block after a `when` branch's `->`, or a lambda, or an expression.
  private void statement() {
    if (token(at).is("{")) {
      block(token(at - 1).is("->") ? where : where.inLambda());
    } else {
      keep(expression(0));
    }
  }

  /// A branch of `if`, `else`, a loop, `try` or `catch`: a block, or one expression.
  private void branch() {
    if (token(at).is("{")) {
      block(where);
    } else {
      keep(expression(0));
    }
  }

  /// The block at `{`, read in `inner`.
  private void block(Where inner) {
    int close = text.close(at);
    statements(text, at + 1, close, inner);
    at = close + 1;
  }

  /// The brackets at `(` or `[`, if there are, read as statements.
  private void parenthesized() {
    if (token(at).is("(") || token(at).is("[")) {
      int close = text.close(at);
      bracketed(text, at + 1, close, where);
      at = close + 1;
    }
  }

  private void keep(KotlinValue value) {
    if (where.mutated()) {
      value.folded().forEach(constant -> where.file().found(where, constant));
    }
  }

  private KotlinValue expression(int least) {
    var left = prefix();
    while (true) {
      var operator = operator(least);
      if (operator.isEmpty()) {
        return left;
      }
      at += operator.get().tokens();
      left = combined(operator.get().text(), left, expression(operator.get().precedence() + 1));
    }
  }

  private static KotlinValue combined(String kotlin, KotlinValue left, KotlinValue right) {
    if (left instanceof Constant constant
        && right instanceof Constant other
        && KotlinOperators.folds(kotlin)) {
      var type = KotlinOperators.type(kotlin, constant.type(), other.type());
      if (type.isPresent()) {
        return constant.with(kotlin, other, type.get());
      }
    }
    return KotlinValue.other(left, right);
  }

  /// The binary operator at `at` that binds at least as tightly as `least`, if there's one. A line
  /// break before it ends the expression, unless it's one a line may start with.
  private Optional<Operator> operator(int least) {
    var token = token(at);
    var operator = token.kind() == Kind.WORD ? word(token) : symbol(token);
    boolean broken = lines && token.lineBefore() && !GOES_ON.contains(token.text());
    return operator.filter(found -> !broken && found.precedence() >= least);
  }

  private Optional<Operator> symbol(Token token) {
    int precedence =
        switch (token.text()) {
          case "||" -> 1;
          case "&&" -> 2;
          case "==", "!=", "===", "!==" -> 3;
          case "<", ">", "<=", ">=" -> 4;
          case "?:" -> 6;
          case "..", "..<" -> 8;
          case "+", "-" -> 9;
          case "*", "/", "%" -> 10;
          default -> 0;
        };
    if (precedence > 0) {
      return Optional.of(new Operator(token.text(), precedence, 1));
    }
    var next = token(at + 1);
    boolean negated = token.is("!") && (next.isWord("in") || next.isWord("is"));
    return negated ? Optional.of(new Operator("!" + next.text(), 5, 2)) : Optional.empty();
  }

  private Optional<Operator> word(Token token) {
    return switch (token.text()) {
      case "in", "is" -> Optional.of(new Operator(token.text(), 5, 1));
      case "as" -> Optional.of(new Operator("as", TYPED, 1));
      default ->
          !KEYWORDS.contains(token.text()) && starts(token(at + 1))
              ? Optional.of(new Operator(token.text(), INFIX, 1))
              : Optional.empty();
    };
  }

  /// Whether `token` can start an operand, as after an infix function's name.
  private static boolean starts(Token token) {
    return switch (token.kind()) {
      case WORD -> !KEYWORDS.contains(token.text());
      case OPERATOR -> STARTS.contains(token.text());
      case END -> false;
      default -> true;
    };
  }

  private KotlinValue prefix() {
    var token = token(at);
    return switch (token.kind()) {
      case NUMBER -> {
        at++;
        yield postfix(number(token.text()));
      }
      case CHARACTER -> {
        at++;
        yield postfix(Constant.leaf("char", false));
      }
      case STRING -> {
        at++;
        yield postfix(string(token));
      }
      case WORD -> word();
      case OPERATOR -> unary(token);
      case END -> KotlinValue.NONE;
    };
  }

  private static KotlinValue number(String written) {
    return KotlinNumbers.type(written)
        .<KotlinValue>map(type -> Constant.leaf(type, KotlinNumbers.isWholeNonZero(written)))
        .orElse(KotlinValue.NONE);
  }

  /// A string: a constant if it has no templates; each template's code is read on its own.
  private KotlinValue string(Token token) {
    for (var template : token.templates()) {
      var tokens = Text.of(template);
      bracketed(tokens, 0, tokens.size(), where);
    }
    return token.templates().isEmpty() ? Constant.leaf("String", false) : KotlinValue.NONE;
  }

  private KotlinValue unary(Token token) {
    return switch (token.text()) {
      case "-", "+", "!" -> negated(token);
      case "++", "--" -> {
        at++;
        yield KotlinValue.other(prefix());
      }
      case "(" -> postfix(parenthesis());
      case "{" -> {
        block(where.inLambda());
        yield postfix(KotlinValue.NONE);
      }
      default -> marked(token);
    };
  }

  /// A collection literal `[…]`, an annotated expression `@A x`, or a reference `::f`.
  private KotlinValue marked(Token token) {
    return switch (token.text()) {
      case "[" -> {
        parenthesized();
        yield KotlinValue.NONE;
      }
      case "@" -> {
        skipAnnotation();
        yield prefix();
      }
      case "::" -> {
        at += 2;
        yield postfix(KotlinValue.NONE);
      }
      default -> KotlinValue.NONE;
    };
  }

  /// `-x`, `+x` or `!x`; `-1` is a literal, as javac reads one.
  private KotlinValue negated(Token token) {
    var next = token(at + 1);
    if (token.is("-") && next.kind() == Kind.NUMBER && next.joined()) {
      at += 2;
      return postfix(number(next.text()));
    }
    at++;
    return unaryOf(token.text(), prefix());
  }

  private static KotlinValue unaryOf(String kotlin, KotlinValue operand) {
    if (operand instanceof Constant constant) {
      var type = KotlinOperators.unary(kotlin, constant.type());
      if (type.isPresent()) {
        return constant.unary(kotlin, type.get());
      }
    }
    return KotlinValue.other(operand);
  }

  /// `(…)`: the expression in it, or if it isn't one, nothing, with what's in it kept.
  private KotlinValue parenthesis() {
    int close = text.close(at);
    var inner = new KotlinCode(text, at + 1, close, false, where);
    var value = inner.expression(0);
    at = close + 1;
    if (inner.at == inner.end) {
      return value;
    }
    inner.keep(value);
    inner.statements();
    return KotlinValue.NONE;
  }

  private KotlinValue word() {
    var token = token(at);
    return switch (token.text()) {
      case "true", "false" -> {
        at++;
        yield postfix(Constant.leaf("boolean", false));
      }
      case "null", "this", "super" -> {
        labelled();
        yield postfix(KotlinValue.NONE);
      }
      case "if", "when", "for", "while", "catch" -> {
        at++;
        parenthesized();
        branch();
        yield KotlinValue.NONE;
      }
      case "do", "try", "finally", "else" -> {
        at++;
        branch();
        yield KotlinValue.NONE;
      }
      default -> jump(token);
    };
  }

  /// Past a keyword and the `@label` after it, if it has one.
  private void labelled() {
    at++;
    if (token(at).is("@") && token(at).joined()) {
      at += 2;
    }
  }

  /// `return`, `throw`, `break` and `continue`, which leave no constant, and what's returned.
  private KotlinValue jump(Token token) {
    return switch (token.text()) {
      case "return", "throw", "break", "continue" -> {
        labelled();
        yield starts(token(at)) ? KotlinValue.other(expression(0)) : KotlinValue.NONE;
      }
      case "class", "interface", "object" -> {
        at = where.file().local(text, at, where);
        yield postfix(KotlinValue.NONE);
      }
      case "fun" -> {
        function();
        yield KotlinValue.NONE;
      }
      default -> named(token);
    };
  }

  /// A name, a label, or a keyword that starts nothing.
  private KotlinValue named(Token token) {
    if (KEYWORDS.contains(token.text())) {
      return KotlinValue.NONE;
    }
    if (token(at + 1).is("@") && token(at + 1).joined()) {
      at += 2;
      return prefix();
    }
    return postfix(constant());
  }

  /// A constant this file declares, `LIMIT` or `Holder.LIMIT`, or nothing.
  private KotlinValue constant() {
    var path = new ArrayList<String>();
    path.add(token(at).text());
    while (token(at + path.size() * 2 - 1).is(".")) {
      path.add(token(at + path.size() * 2).text());
    }
    var constants = where.file().constants();
    for (int size = path.size(); size >= 2; size--) {
      var type = constants.qualified(path.subList(0, size));
      if (type.isPresent()) {
        at += size * 2 - 1;
        return Constant.leaf(type.get(), false);
      }
    }
    at++;
    return where.lambda()
        ? KotlinValue.NONE
        : constants
            .unqualified(path.getFirst(), where.scope())
            .<KotlinValue>map(type -> Constant.leaf(type, false))
            .orElse(KotlinValue.NONE);
  }

  /// What follows a value: a call, a member, an index or a lambda make it something else, though
  /// `x.inv()` of a constant is `~x`.
  private KotlinValue postfix(KotlinValue value) {
    var current = value;
    while (true) {
      var token = token(at);
      if (token.is(".") || token.is("?.")) {
        current = member(current, token);
      } else if (token.lineBefore() || !suffix(token)) {
        return current;
      } else {
        current = KotlinValue.other(current);
      }
    }
  }

  private KotlinValue member(KotlinValue value, Token dot) {
    boolean inverted =
        dot.is(".")
            && token(at + 1).isWord("inv")
            && token(at + 2).is("(")
            && token(at + 3).is(")");
    if (inverted && value instanceof Constant constant) {
      at += 4;
      return unaryOf("inv", constant);
    }
    at += 2;
    return KotlinValue.other(value);
  }

  /// Reads what follows a value on its line, `(…)`, `[…]`, `{…}`, `<…>`, `!!`, `++` or `::x`:
  /// whether there was something.
  private boolean suffix(Token token) {
    switch (token.text()) {
      case "(", "[" -> parenthesized();
      case "{" -> block(where.inLambda());
      case "!!", "++", "--" -> at++;
      case "::" -> at += 2;
      case "<" -> {
        return typeArguments();
      }
      default -> {
        return false;
      }
    }
    return true;
  }

  /// `<Int>` in `listOf<Int>(…)`, taken for type arguments when all it holds could be a type's.
  private boolean typeArguments() {
    int depth = 0;
    for (int scan = at; ; scan++) {
      var token = token(scan);
      if (token.is("(")) {
        scan = text.close(scan);
      } else if (token.is("<") || token.is(">")) {
        depth += token.is("<") ? 1 : -1;
        if (depth == 0) {
          at = scan + 1;
          return true;
        }
      } else if (!typePart(token)) {
        return false;
      }
    }
  }

  private static boolean typePart(Token token) {
    return (token.kind() == Kind.WORD && (!KEYWORDS.contains(token.text()) || token.isWord("in")))
        || (token.kind() == Kind.OPERATOR && IN_TYPES.contains(token.text()));
  }

  /// A function's return type, after `:`: `Map<String, Int>?`, or `suspend (Int) -> Unit`.
  private void skipType() {
    while (token(at).is("@") || token(at).isWord("suspend")) {
      if (token(at).is("@")) {
        skipAnnotation();
      } else {
        at++;
      }
    }
    skipName();
    boolean function = token(at).is("(");
    if (function) {
      at = text.close(at) + 1;
    }
    while (token(at).is("?")) {
      at++;
    }
    if (function && token(at).is("->")) {
      at++;
      skipType();
    }
  }

  /// A type's name, `a.B<C>.D`, or a function type's receiver, `Int.`.
  private void skipName() {
    while (token(at).kind() == Kind.WORD) {
      at++;
      if (token(at).is("<")) {
        at = KotlinTokens.angles(text.tokens(), at);
      }
      if (!token(at).is(".")) {
        return;
      }
      at++;
    }
  }

  /// `@Name`, `@a.Name(…)`, `@get:Name` or `@[A B]`.
  private void skipAnnotation() {
    at++;
    if (token(at).is("[")) {
      at = text.close(at) + 1;
      return;
    }
    while (token(at + 1).is(".") || token(at + 1).is(":")) {
      at += 2;
    }
    at++;
    if (token(at).is("(")) {
      at = text.close(at) + 1;
    }
  }

  /// A function declared in code, or one with no name: its default values aren't mutated, so only
  /// its body is read, a function with a receiver's as a lambda is.
  private void function() {
    at++;
    boolean extension = false;
    while (!token(at).is("(") && token(at).kind() != Kind.END) {
      extension |= token(at).is(".");
      at = token(at).is("<") ? KotlinTokens.angles(text.tokens(), at) : at + 1;
    }
    if (token(at).kind() == Kind.END) {
      return;
    }
    at = text.close(at) + 1;
    if (token(at).is(":")) {
      at++;
      skipType();
    }
    functionBody(where.function(extension));
  }

  /// A function's body, a block or `= expression`, at `at`.
  private void functionBody(Where inner) {
    if (token(at).is("{")) {
      block(inner);
    } else if (token(at).is("=")) {
      var body = new KotlinCode(text, at + 1, end, lines, inner);
      body.keep(body.expression(0));
      at = body.at;
    }
  }
}
