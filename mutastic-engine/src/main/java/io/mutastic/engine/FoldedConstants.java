package io.mutastic.engine;

import com.sun.source.util.JavacTask;
import com.sun.source.util.Trees;
import io.mutastic.api.FoldedConstant;
import io.mutastic.api.Policy;
import io.mutastic.engine.code.SourcePaths;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.classfile.ClassModel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.ToolProvider;

/// The mutants a run doesn't make because javac works out a constant expression before mutastic
/// sees the class (decision 82): `60 * 60 * 24` is `86400` in the class file, with no `*` to
/// change. Found in the classes' Java sources, parsed and never compiled, and counted by the run's
/// operators, by the method each is in. Kotlin's sources aren't read.
public final class FoldedConstants {
  private FoldedConstants() {}

  /// What javac worked out in `models`' Java sources under `roots`, by item, the most first.
  public static List<FoldedConstant> in(
      Collection<ClassModel> models, List<Path> roots, Policy policy) {
    var files =
        models.stream()
            .flatMap(model -> SourcePaths.of(model, roots).stream())
            .filter(file -> file.toString().endsWith(".java"))
            .collect(Collectors.toCollection(java.util.TreeSet::new));
    if (files.isEmpty()) {
      return List.of();
    }
    Set<String> classes =
        models.stream()
            .map(model -> model.thisClass().asInternalName().replace('/', '.'))
            .collect(Collectors.toSet());
    return FoldedConstant.byMost(counted(List.copyOf(files), classes::contains, policy));
  }

  /// For each item in `files`' top-level classes that `counted` takes, how many mutants `policy`'s
  /// operators would make of what javac works out in it.
  static java.util.Map<String, Integer> counted(
      List<Path> files, Predicate<String> counted, Policy policy) {
    return FoldedCount.of(parsed(files, counted), policy);
  }

  /// The folded expressions in `files`, in the top-level classes `counted` takes. A file javac
  /// can't parse is left out.
  private static List<FoldedSources.Folded> parsed(List<Path> files, Predicate<String> counted) {
    var compiler = ToolProvider.getSystemJavaCompiler();
    var diagnostics = new DiagnosticCollector<JavaFileObject>();
    try (var manager =
        compiler.getStandardFileManager(
            diagnostics, java.util.Locale.ROOT, StandardCharsets.UTF_8)) {
      var task =
          (JavacTask)
              compiler.getTask(
                  null,
                  manager,
                  diagnostics,
                  List.of("-proc:none"),
                  null,
                  manager.getJavaFileObjectsFromPaths(files));
      return folded(task, diagnostics, counted);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static List<FoldedSources.Folded> folded(
      JavacTask task, DiagnosticCollector<JavaFileObject> diagnostics, Predicate<String> counted)
      throws IOException {
    var units = task.parse();
    var broken = broken(diagnostics);
    var positions = Trees.instance(task).getSourcePositions();
    var found = new ArrayList<FoldedSources.Folded>();
    for (var unit : units) {
      if (!broken.contains(unit.getSourceFile().toUri())) {
        found.addAll(FoldedSources.in(unit, positions, counted));
      }
    }
    return found;
  }

  private static Set<java.net.URI> broken(DiagnosticCollector<JavaFileObject> diagnostics) {
    return diagnostics.getDiagnostics().stream()
        .filter(diagnostic -> diagnostic.getKind() == Diagnostic.Kind.ERROR)
        .filter(diagnostic -> diagnostic.getSource() != null)
        .map(diagnostic -> diagnostic.getSource().toUri())
        .collect(Collectors.toSet());
  }
}
