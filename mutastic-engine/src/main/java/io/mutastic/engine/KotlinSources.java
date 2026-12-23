package io.mutastic.engine;

import io.mutastic.engine.KotlinCode.Where;
import io.mutastic.engine.KotlinTokens.Kind;
import io.mutastic.engine.KotlinTokens.Text;
import io.mutastic.engine.KotlinTokens.Token;
import io.mutastic.engine.KotlinValue.Constant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/// The constant expressions with an operator in one Kotlin file that kotlinc works out in code
/// mutastic mutates: a function's body, a property's getter or setter, and a lambda anywhere, as
/// `60 * 1000`, `LIMIT + 1` or `1 shl 4`. A property's value, an `init` block and a constructor are
/// never mutated, folded or not, so what's in them isn't counted, but a lambda in them is; nor is a
/// default value, which kotlinc keeps in a method of its own. Read from the source, never compiled.
final class KotlinSources {
  /// Words that can come before a declaration's keyword.
  private static final Set<String> MODIFIERS =
      Set.of(
          "public",
          "private",
          "protected",
          "internal",
          "open",
          "final",
          "abstract",
          "sealed",
          "data",
          "enum",
          "annotation",
          "inner",
          "value",
          "inline",
          "noinline",
          "crossinline",
          "suspend",
          "tailrec",
          "operator",
          "infix",
          "external",
          "override",
          "lateinit",
          "const",
          "companion",
          "expect",
          "actual",
          "vararg");

  /// The keywords a declaration has.
  private static final Set<String> DECLARING =
      Set.of(
          "fun",
          "val",
          "var",
          "class",
          "interface",
          "object",
          "init",
          "constructor",
          "typealias",
          "get",
          "set");

  /// What comes before a member's name when it's called.
  private static final Set<String> CALLED = Set.of(".", "?.", "::");

  /// What a line can end with and still go on to the next: any operator but these.
  private static final Set<String> ENDS_A_LINE = Set.of(")", "]", "}", ">", "?", "!!", "++", "--");

  /// Code to read once every constant's type is known.
  private record Region(int from, int to, Where where) {}

  /// The names `@JvmName` gives a member's function, getter and setter, by its use-site target:
  /// none, `get:` or `set:`.
  private record Renamed(
      @Nullable String function, @Nullable String getter, @Nullable String setter) {
    static final Renamed NONE = new Renamed(null, null, null);

    Renamed with(Annotation annotation) {
      var name = annotation.jvmName();
      if (name == null) {
        return this;
      }
      return switch (annotation.target()) {
        case "" -> new Renamed(name, getter, setter);
        case "get" -> new Renamed(function, name, setter);
        case "set" -> new Renamed(function, getter, name);
        default -> this;
      };
    }
  }

  /// An annotation: its use-site target, `file` for `@file:`, or none; the name a `@JvmName` gives;
  /// and where it ends.
  private record Annotation(String target, @Nullable String jvmName, int end) {}

  /// A property, for the getter or setter that follows it on a line of its own.
  private record Property(String name, boolean extension, Renamed renamed) {}

  /// A property's name, whether it's an extension's, and the token after the name.
  private record Named(String name, boolean extension, int after) {}

  private final Text text;
  private final KotlinConstants constants;
  private final Predicate<String> counted;
  private final List<Region> regions = new ArrayList<>();
  private final List<FoldedSources.Folded> found = new ArrayList<>();
  private String packagePrefix = "";
  private boolean resolved;

  private KotlinSources(Text text, Predicate<String> counted) {
    this.text = text;
    this.constants = new KotlinConstants(KotlinSourceNames.of(text));
    this.counted = counted;
  }

  /// What kotlinc works out in the Kotlin source `source`, of the file `fileName`, in the classes
  /// `counted` takes by binary name.
  static List<FoldedSources.Folded> in(
      String fileName, CharSequence source, Predicate<String> counted) {
    var sources = new KotlinSources(Text.of(KotlinTokens.of(source)), counted);
    sources.file(fileName);
    sources.constants.resolve(sources::inferred);
    sources.resolved = true;
    sources.regions.forEach(region -> sources.read(region.from(), region.to(), region.where()));
    return List.copyOf(sources.found);
  }

  KotlinConstants constants() {
    return constants;
  }

  /// Keeps `constant`, found where `where` says.
  void found(Where where, Constant constant) {
    var topLevel = where.scope().topLevel();
    if (counted.test(topLevel)) {
      found.add(
          new FoldedSources.Folded(topLevel, where.item(), constant.leaves(), constant.written()));
    }
  }

