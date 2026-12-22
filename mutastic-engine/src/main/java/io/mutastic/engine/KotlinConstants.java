package io.mutastic.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/// Which `const val` of one Kotlin file a name means where it's written, and its type. A name the
/// file gives anything else, or that a type declared in another file could give a member of, isn't
/// taken for a constant, as which one it means is kotlinc's to say: what this finds can be too
/// little, never too much.
final class KotlinConstants {
  /// A `const val` the file declares: its value is the tokens from `from` to `to`.
  ///
  /// @param written its type as written, `Int`, or none when kotlinc works it out from the value
  record Declared(
      String name,
      KotlinScope scope,
      @Nullable String written,
      KotlinTokens.Text text,
      int from,
      int to) {}

  private static final Map<String, String> TYPES =
      Map.of(
          "Int", "int",
          "Long", "long",
          "Short", "short",
          "Byte", "byte",
          "Double", "double",
          "Float", "float",
          "Char", "char",
          "Boolean", "boolean",
          "String", "String");

  private final Set<String> others;
  private final Map<String, KotlinScope> classes = new HashMap<>();
  private final Set<String> repeated = new HashSet<>();
  private final List<Declared> declared = new ArrayList<>();
  private final Map<Declared, String> types = new HashMap<>();

  /// @param others the names the file gives anything but a constant or a type
  KotlinConstants(Set<String> others) {
    this.others = new HashSet<>(others);
  }

  /// Takes `name` for something other than a constant, as an enum's entry.
  void other(String name) {
    others.add(name);
  }

  /// The Java type of the Kotlin type `written`, `Int` or `kotlin.Int`, if a constant can have it.
  static Optional<String> javaType(String written) {
    var simple = written.startsWith("kotlin.") ? written.substring("kotlin.".length()) : written;
    return Optional.ofNullable(TYPES.get(simple));
  }

  void declareClass(KotlinScope scope) {
    if (classes.putIfAbsent(scope.name(), scope) != null) {
      repeated.add(scope.name());
    }
  }

  void declare(Declared constant) {
    declared.add(constant);
    constant.scope().declare(constant);
  }

  /// Works out each constant's type, from its value where it isn't written, by `infer`, until no
  /// more are found: a constant may name one declared after it.
  void resolve(Function<Declared, Optional<String>> infer) {
    boolean grew = true;
    while (grew) {
      grew = false;
      for (var constant : declared) {
        if (!types.containsKey(constant)) {
          var type =
              constant.written() == null ? infer.apply(constant) : javaType(constant.written());
          type.ifPresent(found -> types.put(constant, found));
          grew |= type.isPresent();
        }
      }
    }
  }

  /// The type of the constant `name` means in `scope`, unqualified, if it's one of this file's.
  Optional<String> unqualified(String name, KotlinScope scope) {
    if (others.contains(name) || classes.containsKey(name)) {
      return Optional.empty();
    }
    for (KotlinScope at = scope; at != null; at = at.outer()) {
      var found = inScope(name, at);
      if (found.isPresent() || (!at.isFile() && inherits(at))) {
        return found.flatMap(this::typeOf);
      }
      var companion = at.companionObject();
      if (companion != null) {
        found = inScope(name, companion);
        if (found.isPresent() || inherits(companion)) {
          return found.flatMap(this::typeOf);
        }
      }
    }
    return Optional.empty();
  }

  private static Optional<Declared> inScope(String name, KotlinScope scope) {
    return scope.declared(name);
  }

  /// The type of the constant `path` names, `Holder.LIMIT` or `Box.Companion.LIMIT`, if it's one of
  /// this file's.
  Optional<String> qualified(List<String> path) {
    var first = path.getFirst();
    if (others.contains(first) || repeated.contains(first) || !classes.containsKey(first)) {
      return Optional.empty();
    }
    var scope = classes.get(first);
    for (var name : path.subList(1, path.size() - 1)) {
      var next = scope.nested(name);
      if (next.isEmpty()) {
        return Optional.empty();
      }
      scope = next.get();
    }
    return member(scope, path.getLast());
  }

  private Optional<String> member(KotlinScope scope, String name) {
    var companion = scope.companionObject();
    var found = scope.declared(name);
    if (found.isEmpty() && companion != null) {
      found = companion.declared(name);
    }
    return found.flatMap(this::typeOf);
  }

  private Optional<String> typeOf(Declared constant) {
    return Optional.ofNullable(types.get(constant));
  }

  /// Whether `scope` may inherit a member of that name: it extends a type declared in another file,
  /// or one of this file's that does. Its own declarations come before what it inherits.
  private boolean inherits(KotlinScope scope) {
    return inherits(scope, new HashSet<>());
  }

  private boolean inherits(KotlinScope scope, Set<KotlinScope> seen) {
    if (!seen.add(scope)) {
      return false;
    }
    for (var supertype : scope.supertypes()) {
      var declared = repeated.contains(supertype) ? null : classes.get(supertype);
      if (declared == null || inherits(declared, seen)) {
        return true;
      }
    }
    return false;
  }
}
