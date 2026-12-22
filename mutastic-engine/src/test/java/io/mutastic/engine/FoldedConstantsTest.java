package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.FoldedConstant;
import io.mutastic.api.Policy;
import io.mutastic.api.Project;
import io.mutastic.api.TestSelection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FoldedConstantsTest {
  private static final Path LIMITS =
      Path.of("src/test/resources/folded/com/example/folded/Limits.java");

  /// Each method's or lambda's constant expressions, by the default operators: `60 * 60 * 24`'s two
  /// `*`, a `case` label, an interface's constant, a local one and an anonymous class's. The
  /// constructor's and the fields' values aren't counted, as only methods and lambdas are mutated;
  /// nor `count + 1`, over a parameter, nor `Long.MAX_VALUE - 1`, from another file.
  @Test
  void countsWhatJavacWorksOutInMethodsAndLambdas() {
    var counted = FoldedConstants.counted(List.of(LIMITS), name -> true, Policy.NONE);

    assertThat(counted)
        .isEqualTo(
            Map.of(
                "Limits.secondsInADay()", 2,
                "Limits.bucket()", 1,
                "Limits.within()", 1,
                "Limits.TWICE", 1,
                "Limits.Inner.later()", 1,
                "new Limits()", 1,
                "Limits", 1,
                "Limits.Shapes.doubled()", 1,
                "Limits.Speed.FAST", 1));
  }

  /// The run's operators say how many: under every one, each `*` has six mutants.
  @Test
  void countsByTheRunsOperators() {
    var counted =
        FoldedConstants.counted(
            List.of(LIMITS), name -> true, Policy.NONE.withOperators(List.of("all"), List.of()));

    assertThat(counted).containsEntry("Limits.secondsInADay()", 12).hasSize(9);
  }

  @Test
  void countsOnlyTheClassesItsAskedFor() {
    var counted =
        FoldedConstants.counted(
            List.of(LIMITS), name -> !name.equals("com.example.folded.Limits"), Policy.NONE);

    assertThat(counted).isEmpty();
  }

  /// A name the file also gives a parameter may be the parameter where it's used: not counted.
  @Test
  void leavesOutANameTheFileGivesAnythingElse(@TempDir Path folder) throws Exception {
    var file = folder.resolve("Shadow.java");
    Files.writeString(
        file,
        """
        class Shadow {
          static final int LIMIT = 4;
          int twice(int LIMIT) { return LIMIT * 2; }
          int sum() { return 1 + 2; }
        }
        """);

    var counted = FoldedConstants.counted(List.of(file), name -> true, Policy.NONE);

    assertThat(counted).isEqualTo(Map.of("Shadow.sum()", 1));
  }

  /// A local class is counted in the method it's in, as mutastic names it: its methods' code, not
  /// its constructor's or its fields' but in their lambdas, and an interface's abstract method has
  /// none.
  @Test
  void countsALocalClassInTheMethodItsIn(@TempDir Path folder) throws Exception {
    var file = folder.resolve("Outer.java");
    Files.writeString(
        file,
        """
        class Outer {
          void run() {
            class Local {
              int field = 1 + 2;
              java.util.function.IntSupplier later = () -> 3 * 4;
              Local() { int unused = 5 - 6; }
              int f() { return 7 / 8; }
            }
            interface Shape { int sides(); }
          }
        }
        """);

    var counted = FoldedConstants.counted(List.of(file), name -> true, Policy.NONE);

    assertThat(counted).isEqualTo(Map.of("Outer.run()", 2));
  }

  /// A file javac can't parse is left out whole, even what it could read of it; the others are
  /// counted.
  @Test
  void leavesOutAFileJavacCantParse(@TempDir Path folder) throws Exception {
    var broken = folder.resolve("Broken.java");
    Files.writeString(broken, "class Broken { int sum() { return 1 + 2; } int bad( { } }");
    var fine = folder.resolve("Fine.java");
    Files.writeString(fine, "class Fine { int sum() { return 1 + 2; } }");

    var counted = FoldedConstants.counted(List.of(broken, fine), name -> true, Policy.NONE);

    assertThat(counted).isEqualTo(Map.of("Fine.sum()", 1));
  }

  /// A project's Java sources, in the classes its build wrote to any of its class folders: a source
  /// with no class, a file that isn't Java and a source folder that isn't there are left out.
  @Test
  void readsAProjectsSourcesThatWereBuilt(@TempDir Path folder) throws Exception {
    var sources = folder.resolve("src");
    Files.createDirectories(sources.resolve("a"));
    Files.writeString(
        sources.resolve("a/Built.java"), "package a; class Built { int f() { return 1 + 2; } }");
    Files.writeString(
        sources.resolve("a/Unbuilt.java"),
        "package a; class Unbuilt { int f() { return 1 + 2; } }");
    Files.writeString(sources.resolve("a/notes.txt"), "1 + 2");
    Files.writeString(sources.resolve("Top.java"), "class Top { int f() { return 2 * 3; } };");
    var classes = folder.resolve("classes");
    Files.createDirectories(classes.resolve("a"));
    Files.writeString(classes.resolve("a/Built.class"), "");
    Files.writeString(classes.resolve("Top.class"), "");

    var project =
        project(
            List.of(sources, folder.resolve("missing")), List.of(folder.resolve("other"), classes));

    assertThat(FoldedConstants.in(project, Policy.NONE))
        .containsExactly(new FoldedConstant("Built.f()", 1), new FoldedConstant("Top.f()", 1));
    assertThat(
            FoldedConstants.in(
                project(List.of(folder.resolve("missing")), List.of(classes)), Policy.NONE))
        .isEmpty();
  }

  /// A Kotlin source is read too, in the class its file's functions are in, and its items say
  /// kotlinc worked them out; a Kotlin source with nothing built, or not UTF-8, is left out.
  @Test
  void readsAProjectsKotlinSources(@TempDir Path folder) throws Exception {
    var sources = folder.resolve("src");
    Files.createDirectories(sources.resolve("a"));
    Files.writeString(sources.resolve("a/Timeouts.kt"), "package a\nfun week() = 7 * 24\n");
    Files.writeString(sources.resolve("a/Unbuilt.kt"), "package a\nfun f() = 7 * 24\n");
    Files.write(sources.resolve("a/Latin.kt"), new byte[] {'/', '/', (byte) 0xE9});
    Files.writeString(
        sources.resolve("a/Built.java"), "package a; class Built { int f() { return 1 + 2; } }");
    var classes = folder.resolve("classes");
    Files.createDirectories(classes.resolve("a"));
    Files.writeString(classes.resolve("a/TimeoutsKt.class"), "");
    Files.writeString(classes.resolve("a/LatinKt.class"), "");
    Files.writeString(classes.resolve("a/Built.class"), "");

    var both = FoldedConstants.in(project(List.of(sources), List.of(classes)), Policy.NONE);
    Files.delete(sources.resolve("a/Built.java"));
    var kotlin = FoldedConstants.in(project(List.of(sources), List.of(classes)), Policy.NONE);

    assertThat(both)
        .containsExactly(
            new FoldedConstant("Built.f()", 1, FoldedConstant.Compiler.JAVAC),
            new FoldedConstant("TimeoutsKt.week()", 1, FoldedConstant.Compiler.KOTLINC));
    assertThat(kotlin)
        .containsExactly(
            new FoldedConstant("TimeoutsKt.week()", 1, FoldedConstant.Compiler.KOTLINC));
  }

  private static Project project(List<Path> sources, List<Path> classes) {
    return new Project(
        "folded",
        Path.of("java"),
        List.of(),
        Path.of("."),
        classes,
        List.of(),
        List.of(),
        List.of(),
        sources,
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        TestSelection.ALL,
        Map.of());
  }
}