  /// A class or an object declared in code at `at`, whose code is counted in `where`'s item: where
  /// it ends. One in a string's template is read as code: where it is.
  int local(Text code, int at, Where where) {
    if (code != text) {
      return at;
    }
    return declared(
        at,
        statementEnd(at),
        (name, supertypes) -> where.scope().unnamed(where.item(), supertypes));
  }

  private Optional<String> inferred(KotlinConstants.Declared constant) {
    var where = new Where(this, constant.scope(), "", false, false);
    return KotlinCode.type(constant.text(), constant.from(), constant.to(), where);
  }

  private void region(int from, int to, Where where) {
    if (resolved) {
      read(from, to, where);
    } else {
      regions.add(new Region(from, to, where));
    }
  }

  private void read(int from, int to, Where where) {
    KotlinCode.statements(text, from, to, where);
  }

  /// The file's top level, after its annotations, its package and its imports.
  private void file(String fileName) {
    int at = 0;
    @Nullable String jvmName = null;
    while (true) {
      var token = text.at(at);
      if (token.is("@") && annotation(at).target().equals("file")) {
        jvmName = Optional.ofNullable(annotation(at).jvmName()).orElse(jvmName);
        at = annotation(at).end();
      } else if (token.isWord("package")) {
        at = packaged(at + 1);
      } else if (token.isWord("import")) {
        at = lineEnd(at + 1);
      } else {
        break;
      }
    }
    var owner = jvmName == null ? fileClass(fileName) : jvmName;
    members(at, KotlinScope.file(owner, packagePrefix + owner));
  }

  /// `TimeoutsKt` for `Timeouts.kt`: the class kotlinc puts a file's functions in.
  static String fileClass(String fileName) {
    var base = fileName.endsWith(".kt") ? fileName.substring(0, fileName.length() - 3) : fileName;
    var name = new StringBuilder();
    for (int at = 0; at < base.length(); at++) {
      name.append(Character.isJavaIdentifierPart(base.charAt(at)) ? base.charAt(at) : '_');
    }
    if (!name.isEmpty()) {
      name.setCharAt(0, Character.toUpperCase(name.charAt(0)));
    }
    return name + "Kt";
  }

  /// The package's name, from `from` to the end of its line: where it ends.
  private int packaged(int from) {
    var name = new StringBuilder();
    int at = from;
    while (!text.at(at).lineBefore() && (text.at(at).kind() == Kind.WORD || text.at(at).is("."))) {
      name.append(text.at(at).text());
      at++;
    }
    packagePrefix = name.isEmpty() ? "" : name + ".";
    return at;
  }

  /// Past the rest of the line from `from`, or its `;`.
  private int lineEnd(int from) {
    int at = from + 1;
    while (!text.at(at).lineBefore() && !text.at(at - 1).is(";")) {
      at++;
    }
    return at;
  }

  /// The members from `from` of `scope`, up to the `}` that ends them or the file's end, each ended
  /// by a line that starts another.
  private void members(int from, KotlinScope scope) {
    int at = from;
    @Nullable Property last = null;
    while (!text.at(at).is("}") && text.at(at).kind() != Kind.END) {
      if (text.at(at).is(";")) {
        at++;
      } else {
        int end = memberEnd(at);
        last = member(at, end, scope, last);
        at = end;
      }
    }
  }

  /// Where the member at `from` ends: at a `;`, at the `}` that ends what it's in, or at a line
  /// that starts a declaration, once this one has its keyword, unless the line before goes on.
  private int memberEnd(int from) {
    boolean declared = declares(text.at(from));
    int at = from + 1;
    while (!ends(at) && !(declared && startsMember(at))) {
      declared |= declares(text.at(at));
      at = opens(text.at(at)) ? text.close(at) + 1 : at + 1;
    }
    return at;
  }

  /// Where a class declared in code at `from` ends: at a `;`, at the `}` that ends what it's in, or
  /// at a line break the line before doesn't go on past, which a body is never before.
  private int statementEnd(int from) {
    int at = from + 1;
    while (!ends(at) && !(text.at(at).lineBefore() && !goesOn(at) && !text.at(at).is("{"))) {
      at = opens(text.at(at)) ? text.close(at) + 1 : at + 1;
    }
    return at;
  }

  /// Whether what's at `at` ends a member or a statement: a `;`, a `}`, or the end.
  private boolean ends(int at) {
    var token = text.at(at);
    return token.is(";") || token.is("}") || token.kind() == Kind.END;
  }

