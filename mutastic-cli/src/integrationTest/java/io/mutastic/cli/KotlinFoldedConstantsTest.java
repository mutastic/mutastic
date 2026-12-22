package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// kotlinc works out a constant expression as it compiles, as javac does, so the class file has
/// `60000` where the source has `60 * 1000`, and no `*` to change: the run counts the mutants it
/// would have had, names the functions they're in and keeps them out of the score (decision 82).
/// The `kotlin-folded` sample's `Timeouts` has three such `*` in `forConnection()` and one in
/// `week()`, beside `backoff()`'s `attempts * 1000`, which is mutated. Before, the run said nothing
/// of them.
class KotlinFoldedConstantsTest {
  private static final Path SAMPLE =
      Path.of(System.getProperty("mutastic.samples"), "kotlin-folded");

  private static final String LINE =
      "not mutated: constant (4), in `Timeouts.forConnection()` (3), `Timeouts.week()` (1);"
          + " kotlinc works out a constant expression when the class compiles, so the class file"
          + " has no operator to change";

  @TempDir Path work;

  @Test
  void theSummarysLeftOutRowNamesWhatKotlincWorkedOut() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("human"));
    var run = Samples.mutastic("run", project.toString());

    assertThat(run.out()).as(run.err()).contains("  Left out  " + LINE + "\n");
    assertThat(run.out()).contains("100.0%");
  }

  @Test
  void theAgentFormatSaysItInsideTheFence() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("agent"));
    var run = Samples.mutastic("run", project.toString(), "--format=agent");

    assertThat(run.out())
        .as(run.err())
        .containsPattern(
            "<<mutastic-data (?<token>\\w+)>> [^\\n]*\\n\\n\\Q"
                + LINE
                + "\\E\\n<<end mutastic-data \\k<token>>>\\n");
  }

  @Test
  void runFinishedCountsThemByFunction() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("events"));
    var run = Samples.mutastic("run", project.toString(), "--format=jsonl");
    var finished = run.out().lines().filter(line -> line.contains("run-finished")).findFirst();

    assertThat(finished)
        .as(run.err())
        .hasValueSatisfying(line ->
            assertThat(line)
                .contains(
                    "\"notMutated\":{\"const\":4,\"constIn\":["
                        + "{\"item\":\"Timeouts.forConnection()\",\"mutants\":3},"
                        + "{\"item\":\"Timeouts.week()\",\"mutants\":1}]}")
                .contains("\"mutants\":6"));
  }

  @Test
  void mutantsSaysItAfterItsCount() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("mutants"));
    var listed = Samples.mutastic("mutants", project.toString());

    assertThat(listed.out()).as(listed.err()).endsWith("6 mutants\n" + LINE + "\n");
  }
}
