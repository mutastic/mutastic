package io.mutastic.cli;

import io.mutastic.api.BuildTool;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;

/// The modules of a build that have a run on record, found without running the build: a run keeps
/// its record in its module's work directory, under the build's for Gradle and the module's own for
/// Maven.
final class ModuleRuns {
  private static final String RECORD = "last-run.tsv";

  /// How far down a module is looked for.
  private static final int DEEPEST = 6;

  /// Directories that hold no module, or too much to walk.
  private static final Set<String> PASSED_BY = Set.of("node_modules", "src", "build");

  private ModuleRuns() {}

  /// The first module of the build in `directory` with a run on record, by name.
  static Optional<String> find(BuildTool tool, Path directory) {
    var modules = new TreeSet<String>();
    var work = tool.workDirectory(directory, Baseline.ROOT);
    walk(work, Set.of(), record -> add(modules, work.relativize(record.getParent()), ":"));
    walk(
        directory,
        PASSED_BY,
        record -> {
          var module = record.resolveSibling("..").normalize().getParent(); // of …/target/mutastic
          if (module != null) {
            add(modules, directory.relativize(module), "/");
          }
        });
    return modules.stream()
        .filter(
            module -> Files.isRegularFile(tool.workDirectory(directory, module).resolve(RECORD)))
        .findFirst();
  }

  private static void add(Set<String> modules, Path relative, String separator) {
    if (!relative.toString().isEmpty()) {
      modules.add(":" + Main.slashed(relative).replace("/", separator));
    }
  }

  private static void walk(Path from, Set<String> passedBy, Consumer<Path> found) {
    if (!Files.isDirectory(from)) {
      return;
    }
    try {
      Files.walkFileTree(
          from,
          EnumSet.noneOf(java.nio.file.FileVisitOption.class),
          DEEPEST,
          new Records(from, passedBy, found));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /// Gives each run record under `from` to `found`, past hidden directories and `passedBy`.
  private static final class Records extends SimpleFileVisitor<Path> {
    private final Path from;
    private final Set<String> passedBy;
    private final Consumer<Path> found;

    Records(Path from, Set<String> passedBy, Consumer<Path> found) {
      this.from = from;
      this.passedBy = passedBy;
      this.found = found;
    }

    @Override
    public FileVisitResult preVisitDirectory(Path each, BasicFileAttributes attributes) {
      var name = String.valueOf(each.getFileName());
      return !each.equals(from) && (name.startsWith(".") || passedBy.contains(name))
          ? FileVisitResult.SKIP_SUBTREE
          : FileVisitResult.CONTINUE;
    }

    @Override
    public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
      if (file.endsWith(RECORD)) {
        found.accept(file);
      }
      return FileVisitResult.CONTINUE;
    }

    @Override
    public FileVisitResult visitFileFailed(Path file, IOException e) {
      return FileVisitResult.CONTINUE; // one that can't be read has no module to offer
    }
  }
}