  private static boolean declares(Token token) {
    return DECLARING.contains(token.text());
  }

  /// Whether a member starts on the line at `at`: it starts with an annotation, a modifier or a
  /// declaration's keyword, and the line before doesn't go on.
  private boolean startsMember(int at) {
    var token = text.at(at);
    boolean starts =
        token.is("@") || DECLARING.contains(token.text()) || MODIFIERS.contains(token.text());
    return starts && token.lineBefore() && !goesOn(at);
  }

  /// Whether the line before `at` goes on to it: it ends with an operator.
  private boolean goesOn(int at) {
    var token = text.at(at - 1);
    return token.kind() == Kind.OPERATOR && !ENDS_A_LINE.contains(token.text());
  }

  private static boolean opens(Token token) {
    return token.is("(") || token.is("{");
  }

  /// One member, from `from` to `end`: the property it is, if it's one, for a getter or setter on a
  /// line after it.
  private @Nullable Property member(int from, int end, KotlinScope scope, @Nullable Property last) {
    int at = from;
    var renamed = Renamed.NONE;
    boolean isConst = false;
    boolean companion = false;
    while (text.at(at).is("@") || MODIFIERS.contains(text.at(at).text())) {
      if (text.at(at).is("@")) {
        renamed = renamed.with(annotation(at));
        at = annotation(at).end();
      } else {
        isConst |= text.at(at).isWord("const");
        companion |= text.at(at).isWord("companion");
        at++;
      }
    }
    return declaration(new Head(at, end, scope, renamed, isConst, companion), last);
  }

  /// A member's declaration, after its annotations and modifiers.
  private record Head(
      int at, int end, KotlinScope scope, Renamed renamed, boolean isConst, boolean companion) {}

  private @Nullable Property declaration(Head head, @Nullable Property last) {
    var scope = head.scope();
    switch (text.at(head.at()).text()) {
      case "fun" -> {
        if (text.at(head.at() + 1).isWord("interface")) {
          declared(head.at() + 1, head.end(), named(scope, false));
        } else {
          function(head);
        }
      }
      case "val", "var" -> {
        return property(head);
      }
      case "class", "interface" -> declared(head.at(), head.end(), named(scope, false));
      case "object" -> declared(head.at(), head.end(), named(scope, head.companion()));
      case "init" -> blockOf(head, scope.item().orElse(scope.owner()));
      case "constructor" -> blockOf(head, scope.item().orElse("new " + scope.owner() + "()"));
      case "get", "set" -> accessors(head.at(), head.end(), scope, last);
      default -> {}
    }
    return last;
  }

  /// A named class, or a companion, declared in `scope`, its name kept for a name to be qualified
  /// with, `Holder.LIMIT`.
  private BiFunction<String, List<String>, KotlinScope> named(
      KotlinScope scope, boolean isCompanion) {
    return (name, supertypes) -> {
      if (scope.item().isPresent()) {
        return scope.unnamed(scope.item().get(), supertypes);
      }
      var declared =
          isCompanion
              ? scope.companion(name, supertypes, packagePrefix)
              : scope.named(name, supertypes, packagePrefix);
      constants.declareClass(declared);
      return declared;
    };
  }

  /// An `init` block or a constructor's: not mutated, though a lambda in it is.
  private void blockOf(Head head, String item) {
    int open = find(head.at(), head.end(), "{");
    if (text.at(open).is("{")) {
      region(open + 1, text.close(open), new Where(this, head.scope(), item, false, false));
    }
  }

  /// The first `operator` at the depth of `from`, before `end`; `end` if there's none.
  private int find(int from, int end, String operator) {
    var member = text.upTo(end);
    int at = from;
    while (!member.at(at).is(operator) && member.at(at).kind() != Kind.END) {
      at = opens(member.at(at)) ? text.close(at) + 1 : at + 1;
    }
    return at;
  }

  /// `fun name(…) { … }` or `fun Receiver.name(…) = …`: its body, never its default values.
  private void function(Head head) {
    var member = text.upTo(head.end());
    int at = head.at();
    boolean extension = false;
    while (!member.at(at).is("(") && member.at(at).kind() != Kind.END) {
      var token = member.at(at);
      extension |= token.is(".");
      at = token.is("<") ? KotlinTokens.angles(text.tokens(), at) : at + 1;
    }
    // kotlinc takes no function without `(`, but a misreading mustn't loop or read past the end.
    if (member.at(at).kind() == Kind.END) {
      return;
    }
    var name = text.at(at - 1).text();
    var scope = head.scope();
    var called = head.renamed().function() == null ? name : head.renamed().function();
    var item = scope.item().orElse(scope.owner() + "." + called + "()");
    body(text.close(at), head.end(), new Where(this, scope, item, extension, true));
  }

