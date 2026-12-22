package io.mutastic.engine;

import io.mutastic.engine.KotlinTokens.Kind;
import io.mutastic.engine.KotlinTokens.Token;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/// The names a Kotlin file gives anything but a `const val` or a type: a property or a local, a
/// function, a parameter, a lambda's parameter, a loop's variable and an import. Read from the
/// tokens alone, so it takes in more than kotlinc would, never less: a name it finds isn't taken
/// for a constant anywhere in the file.
final class KotlinNames {
  private final List<Token> tokens;
  private final Set<String> found = new HashSet<>();

  private KotlinNames(List<Token> tokens) {
    this.tokens = tokens;
  }

  /// The names declared in `tokens`, a whole file's, and in its strings' templates.
  static Set<String> of(List<Token> tokens) {
    var names = new KotlinNames(tokens);
    for (int at = 0; at < tokens.size(); at++) {
      names.at(at);
    }
    for (var token : tokens) {
      token.templates().forEach(template -> names.found.addAll(of(template)));
    }
    return Set.copyOf(names.found);
  }

  private void at(int at) {
    var token = tokens.get(at);
    if (token.isWord("val") || token.isWord("var")) {
      variable(at);
    } else if (token.isWord("fun")) {
      function(at + 1);
    } else if (token.isWord("import")) {
      imported(at + 1);
    } else if (token.is("->")) {
      parameters(at - 1);
    } else if (token.isWord("for")) {
      destructured(at + 2);
    } else if (token.kind() == Kind.WORD && typed(at)) {
      found.add(token.text());
    }
  }

  /// A parameter or a typed declaration, `count: Int`; not a constant's own, nor a type's, nor an
  /// annotation's target (`@file:`).
  private boolean typed(int at) {
    if (!next(at).is(":")) {
      return false;
    }
    var before = previous(at);
    return !before.is("@")
        && !before.isWord("class")
        && !before.isWord("object")
        && !before.isWord("interface")
        && !(before.isWord("val") && previous(at - 1).isWord("const"));
  }

  private void variable(int at) {
    if (previous(at).isWord("const")) {
      return;
    }
    if (next(at).is("(")) {
      destructured(at + 1);
    } else {
      function(at + 1);
    }
  }

  /// A declaration's name: the last word of `Receiver.name`, after any type parameters.
  private void function(int from) {
    int at = from;
    if (at < tokens.size() && tokens.get(at).is("<")) {
      at = KotlinTokens.angles(tokens, at);
    }
    @org.jspecify.annotations.Nullable String name = null;
    while (at < tokens.size() && tokens.get(at).kind() == Kind.WORD) {
      name = tokens.get(at).text();
      if (!next(at).is(".")) {
        break;
      }
      at += 2;
    }
    if (name != null) {
      found.add(name);
    }
  }

  /// `import a.b.Name`, or `import a.b.Name as Other`.
  private void imported(int from) {
    int at = from;
    while (at < tokens.size()
        && (tokens.get(at).kind() == Kind.WORD || tokens.get(at).is("."))
        && !tokens.get(at).isWord("as")
        && (at == from || !tokens.get(at).lineBefore())) {
      if (tokens.get(at).kind() == Kind.WORD) {
        found.add(tokens.get(at).text());
      }
      at++;
    }
    if (at + 1 < tokens.size() && tokens.get(at).isWord("as")) {
      found.add(tokens.get(at + 1).text());
    }
  }

  /// A lambda's parameters, `{ a, (b, c) -> …`: the words back to its `{`, unless it's a `when`'s,
  /// whose first branch looks alike.
  private void parameters(int from) {
    int at = from;
    while (at >= 0 && parameterPart(tokens.get(at))) {
      at--;
    }
    if (at >= 0 && tokens.get(at).is("{") && !whenBody(at)) {
      for (int word = at + 1; word <= from; word++) {
        if (tokens.get(word).kind() == Kind.WORD) {
          found.add(tokens.get(word).text());
        }
      }
    }
  }

  /// Whether the `{` at `open` is a `when`'s, `when {` or `when (x) {`.
  private boolean whenBody(int open) {
    if (previous(open).isWord("when")) {
      return true;
    }
    if (!previous(open).is(")")) {
      return false;
    }
    int depth = 0;
    for (int at = open - 1; at >= 0; at--) {
      depth += tokens.get(at).is(")") ? 1 : tokens.get(at).is("(") ? -1 : 0;
      if (depth == 0) {
        return previous(at).isWord("when");
      }
    }
    return false;
  }

  private static boolean parameterPart(Token token) {
    return token.kind() == Kind.WORD
        || token.is(",")
        || token.is("(")
        || token.is(")")
        || token.is(":")
        || token.is(".")
        || token.is("<")
        || token.is(">")
        || token.is("?");
  }

  /// The words of `(a, b)`, or of a loop's `x in`, from `from`.
  private void destructured(int from) {
    for (int at = from; at < tokens.size(); at++) {
      var token = tokens.get(at);
      if (token.kind() == Kind.WORD && !token.isWord("in")) {
        found.add(token.text());
      } else if (!token.is(",") && !token.is("(") && !token.is(":")) {
        return;
      }
    }
  }

  private Token next(int at) {
    return at + 1 < tokens.size() ? tokens.get(at + 1) : KotlinTokens.END;
  }

  private Token previous(int at) {
    return at > 0 ? tokens.get(at - 1) : KotlinTokens.END;
  }
}
