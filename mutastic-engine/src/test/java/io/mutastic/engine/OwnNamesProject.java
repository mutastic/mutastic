package io.mutastic.engine;

import io.mutastic.api.Project;
import io.mutastic.api.TestSelection;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/// A project whose code is in `demo` and whose tests are there too, so they run as renamed copies,
/// compiled and written where a build leaves its classes. `PrintsTest` refers to the test class
/// `Helper`; `Point`, a test class another package's test refers to, runs by its own name from the
/// start; and `DrawsTest` hands the code `Shape.class`.
final class OwnNamesProject {
  private static final List<Javac.Source> CODE =
      List.of(
          new Javac.Source(
              "demo.Code",
              "package demo; public class Code { public static int sides() { return 3; } }"));

  /// Code that reads a class's name, as a printer of values does.
  private static final List<Javac.Source> NAMING =
      List.of(
          new Javac.Source(
              "demo.Names",
              "package demo; public class Names { public static String of(Object value) {"
                  + " return value.getClass().getName(); } }"));

  private static final List<Javac.Source> MORE_CODE =
      List.of(new Javac.Source("demo.Plain", "package demo; public class Plain {}"));

  private static final List<Javac.Source> TESTS =
      List.of(
          new Javac.Source(
              "demo.PrintsTest",
              "package demo; class PrintsTest { static class Empty {} Object helper() {"
                  + " return new Helper(); } }"),
          new Javac.Source("demo.Helper", "package demo; class Helper {}"),
          new Javac.Source("demo.OtherTest", "package demo; class OtherTest {}"),
          new Javac.Source("demo.Point", "package demo; public class Point { public int x; }"),
          new Javac.Source(
              "demo.args.UsesPoint", "package demo.args; class UsesPoint { demo.Point point; }"),
          new Javac.Source("demo.Shape", "package demo; class Shape {}"),
          new Javac.Source(
              "demo.DrawsTest",
              "package demo; class DrawsTest { Object drawn() { return Shape.class; } }"));

  private OwnNamesProject() {}

  /// The project, its classes written under `root`.
  static Project in(Path root) throws IOException {
    return in(root, false);
  }

  /// The same, with code that reads a class's name if `naming`: in the first of its two directories
  /// of classes, so the second's plain class is read after it.
  static Project in(Path root, boolean naming) throws IOException {
    var classes = root.resolve("classes");
    var moreClasses = root.resolve("more-classes");
    var testClasses = root.resolve("test-classes");
    write(classes, Javac.compile(naming ? NAMING : CODE, List.of(), "-g"));
    write(moreClasses, Javac.compile(MORE_CODE, List.of(), "-g"));
    write(testClasses, Javac.compile(TESTS, CODE, "-g"));
    return new Project(
        "app",
        Path.of("java"),
        List.of(),
        root,
        List.of(classes, moreClasses),
        List.of(),
        List.of(testClasses),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        TestSelection.ALL,
        Map.of());
  }

  private static void write(Path root, Map<String, byte[]> classes) throws IOException {
    for (var each : classes.entrySet()) {
      var file = root.resolve(each.getKey().replace('.', '/') + ".class");
      Files.createDirectories(file.getParent());
      Files.write(file, each.getValue());
    }
  }
}