  /// A function's or an accessor's body from `from`, past its return type: a block, or what follows
  /// `=`. One with neither has none.
  private void body(int from, int end, Where where) {
    var member = text.upTo(end);
    int at = from;
    while (!member.at(at).is("{") && !member.at(at).is("=") && member.at(at).kind() != Kind.END) {
      at++;
    }
    region(at + 1, end, where);
  }

  /// A property: a constant's value is kept to work out its type; another's value isn't mutated,
  /// though a lambda in it is; its getter and setter are.
  private Property property(Head head) {
    var named = named(head);
    var name = named.name();
    var property = new Property(name, named.extension(), head.renamed());
    int accessor = accessorStart(named.after(), head.end());
    int value = valueStart(named.after(), accessor);
    if (head.isConst()) {
      declareConstant(head, name, named.after(), accessor);
    } else {
      var scope = head.scope();
      var item = scope.item().orElse(scope.owner() + "." + name);
      region(value, accessor, new Where(this, scope, item, false, false));
    }
    accessors(accessor, head.end(), head.scope(), property);
    return property;
  }

  /// A property's name, past its type parameters and any receiver's type.
  private Named named(Head head) {
    int at = head.at() + 1;
    if (text.at(at).is("<")) {
      at = KotlinTokens.angles(text.tokens(), at);
    }
    boolean extension = false;
    while (text.at(pastArguments(at + 1)).is(".")) {
      extension = true;
      at = pastArguments(at + 1) + 1;
    }
    return new Named(text.at(at).text(), extension, at + 1);
  }

  /// Past a type's arguments at `at`, `List<T>`, if there are.
  private int pastArguments(int at) {
    return text.at(at).is("<") ? KotlinTokens.angles(text.tokens(), at) : at;
  }

  /// Where a property's value starts, after `=` or `by`; `end` if it has none.
  private int valueStart(int from, int end) {
    var member = text.upTo(end);
    int at = from;
    while (!member.at(at).is("=") && !member.at(at).isWord("by")) {
      if (member.at(at).kind() == Kind.END) {
        return at;
      }
      at++;
    }
    return at + 1;
  }

  /// Where a property's getter starts: `get(`, but not a member's call, `map.get(1)`. One on a line
  /// of its own is a member of its own, and Kotlin reads `set(` after a value as an infix call, so
  /// a setter is too.
  private int accessorStart(int from, int end) {
    var member = text.upTo(end);
    int at = from;
    while (member.at(at).kind() != Kind.END && !getter(member, at)) {
      at = opens(member.at(at)) ? text.close(at) + 1 : at + 1;
    }
    return at;
  }

  /// Whether a getter starts at `at` in `member`: `get(`, but not `map.get(`.
  private static boolean getter(Text member, int at) {
    return member.at(at).isWord("get")
        && member.at(at + 1).is("(")
        && !CALLED.contains(member.at(at - 1).text());
  }

  private void declareConstant(Head head, String name, int typeAt, int end) {
    int value = valueStart(typeAt, end);
    @Nullable String written = null;
    if (text.at(typeAt).is(":")) {
      var type = new StringBuilder();
      for (int at = typeAt + 1; at < value - 1; at++) {
        type.append(text.at(at).text());
      }
      written = type.toString();
    }
    constants.declare(new KotlinConstants.Declared(name, head.scope(), written, text, value, end));
  }

  /// The getters and setters from `from` to `end`, each a method of its own.
  private void accessors(int from, int end, KotlinScope scope, @Nullable Property property) {
    int at = from;
    while (property != null && at < end) {
      int next = accessorStart(at + 1, end);
      var token = text.at(at);
      var method = accessorMethod(property, token.isWord("get"));
      var item = scope.item().orElse(scope.owner() + "." + method + "()");
      body(at, next, new Where(this, scope, item, property.extension(), true));
      at = next;
    }
  }

  /// The method a property's getter or setter is: as `@get:JvmName` or `@set:JvmName` names it, or
  /// as kotlinc does.
  private static String accessorMethod(Property property, boolean getter) {
    var renamed = getter ? property.renamed().getter() : property.renamed().setter();
    return renamed == null ? accessorName(property.name(), getter) : renamed;
  }

