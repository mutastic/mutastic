package io.mutastic.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/// A file, class, object or interface of one Kotlin source, as far as which constant a name means
/// in it: the constants it declares, its companion and the types it extends.
final class KotlinScope {
  private final @Nullable KotlinScope outer;
  private final String name;
  private final String owner;
  private final String topLevel;
  private final @Nullable String item;
  private final List<String> supertypes;
  private final Map<String, KotlinScope> nested = new HashMap<>();
  private final Map<String, KotlinConstants.Declared> constants = new HashMap<>();
  private @Nullable KotlinScope companion;

  private KotlinScope(
      @Nullable KotlinScope outer,
      String name,
      String owner,
      String topLevel,
      @Nullable String item,
      List<String> supertypes) {
    this.outer = outer;
    this.name = name;
    this.owner = owner;
    this.topLevel = topLevel;
    this.item = item;
    this.supertypes = List.copyOf(supertypes);
  }

  /// A file's top level, whose functions are in the class `owner`, `TimeoutsKt`.
  static KotlinScope file(String owner, String topLevel) {
    return new KotlinScope(null, "", owner, topLevel, null, List.of());
  }

  /// A class, object or interface named `name` declared in this one, extending `supertypes` by
  /// their simple names.
  KotlinScope named(String name, List<String> supertypes, String packagePrefix) {
    boolean top = outer == null;
    var scope =
        new KotlinScope(
            this,
            name,
            top ? name : owner + "." + name,
            top ? packagePrefix + name : topLevel,
            item,
            supertypes);
    nested.put(name, scope);
    return scope;
  }

  /// This one's companion object, named `name`.
  KotlinScope companion(String name, List<String> supertypes, String packagePrefix) {
    var scope = named(name, supertypes, packagePrefix);
    companion = scope;
    return scope;
  }

  /// A class with no name, or one declared in code, whose code is counted in `item`.
  KotlinScope unnamed(String item, List<String> supertypes) {
    return new KotlinScope(this, "", owner, topLevel, item, supertypes);
  }

  /// How items name what's declared here: `Timeouts`, `Box.Companion` or `TimeoutsKt`.
  String owner() {
    return owner;
  }

  String topLevel() {
    return topLevel;
  }

  /// The item all code here is counted in, for a class with no name or one declared in code.
  Optional<String> item() {
    return Optional.ofNullable(item);
  }

  boolean isFile() {
    return outer == null;
  }

  @Nullable KotlinScope outer() {
    return outer;
  }

  String name() {
    return name;
  }

  List<String> supertypes() {
    return supertypes;
  }

  @Nullable KotlinScope companionObject() {
    return companion;
  }

  Optional<KotlinScope> nested(String simpleName) {
    return Optional.ofNullable(nested.get(simpleName));
  }

  void declare(KotlinConstants.Declared constant) {
    constants.put(constant.name(), constant);
  }

  Optional<KotlinConstants.Declared> declared(String constant) {
    return Optional.ofNullable(constants.get(constant));
  }

  /// Every scope declared here, and in them, by name.
  List<KotlinScope> all() {
    var found = new ArrayList<KotlinScope>();
    found.add(this);
    nested.values().forEach(scope -> found.addAll(scope.all()));
    return found;
  }
}
