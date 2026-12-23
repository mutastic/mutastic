package io.mutastic.engine;

import java.util.ArrayList;
import java.util.List;

/// A Kotlin source as its constant expressions are read: words, numbers, characters, strings and
/// operators, without comments. A string's templates, `${…}`, are tokens of their own, kept with
/// it, as they're code. Whether a line break comes before a token is kept, as Kotlin ends a
/// statement there.
final class KotlinTokens {
  enum Kind {
    WORD,
    NUMBER,
    CHARACTER,
    STRING,
    OPERATOR,
    /// What's read past either end: no token at all.
    END
  }

  /// One token.
  ///
  /// @param text a word without its backticks, a number or an operator as written; a character or a
  ///   string as written
  /// @param lineBefore whether a line break comes between it and the token before
  /// @param joined whether it follows the token before with nothing between: `loop@` is a label
  /// @param templates a string's `${…}` templates, each its tokens
  record Token(
      Kind kind, String text, boolean lineBefore, boolean joined, List<List<Token>> templates) {
    Token {
      templates = List.copyOf(templates);
    }

    boolean is(String operator) {
      return kind == Kind.OPERATOR && text.equals(operator);
    }

    boolean isWord(String word) {
      return kind == Kind.WORD && text.equals(word);
    }
  }

  /// What's read past the last token: no token at all.
  static final Token END = new Token(Kind.END, "", true, false, List.of());

  /// Tokens with where each bracket closes: for each `(`, `[` or `{`, the bracket that closes it,
  /// or the end when none does; and for each that closes, the one it closes.
  static final class Text {
    private final List<Token> tokens;
    private final int[] closes;
    private final int[] opens;

    private Text(List<Token> tokens, int[] closes, int[] opens) {
      this.tokens = tokens;
      this.closes = closes;
      this.opens = opens;
    }

    static Text of(List<Token> tokens) {
      var closes = new int[tokens.size()];
      var opens = new int[tokens.size()];
      var open = new java.util.ArrayDeque<Integer>();
      for (int at = 0; at < tokens.size(); at++) {
        var token = tokens.get(at);
        closes[at] = tokens.size();
        opens[at] = -1;
        if (token.is("(") || token.is("[") || token.is("{")) {
          open.push(at);
        } else if ((token.is(")") || token.is("]") || token.is("}")) && !open.isEmpty()) {
          opens[at] = open.pop();
          closes[opens[at]] = at;
        }
      }
      return new Text(List.copyOf(tokens), closes, opens);
    }

    List<Token> tokens() {
      return tokens;
    }

    Token at(int index) {
      return index >= 0 && index < tokens.size() ? tokens.get(index) : END;
    }

    int size() {
      return tokens.size();
    }

    /// The tokens before `end`, where they are: past them is the end.
    Text upTo(int end) {
      return new Text(tokens.subList(0, end), closes, opens);
    }

    /// Where the bracket at `open` closes.
    int close(int open) {
      return closes[open];
    }

    /// Where the bracket that `close` closes opens; -1 if it closes none.
    int open(int close) {
      return opens[close];
    }
  }

  /// Past the `>` that closes the `<` at `open`, as type parameters or arguments do; just past
  /// `open` when none does.
  static int angles(List<Token> tokens, int open) {
    int depth = 0;
    for (int at = open; at < tokens.size(); at++) {
      var token = tokens.get(at);
      if (token.is("<")) {
        depth++;
      } else if (token.is(">") && --depth == 0) {
        return at + 1;
      } else if (token.is("{") || token.is("=") || token.is(";")) {
        break;
      }
    }
    return open + 1;
  }

  /// The operators, the longest first, so `===` is read before `==`.
  private static final List<String> OPERATORS =
      List.of(
          "===", "!==", "..<", "?.", "?:", "::", "->", "==", "!=", "<=", ">=", "&&", "||", "++",
          "--", "+=", "-=", "*=", "/=", "%=", "..", "!!", "+", "-", "*", "/", "%", "<", ">", "=",
          "!", ".", ",", ";", ":", "?", "@", "(", ")", "[", "]", "{", "}", "&", "|", "#");

  private final String source;
  private final List<Token> tokens = new ArrayList<>();
  private int at;
  private boolean line;
  private boolean spaced = true;

  private KotlinTokens(String source, int at) {
    this.source = source;
    this.at = at;
  }

  /// `source`'s tokens, in order.
  static List<Token> of(CharSequence source) {
    var text = source.toString();
    int shebang = text.startsWith("#!") ? text.indexOf('\n') : 0;
    var lexer = new KotlinTokens(text, shebang < 0 ? text.length() : shebang);
    lexer.until(false);
    return List.copyOf(lexer.tokens);
  }

