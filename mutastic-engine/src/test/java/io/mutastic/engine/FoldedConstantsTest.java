package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.Policy;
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

  @Test
  void leavesOutAFileJavacCantParse(@TempDir Path folder) throws Exception {
    var file = folder.resolve("Broken.java");
    Files.writeString(file, "class Broken { int sum() { return 1 + ; } }");

    assertThat(FoldedConstants.counted(List.of(file), name -> true, Policy.NONE)).isEmpty();
  }
}
