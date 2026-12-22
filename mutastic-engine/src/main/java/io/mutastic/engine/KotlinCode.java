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
  /// @param tokens how many tokens it takes: 2 for `!in` and `as?`
  /// @param typed whether a type follows it, as `is` and `as`
  private record Operator(String text, int precedence, int tokens, boolean typed) {}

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
          "get",
          "import",
          "in",
          "init",
          "interface",
          "is",
          "package",
          "set",
          "typealias",
          "val",
          "var",
          "where",
          "while");

  /// Words that can come before a declaration in code. What a type's written with besides names:
  /// `Map<K, V>?`, `Box<*>`, `(@A Int) -> Unit`.
  private static final Set<String> IN_TYPES = Set.of(".", ",", "?", "*", "->", "@", ":");

  private static final Set<String> MODIFIERS =
      Set.of(
          "const",
          "lateinit",
          "suspend",
          "inline",
          "tailrec",
          "operator",
          "infix",
          "data",
          "enum",
          "sealed",
          "abstract",
          "open",
          "inner",
          "value",
          "annotation",
          "private",
          "internal");

  /// The keywords a declaration in code has.
  private static final Set<String> DECLARING =
      Set.of("val", "var", "fun", "class", "interface", "object");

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
    this.end = Math.min(to, text.size());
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
    var code = new KotlinCode(text, from, to, true, where);
    var value = code.expression(0);
    return code.at == code.end && value instanceof Constant constant && !constant.refused()
        ? Optional.of(constant.type())
        : Optional.empty();
  }

  private void statements() {
    while (at < end) {
      int start = at;
      statement();
      if (at == start) {
        at++;
      }
    }
  }

  private void statement() {
    var token = text.at(at);
    if (token.kind() == Kind.WORD && heads(token.text())) {
      return;
    }
    if (token.is("{")) {
      block(!text.at(at - 1).is("->"));
    } else if (token.is("@")) {
      skipAnnotation();
    } else {
      keep(expression(0));
    }
  }

  /// A statement that starts with a keyword: whether `word` was one.
  private boolean heads(String word) {
    switch (word) {
      case "for", "while", "catch" -> {
        at++;
        parenthesized();
        body();
      }
      case "do", "try", "finally", "else" -> {
        at++;
        body();
      }
      case "val", "var" -> at++;
      case "fun" -> function(text.at(at + 1).is("("));
      case "class", "interface" -> at = where.file().local(text, at, end, where);
      case "object" -> {
        return !text.at(at + 1).is(":") && local();
      }
      default -> {
        return modified();
      }
    }
    return true;
  }

  /// Modifiers, `data` or `suspend`, before a declaration's keyword: whether there were. A word
  /// that could be one but comes before no declaration is a name.
  private boolean modified() {
    int keyword = at;
    while (keyword < end && MODIFIERS.contains(text.at(keyword).text())) {
      keyword++;
    }
    boolean declares = keyword > at && DECLARING.contains(text.at(keyword).text()) && keyword < end;
    if (declares) {
      at = keyword;
    }
    return declares;
  }

  private boolean local() {
    at = where.file().local(text, at, end, where);
    return true;
  }

  /// A block after `if (…)`, `else` or `try`, if there's one, else nothing: a statement follows.
  private void body() {
    if (at < end && text.at(at).is("{")) {
      block(false);
    }
  }

  /// The block or lambda at `{`.
  private void block(boolean lambda) {
    int close = text.close(at);
    statements(text, at + 1, close, lambda ? where.inLambda() : where);
    at = close + 1;
  }

  /// The brackets at `(` or `[`, if there are, read as statements.
  private void parenthesized() {
    if (at < end && (text.at(at).is("(") || text.at(at).is("["))) {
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
      left =
          operator.get().typed()
              ? typed(left)
              : combined(operator.get().text(), left, expression(operator.get().precedence() + 1));
    }
  }

  private KotlinValue typed(KotlinValue left) {
    skipType();
    return KotlinValue.other(left);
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
    if (at >= end) {
      return Optional.empty();
    }
    var token = text.at(at);
    var operator = token.kind() == Kind.WORD ? word(token) : symbol(token);
    boolean broken =
        lines
            && token.lineBefore()
            && !token.is("&&")
            && !token.is("||")
            && !token.is("?:")
            && !token.isWord("as");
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
      return Optional.of(new Operator(token.text(), precedence, 1, false));
    }
    var next = text.at(at + 1);
    boolean negated = token.is("!") && next.joined() && (next.isWord("in") || next.isWord("is"));
    return negated
        ? Optional.of(new Operator("!" + next.text(), 5, 2, next.isWord("is")))
        : Optional.empty();
  }

  private Optional<Operator> word(Token token) {
    return switch (token.text()) {
      case "in" -> Optional.of(new Operator("in", 5, 1, false));
      case "is" -> Optional.of(new Operator("is", 5, 1, true));
      case "as" -> Optional.of(new Operator("as", TYPED, text.at(at + 1).is("?") ? 2 : 1, true));
      default ->
          !KEYWORDS.contains(token.text()) && starts(text.at(at + 1))
              ? Optional.of(new Operator(token.text(), INFIX, 1, false))
              : Optional.empty();
    };
  }

  /// Whether `token` can start an operand, as after an infix function's name.
  private static boolean starts(Token token) {
    return switch (token.kind()) {
      case WORD -> !KEYWORDS.contains(token.text());
      case OPERATOR ->
          token.is("(") || token.is("-") || token.is("+") || token.is("!") || token.is("{");
      default -> true;
    };
  }

  private KotlinValue prefix() {
    if (at >= end) {
      return KotlinValue.NONE;
    }
    var token = text.at(at);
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
        block(true);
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
    var next = text.at(at + 1);
    if (token.is("-") && next.kind() == Kind.NUMBER && next.joined()) {
      at += 2;
      return postfix(number(next.text()));
    }
    at++;
    var operand = prefix();
    return unaryOf(token.text(), operand);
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
    var token = text.at(at);
    return switch (token.text()) {
      case "true", "false" -> {
        at++;
        yield postfix(Constant.leaf("boolean", false));
      }
      case "null", "this", "super" -> {
        at++;
        skipLabel();
        yield postfix(KotlinValue.NONE);
      }
      case "if" -> conditional();
      case "when" -> {
        at++;
        parenthesized();
        body();
        yield KotlinValue.NONE;
      }
      default -> jump(token);
    };
  }

  /// `return`, `throw`, `break` and `continue`, which leave no constant.
  private KotlinValue jump(Token token) {
    return switch (token.text()) {
      case "return", "throw" -> {
        at++;
        skipLabel();
        boolean follows = at < end && !text.at(at).lineBefore() && starts(text.at(at));
        yield follows ? KotlinValue.other(expression(0)) : KotlinValue.NONE;
      }
      case "break", "continue" -> {
        at++;
        skipLabel();
        yield KotlinValue.NONE;
      }
      default -> declared(token);
    };
  }

  /// `try`, and `object` and `fun` with no name, which leave no constant.
  private KotlinValue declared(Token token) {
    return switch (token.text()) {
      case "try" -> {
        at++;
        body();
        yield KotlinValue.NONE;
      }
      case "object" -> {
        at = where.file().local(text, at, end, where);
        yield postfix(KotlinValue.NONE);
      }
      case "fun" -> {
        function(true);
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
    var next = text.at(at + 1);
    if (next.is("@") && next.joined() && !text.at(at + 2).joined()) {
      at += 2;
      return prefix();
    }
    return postfix(constant());
  }

  /// A constant this file declares, `LIMIT` or `Holder.LIMIT`, or nothing.
  private KotlinValue constant() {
    var path = new ArrayList<String>();
    path.add(text.at(at).text());
    while (text.at(at + path.size() * 2 - 1).is(".")
        && text.at(at + path.size() * 2).kind() == Kind.WORD) {
      path.add(text.at(at + path.size() * 2).text());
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

  /// `if (…) a else b`: no constant, though its condition and branches may have some.
  private KotlinValue conditional() {
    at++;
    parenthesized();
    branch();
    int next = text.at(at).is(";") ? at + 1 : at;
    if (next < end && text.at(next).isWord("else")) {
      at = next + 1;
      branch();
    }
    return KotlinValue.NONE;
  }

  private void branch() {
    if (at < end && text.at(at).is("{")) {
      block(false);
    } else if (at < end) {
      keep(expression(0));
    }
  }

  /// What follows a value: a call, a member, an index or a lambda make it something else, though
  /// `x.inv()` of a constant is `~x`.
  private KotlinValue postfix(KotlinValue value) {
    var current = value;
    while (at < end) {
      var token = text.at(at);
      if ((token.is(".") || token.is("?.")) && text.at(at + 1).kind() == Kind.WORD) {
        current = member(current, token);
      } else if (token.lineBefore() || !suffix(token)) {
        return current;
      } else {
        current = KotlinValue.other(current);
      }
    }
    return current;
  }

  private KotlinValue member(KotlinValue value, Token dot) {
    boolean inverted =
        dot.is(".")
            && text.at(at + 1).isWord("inv")
            && text.at(at + 2).is("(")
            && text.at(at + 3).is(")");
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
      case "{" -> block(true);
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
    for (int scan = at; scan < end; scan++) {
      var token = text.at(scan);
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
    return false;
  }

  private static boolean typePart(Token token) {
    return (token.kind() == Kind.WORD && (!KEYWORDS.contains(token.text()) || token.isWord("in")))
        || (token.kind() == Kind.OPERATOR && IN_TYPES.contains(token.text()));
  }

  /// A type, after `as`, `is` or `:`: `Map<String, Int>?`, or `(Int) -> Unit`.
  private void skipType() {
    skipTypeModifiers();
    if (at < end && text.at(at).is("(")) {
      at = text.close(at) + 1;
    } else {
      skipName();
    }
    while (at < end && text.at(at).is("?")) {
      at++;
    }
    if (at < end && text.at(at).is("->")) {
      at++;
      skipType();
    }
  }

  /// A type's annotations and `suspend`.
  private void skipTypeModifiers() {
    while (at < end && (text.at(at).is("@") || text.at(at).isWord("suspend"))) {
      if (text.at(at).is("@")) {
        skipAnnotation();
      } else {
        at++;
      }
    }
  }

  private void skipName() {
    while (at < end && text.at(at).kind() == Kind.WORD) {
      at++;
      if (text.at(at).is("<")) {
        at = KotlinTokens.angles(text.tokens(), at);
      }
      if (!text.at(at).is(".")) {
        return;
      }
      at++;
    }
  }

  /// `@Name`, `@Name(…)`, `@file:Name` or `@[A B]`.
  private void skipAnnotation() {
    at++;
    if (text.at(at).is("[")) {
      at = text.close(at) + 1;
      return;
    }
    while (text.at(at).kind() == Kind.WORD
        && (text.at(at + 1).is(".") || text.at(at + 1).is(":"))) {
      at += 2;
    }
    at++;
    if (text.at(at).is("(") && text.at(at).joined()) {
      at = text.close(at) + 1;
    }
  }

  /// `@label` after `return`, `break`, `continue` or `this`.
  private void skipLabel() {
    if (text.at(at).is("@") && text.at(at).joined()) {
      at += 2;
    }
  }

  /// A function declared in code, or one with no name: its default values aren't mutated, so only
  /// its body is read, a function with a receiver as a lambda is.
  private void function(boolean anonymous) {
    at++;
    boolean extension = false;
    while (at < end && !text.at(at).is("(")) {
      extension |= text.at(at).is(".");
      at = text.at(at).is("<") ? KotlinTokens.angles(text.tokens(), at) : at + 1;
    }
    if (at >= end) {
      return;
    }
    at = text.close(at) + 1;
    if (text.at(at).is(":")) {
      at++;
      skipType();
    }
    functionBody(anonymous ? where.inLambda() : where.function(extension));
  }

  /// A function's body, a block or `= expression`, at `at`.
  private void functionBody(Where inner) {
    if (at < end && text.at(at).is("{")) {
      int close = text.close(at);
      statements(text, at + 1, close, inner);
      at = close + 1;
    } else if (at < end && text.at(at).is("=")) {
      var body = new KotlinCode(text, at + 1, end, lines, inner);
      body.keep(body.expression(0));
      at = body.at;
    }
  }
}
