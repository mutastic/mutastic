package io.mutastic.engine;

import com.sun.source.util.JavacTask;
import com.sun.source.util.Trees;
import io.mutastic.api.FoldedConstant;
import io.mutastic.api.FoldedConstant.Compiler;
import io.mutastic.api.Policy;
import io.mutastic.api.Project;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.ToolProvider;

/// The mutants a run doesn't make because javac works out a constant expression before mutastic
/// sees the class (decision 82): `60 * 60 * 24` is `86400` in the class file, with no `*` to
/// change. kotlinc does the same in a Kotlin source. Found in the classes' sources, parsed and
/// never compiled, and counted by the run's operators, by the method each is in.
public final class FoldedConstants {
  private FoldedConstants() {}

  /// What javac and kotlinc worked out in `project`'s Java and Kotlin sources, in its classes that
  /// are built, by item, the most first, counted by `policy`'s operators.
  public static List<FoldedConstant> in(Project project, Policy policy) {
    var java = files(project.sources(), ".java");
    var kotlin = files(project.sources(), ".kt");
    if (java.isEmpty() && kotlin.isEmpty()) {
      return List.of();
    }
    var built = built(project.classes());
    var found = new ArrayList<FoldedConstant>();
    if (!java.isEmpty()) {
      found.addAll(FoldedConstant.byMost(counted(java, built, policy), Compiler.JAVAC));
    }
    if (!kotlin.isEmpty()) {
      var counts = FoldedCount.of(kotlin(kotlin, built), policy);
      found.addAll(FoldedConstant.byMost(counts, Compiler.KOTLINC));
    }
    return FoldedConstant.byMost(found);
  }

  /// The files under `roots` whose names end with `suffix`, in order.
  private static List<Path> files(List<Path> roots, String suffix) {
    var files = new java.util.TreeSet<Path>();
    for (var root : roots) {
      if (Files.isDirectory(root)) {
        try (var walk = Files.walk(root)) {
          walk.filter(file -> file.toString().endsWith(suffix)).forEach(files::add);
        } catch (IOException e) {
          throw new UncheckedIOException(e);
        }
      }
    }
    return List.copyOf(files);
  }

  /// What kotlinc works out in `files`, in the classes `counted` takes. A file that can't be read
  /// as UTF-8 is left out.
  static List<FoldedSources.Folded> kotlin(List<Path> files, Predicate<String> counted) {
    var found = new ArrayList<FoldedSources.Folded>();
    for (var file : files) {
      try {
        var source = Files.readString(file, StandardCharsets.UTF_8);
        found.addAll(KotlinSources.in(file.getFileName().toString(), source, counted));
      } catch (java.nio.charset.MalformedInputException e) {
        // Not UTF-8: left out, as a Java file javac can't parse is.
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }
    return found;
  }

  /// Whether a top-level class, by binary name, was built into one of `roots`: a source the build
  /// left out, or one of another module's, isn't counted.
  private static Predicate<String> built(List<Path> roots) {
    return name ->
        roots.stream()
            .anyMatch(root -> Files.isRegularFile(root.resolve(name.replace('.', '/') + ".class")));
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
      if (!broken.contains(unit.getSourceFile())) {
        found.addAll(FoldedSources.in(unit, positions, counted));
      }
    }
    return found;
  }

  /// The files javac said anything of as it parsed them: parsing says only what's wrong, and a file
  /// with something wrong is left out rather than read for what it may not mean.
  private static Set<JavaFileObject> broken(DiagnosticCollector<JavaFileObject> diagnostics) {
    var files = new java.util.HashSet<JavaFileObject>();
    diagnostics.getDiagnostics().forEach(diagnostic -> files.add(diagnostic.getSource()));
    return files;
  }
}
