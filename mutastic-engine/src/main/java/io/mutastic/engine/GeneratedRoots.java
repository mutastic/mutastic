package io.mutastic.engine;

import io.mutastic.api.Project;
import io.mutastic.engine.code.SourcePaths;
import java.lang.classfile.ClassModel;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.Nullable;

/// The source roots the build generates: those it declares inside its own build directory, where a
/// code generator writes what it makes (Netflix DGS's `build/generated`, an annotation processor's
/// `target/generated-sources/annotations`). A class whose source is in one is a tool's, whatever
/// its source says, as a class with `@Generated` is.
///
/// The build directory is read from the build's own layout, not its name: it's where the compiled
/// classes are, below the directory they share with the module's sources (`build/` for
/// `build/classes/java/main` beside `src/main/java`, `target/` for `target/classes`).
final class GeneratedRoots {
  /// None: for a run with no source roots.
  static final GeneratedRoots NONE = new GeneratedRoots(List.of(), Map.of());

  private final List<Path> generated;

  /// Each generated root, as the module names it: `build/generated`.
  private final Map<Path, String> shown;

  /// Each class's root, by internal name, once read.
  private final Map<String, Optional<Path>> byClass = new ConcurrentHashMap<>();

  private GeneratedRoots(List<Path> generated, Map<Path, String> shown) {
    this.generated = List.copyOf(generated);
    this.shown = Map.copyOf(shown);
  }

  /// The roots of `project`'s sources that are in its build directory.
  static GeneratedRoots of(Project project) {
    return of(project.classes(), project.sources());
  }

  /// The same, from where the classes are compiled to and the source roots.
  static GeneratedRoots of(List<Path> classes, List<Path> sources) {
    var buildDirectories = buildDirectories(classes, sources);
    var generated = new ArrayList<Path>();
    var shown = new java.util.HashMap<Path, String>();
    for (var root : sources) {
      var normal = root.toAbsolutePath().normalize();
      for (var build : buildDirectories) {
        if (normal.startsWith(build)) {
          generated.add(normal);
          shown.put(normal, named(build, normal));
        }
      }
    }
    return new GeneratedRoots(generated, shown);
  }

  /// For each classes directory and source root, the directory below the one they share that the
  /// classes are in: `/m/build` for `/m/build/classes/java/main` and `/m/src/main/java`. A
  /// generated root gives one too (`/m/build/classes`, beside `/m/build/generated`), which holds no
  /// source.
  private static List<Path> buildDirectories(List<Path> classes, List<Path> sources) {
    var found = new LinkedHashSet<Path>();
    for (var compiled : classes) {
      var output = compiled.toAbsolutePath().normalize();
      for (var source : sources) {
        var root = source.toAbsolutePath().normalize();
        var shared = shared(output, root);
        if (shared != null && !shared.equals(output) && !shared.equals(root)) {
          found.add(shared.resolve(shared.relativize(output).getName(0)));
        }
      }
    }
    return List.copyOf(found);
  }

  /// `build/generated`: the root as the module names it, from the directory the build one is in.
  private static String named(Path build, Path root) {
    var module = build.getParent();
    return (module == null ? root : module.relativize(root)).toString().replace('\\', '/');
  }

  /// The deepest directory `one` and `other` are both in, or null if none.
  private static @Nullable Path shared(Path one, Path other) {
    var at = one;
    while (at != null && !other.startsWith(at)) {
      at = at.getParent();
    }
    return at;
  }

  /// The generated root `model`'s source is in, as the module names it, if it's in one.
  Optional<String> holding(ClassModel model) {
    if (generated.isEmpty()) {
      return Optional.empty();
    }
    return byClass
        .computeIfAbsent(
            model.thisClass().asInternalName(),
            name ->
                SourcePaths.of(model, generated)
                    .flatMap(
                        file ->
                            generated.stream()
                                .filter(root -> file.toAbsolutePath().normalize().startsWith(root))
                                .findFirst()))
        .map(shown::get);
  }
}