  /// Reads tokens to the end, or in a template to the `}` that closes it, past which it stops.
  private void until(boolean template) {
    int depth = 0;
    while (skipSpace()) {
      char next = source.charAt(at);
      if (template && next == '}' && depth == 0) {
        at++;
        return;
      }
      if (next == '{') {
        depth++;
      } else if (next == '}') {
        depth--;
      }
      token();
    }
  }

  /// Skips white space and comments, noting a line break: whether anything's left.
  private boolean skipSpace() {
    while (at < source.length()) {
      char next = source.charAt(at);
      if (next == '\n') {
        line = true;
      }
      if (Character.isWhitespace(next)) {
        at++;
        spaced = true;
      } else if (source.startsWith("//", at)) {
        int end = source.indexOf('\n', at);
        at = end == -1 ? source.length() : end;
      } else if (source.startsWith("/*", at)) {
        skipComment();
      } else {
        return true;
      }
    }
    return false;
  }

  /// A block comment, which in Kotlin may hold others.
  private void skipComment() {
    int depth = 0;
    do {
      if (source.startsWith("/*", at)) {
        depth++;
        at += 2;
      } else if (source.startsWith("*/", at)) {
        depth--;
        at += 2;
      } else {
        line |= source.charAt(at) == '\n';
        at++;
      }
    } while (depth > 0 && at < source.length());
    spaced = true;
  }

  private void token() {
    char next = source.charAt(at);
    if (next == '"') {
      string();
    } else if (next == '\'') {
      add(Kind.CHARACTER, quoted(at), List.of());
    } else if (startsNumber(next)) {
      add(Kind.NUMBER, source.substring(at, KotlinNumbers.end(source, at)), List.of());
    } else if (next == '`') {
      backticked();
    } else if (Character.isJavaIdentifierStart(next)) {
      add(Kind.WORD, source.substring(at, wordEnd()), List.of());
    } else {
      add(Kind.OPERATOR, operator(), List.of());
    }
  }

  private boolean startsNumber(char next) {
    return Character.isDigit(next)
        || (next == '.' && at + 1 < source.length() && Character.isDigit(source.charAt(at + 1)));
  }

  /// A name in backticks, its text without them, to its closing one or the end.
  private void backticked() {
    int end = source.indexOf('`', at + 1);
    int close = end == -1 ? source.length() : end;
    add(
        Kind.WORD,
        source.substring(at + 1, close),
        List.of(),
        Math.min(close + 1, source.length()) - at);
  }

  private int wordEnd() {
    int end = at;
    while (end < source.length() && Character.isJavaIdentifierPart(source.charAt(end))) {
      end++;
    }
    return end;
  }

  private String operator() {
    for (var operator : OPERATORS) {
      if (source.startsWith(operator, at)) {
        return operator;
      }
    }
    return String.valueOf(source.charAt(at));
  }

  /// A character literal, from its opening `'` to its closing one.
  private String quoted(int from) {
    int end = from + 1;
    while (end < source.length() && source.charAt(end) != '\'') {
      end += source.charAt(end) == '\\' ? 2 : 1;
    }
    return source.substring(from, Math.min(end + 1, source.length()));
  }

  /// A string, `"…"` or `"""…"""`, with its templates' tokens.
  private void string() {
    int from = at;
    boolean raw = source.startsWith("\"\"\"", at);
    at += raw ? 3 : 1;
    var templates = new ArrayList<List<Token>>();
    while (at < source.length() && !closes(raw)) {
      if (source.startsWith("${", at)) {
        templates.add(template());
      } else {
        at += !raw && source.charAt(at) == '\\' ? 2 : 1;
      }
    }
    int end = stringEnd(raw);
    at = from;
    add(Kind.STRING, source.substring(from, end), templates, end - from);
  }

  /// Past the closing quote, or a raw string's closing quotes and any more `"` it ends with.
  private int stringEnd(boolean raw) {
    if (!raw) {
      return Math.min(source.length(), at + 1);
    }
    int end = at;
    while (end < source.length() && source.charAt(end) == '"') {
      end++;
    }
    return end;
  }

  private boolean closes(boolean raw) {
    return raw ? source.startsWith("\"\"\"", at) : source.charAt(at) == '"';
  }

  /// The tokens of the template at `${`, read to its `}`.
  private List<Token> template() {
    var inner = new KotlinTokens(source, at + 2);
    inner.until(true);
    at = inner.at;
    return List.copyOf(inner.tokens);
  }

  private void add(Kind kind, String text, List<List<Token>> templates) {
    add(kind, text, templates, text.length());
  }

  private void add(Kind kind, String text, List<List<Token>> templates, int length) {
    tokens.add(new Token(kind, text, line, !spaced, templates));
    at += length;
    line = false;
    spaced = false;
  }
}