  /// `getLimit` for `limit`'s getter; `isOpen` for `isOpen`'s, and `setOpen` for its setter.
  static String accessorName(String property, boolean getter) {
    boolean flag =
        property.startsWith("is")
            && property.length() > 2
            && Character.isUpperCase(property.charAt(2));
    if (flag) {
      return getter ? property : "set" + property.substring(2);
    }
    var capital = Character.toUpperCase(property.charAt(0)) + property.substring(1);
    return (getter ? "get" : "set") + capital;
  }

  /// A class, interface or object from its keyword at `from`: its members, or an enum's entries and
  /// members, in the scope `create` makes of its name and supertypes. Where it ends.
  private int declared(int from, int end, BiFunction<String, List<String>, KotlinScope> create) {
    int at = from + 1;
    String name = "Companion";
    if (text.at(at).kind() == Kind.WORD) {
      name = text.at(at).text();
      at++;
    }
    var supertypes = new ArrayList<String>();
    int open = header(at, end, supertypes);
    var scope = create.apply(name, supertypes);
    if (!text.at(open).is("{")) {
      return end;
    }
    int close = text.close(open);
    if (text.at(from - 1).isWord("enum")) {
      entries(open + 1, scope);
    } else {
      members(open + 1, scope);
    }
    return close + 1;
  }

  /// A class's header from `from`, past its type parameters and constructor: its supertypes, by
  /// their simple names, go in `supertypes`. Where its body starts; `end` if it has none.
  private int header(int from, int end, List<String> supertypes) {
    var member = text.upTo(end);
    int at = from;
    while (!member.at(at).is("{") && !member.at(at).is(":") && member.at(at).kind() != Kind.END) {
      at = skipped(at);
    }
    return find(supertypes(at, end, supertypes), end, "{");
  }

  /// The supertypes from `from`, each by the last part of its name, a delegate's `by` value left
  /// out, up to the body or `where`: where they end.
  private int supertypes(int from, int end, List<String> supertypes) {
    int at = from;
    boolean named = true;
    while (!text.at(at).is("{") && !text.at(at).isWord("where") && at < end) {
      var token = text.at(at);
      if (token.is(",")) {
        named = true;
      } else if (named && token.kind() == Kind.WORD && !text.at(at + 1).is(".")) {
        supertypes.add(token.text());
        named = false;
      }
      at = skipped(at);
    }
    return at;
  }

  /// Past the token at `at`: past a bracket's close, or type parameters' `>`.
  private int skipped(int at) {
    return text.at(at).is("(") ? text.close(at) + 1 : Math.max(pastArguments(at), at + 1);
  }

  /// An enum's entries from `from`, each a name other than a constant's, and its members after
  /// them. An entry's body counts in the entry, as an anonymous class's code does.
  private void entries(int from, KotlinScope scope) {
    int at = from;
    while (!text.at(at).is(";") && !text.at(at).is("}")) {
      constants.other(text.at(at).text());
      at = entry(at, scope);
    }
    members(at, scope);
  }

  /// The entry named at `name`, past its arguments and its body, if it has them: where it ends.
  private int entry(int name, KotlinScope scope) {
    int at = text.at(name + 1).is("(") ? text.close(name + 1) + 1 : name + 1;
    if (!text.at(at).is("{")) {
      return at;
    }
    var item = scope.item().orElse(scope.owner() + "." + text.at(name).text());
    members(at + 1, scope.unnamed(item, List.of(scope.name())));
    return text.close(at) + 1;
  }

  /// The annotation at `at`: `@Name`, `@a.Name(…)`, `@file:Name(…)` or `@[A B]`.
  private Annotation annotation(int at) {
    int name = at + 1;
    if (text.at(name).is("[")) {
      return new Annotation("", null, text.close(name) + 1);
    }
    var target = "";
    if (text.at(name + 1).is(":")) {
      target = text.at(name).text();
      name += 2;
    }
    while (text.at(name + 1).is(".")) {
      name += 2;
    }
    if (!text.at(name + 1).is("(")) {
      return new Annotation(target, null, name + 1);
    }
    return new Annotation(target, jvmName(name), text.close(name + 1) + 1);
  }

  /// The name `@JvmName("name")` at `name` gives, if it's a string with no template.
  private @Nullable String jvmName(int name) {
    var argument = text.at(name + 2);
    boolean renames =
        text.at(name).isWord("JvmName")
            && argument.kind() == Kind.STRING
            && argument.templates().isEmpty()
            && text.at(name + 3).is(")");
    return renames ? argument.text().substring(1, argument.text().length() - 1) : null;
  }
}
