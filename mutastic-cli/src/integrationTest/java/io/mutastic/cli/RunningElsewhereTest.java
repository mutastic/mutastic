package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// Commands copied from the output, and commands run in the wrong place: the commands name the
/// project they're for, and a run in the wrong place says what's wrong and what to run.
class RunningElsewhereTest {
  private static final Path SAMPLE = Path.of(System.getProperty("mutastic.samples"), "pricing");
  private static final String ID = "m855c8e3c";

  @TempDir Path work;

  @Test
  void theCommandsOfferedNameTheProject() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("pricing"));

    var run = Samples.mutastic("run", project.toString(), "--format=full", "--report=none");

    // The tests run from elsewhere, so the project is named by its full path.
    assertThat(run.out())
        .contains("done when  mutastic verify %s %s passes".formatted(ID, project))
        .contains("reproduce  mutastic run --only=%s %s".formatted(ID, project))
        .contains(
            (" hint: mutastic explain %1$s %2$s   (why no test catches it; then mutastic verify %1$s"
                    + " %2$s once one does)")
                .formatted(ID, project));
  }

  @Test
  void oneMutantByIdIsJudgedByItsFateNotTheScore() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("pricing"));

    var missed =
        Samples.mutastic(
            "run", "--only=" + ID, project.toString(), "--format=concise", "--report=none");
    // A report asked for by name isn't written by a run of some mutants, and a note says so.
    var jsonl =
        Samples.mutastic(
            "run", "--only=" + ID, project.toString(), "--format=jsonl", "--report=json");

    assertThat(missed.exit()).isEqualTo(Main.FAILED);
    assertThat(missed.out())
        .contains(
            " [MISSED] %s is still missed · done when mutastic verify %s %s passes"
                .formatted(ID, ID, project))
        .doesNotContain("Score", "threshold");
    assertThat(missed.err()).doesNotContain("note:");
    assertThat(jsonl.exit()).isEqualTo(Main.FAILED);
    assertThat(jsonl.out()).contains("\"passed\":false,\"only\":\"" + ID + "\"");
    assertThat(jsonl.out().lines()).allMatch(line -> line.startsWith("{"));
    assertThat(jsonl.err()).endsWith(Main.REPORTS_LEFT_OUT + "\n");
    assertThat(project.resolve("build/mutastic/mutation.json")).doesNotExist();
  }

  @Test
  void aBuildWhoseRootHasNoJavaNamesTheModulesThatDo() throws Exception {
    var build = work.resolve("multi");
    Samples.copy(SAMPLE, build.resolve("app"));
    Files.delete(build.resolve("app/settings.gradle.kts"));
    Files.move(build.resolve("app/gradlew"), build.resolve("gradlew"));
    Files.move(build.resolve("app/gradle"), build.resolve("gradle"));
    Files.writeString(
        build.resolve("settings.gradle.kts"),
        """
        plugins {
            id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
        }
        rootProject.name = "multi"
        include("app")
        """);

    var run = Samples.mutastic("run", "--only=" + ID, build.toString());

    assertThat(run.exit()).isEqualTo(Main.USAGE);
    assertThat(run.err())
        .contains(
            build + " is a build's root, with no Java code of its own.",
            "Its module with Java code is :app. To test it:",
            "  mutastic run %s :app".formatted(build));
  }

  @Test
  void aDirectoryThatIsNotABuildSaysSoAndIsLeftAlone() throws Exception {
    var empty = Files.createDirectories(work.resolve("not-a-build"));

    var run = Samples.mutastic("run", "--only=" + ID, empty.toString());

    assertThat(run.exit()).isEqualTo(Main.USAGE);
    assertThat(run.err())
        .contains(
            "there's no project in " + empty + " for mutastic to test.",
            "for settings.gradle(.kts), build.gradle(.kts) or pom.xml.",
            "  mutastic run --only=" + ID + " <project directory>\n");
    try (var files = Files.list(empty)) {
      assertThat(files).isEmpty(); // no build/mutastic left behind
    }
  }

  /// A directory that isn't there, as the Rust edition says it: one beside it with a close name;
  /// else the project it would be in; else a directory to name.
  @Test
  void aMissingDirectoryOffersWhatThereIsToTest() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("pricing"));
    var nowhere = Files.createDirectories(work.resolve("nowhere"));

    var close = Samples.mutastic("run", work.resolve("pricng").toString(), "--format=brief");
    var inside = Samples.mutastic("run", project.resolve("nosuch").toString());
    var outside = Samples.mutastic("run", nowhere.resolve("nosuch").toString());

    assertThat(close.exit()).isEqualTo(Main.USAGE);
    assertThat(close.err())
        .contains(
            "there's no directory %1$s/pricng.\nThere's a directory called %1$s/pricing. To test it:\n  mutastic run %1$s/pricing --format=brief\n"
                .formatted(work));
    assertThat(inside.err())
        .contains(
            "there's no directory %1$s/nosuch.\nThe package there is pricing, in %1$s. To test it:\n  mutastic run %1$s\n"
                .formatted(project));
    assertThat(outside.err())
        .contains(
            "there's no directory %s/nosuch.\nName a directory that holds a project:\n  mutastic run <project directory>\n"
                .formatted(nowhere));
  }
}
