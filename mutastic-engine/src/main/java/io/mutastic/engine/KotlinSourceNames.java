package io.mutastic.engine;

import io.mutastic.engine.KotlinTokens.Kind;
import io.mutastic.engine.KotlinTokens.Text;
import io.mutastic.engine.KotlinTokens.Token;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/// The names a Kotlin file gives anything but a `const val` or a type: a property or a local, a
/// function, a parameter, a lambda's parameter, a loop's variable and an import. Read from the
/// tokens alone, so it takes in more than kotlinc would, never less: a name it finds isn't taken
/// for a constant anywhere in the file.
final class KotlinSourceNames {
  /// What comes before a name followed by `:` that isn't a parameter's or a typed declaration's: a
  /// type's, whose `:` starts its supertypes, or a property's, read as one.
  private static final Set<String> UNTYPED = Set.of("class", "object", "interface", "val", "var");

  /// What a lambda's parameters are written with besides names: `(a, b): Pair<A?, B>`.
  private static final Set<String> PARAMETER_PARTS = Set.of(",", "(", ")", ":", ".", "<", ">", "?");

  private final Text text;
  private final List<Token> tokens;
  private final Set<String> found = new HashSet<>();

  private KotlinSourceNames(Text text) {
    this.text = text;
    this.tokens = text.tokens();
  }

  /// The names declared in `tokens`, a whole file's, and in its strings' templates.
  static Set<String> of(Text text) {
    var names = new KotlinSourceNames(text);
    for (int at = 0; at < text.size(); at++) {
      names.at(at);
    }
    for (var token : text.tokens()) {
      token.templates().forEach(template -> names.found.addAll(of(Text.of(template))));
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
    } else if (typed(at)) {
      found.add(token.text());
    }
  }

  /// A parameter or a typed declaration, `count: Int`; not a property's, read as one, nor a type's,
  /// nor an annotation's target (`@file:`).
  private boolean typed(int at) {
    if (tokens.get(at).kind() != Kind.WORD || !next(at).is(":")) {
      return false;
    }
    var before = previous(at);
    return !before.is("@") && !UNTYPED.contains(before.text());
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
    int at = token(from).is("<") ? KotlinTokens.angles(tokens, from) : from;
    while (token(pastArguments(at + 1)).is(".")) {
      at = pastArguments(at + 1) + 1;
    }
    if (token(at).kind() == Kind.WORD) {
      found.add(token(at).text());
    }
  }

  /// Past a receiver's type arguments at `at`, `List<T>.`, if there are.
  private int pastArguments(int at) {
    return token(at).is("<") ? KotlinTokens.angles(tokens, at) : at;
  }

  /// `import a.b.Name`, or `import a.b.Name as Other`: each word, as one may be a constant's name.
  private void imported(int from) {
    int at = from;
    while (token(at).kind() == Kind.WORD && !token(at).isWord("as") && !token(at).lineBefore()) {
      found.add(token(at).text());
      at = next(at).is(".") ? at + 2 : at + 1;
    }
    if (token(at).isWord("as")) {
      found.add(token(at + 1).text());
    }
  }

  /// A lambda's parameters, `{ a, (b, c) -> …`: the words back to its `{`, unless it's a `when`'s,
  /// whose first branch looks alike.
  private void parameters(int from) {
    int at = from;
    while (token(at).kind() == Kind.WORD || PARAMETER_PARTS.contains(token(at).text())) {
      at--;
    }
    if (token(at).is("{") && !whenBody(at)) {
      for (int word = at + 1; word <= from; word++) {
        if (token(word).kind() == Kind.WORD) {
          found.add(token(word).text());
        }
      }
    }
  }

  /// Whether the `{` at `open` is a `when`'s, `when {` or `when (x) {`.
  private boolean whenBody(int open) {
    int keyword = previous(open).is(")") ? text.open(open - 1) : open;
    return previous(keyword).isWord("when");
  }

  /// The words of `(a, b)`, or of a loop's `x in`, from `from`.
  private void destructured(int from) {
    for (int at = from; ; at++) {
      var token = token(at);
      if (token.kind() == Kind.WORD && !token.isWord("in")) {
        found.add(token.text());
      } else if (!token.is(",") && !token.is("(") && !token.is(":")) {
        return;
      }
    }
  }

  /// The token at `at`, or [KotlinTokens#END] past either end.
  private Token token(int at) {
    return at >= 0 && at < tokens.size() ? tokens.get(at) : KotlinTokens.END;
  }

  private Token next(int at) {
    return token(at + 1);
  }

  private Token previous(int at) {
    return token(at - 1);
  }
}
