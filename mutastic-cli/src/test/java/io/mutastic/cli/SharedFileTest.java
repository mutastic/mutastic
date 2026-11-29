package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// `samples/shared-file`: each test deletes `journal.txt` in the working directory, which every
/// worker shares, and writes it again, as persistasaurus does with its SQLite execution log.
/// Workers side by side deleted each other's file, so tests failed for the clash and two mutants no
/// test catches read as caught: 100% with four workers, and no flaky test named. The run now sees
/// the file the coverage pass wrote and runs the mutants on one worker, saying so (decision 37).
class SharedFileTest {
  private static final Path SAMPLE = Path.of(System.getProperty("mutastic.samples"), "shared-file");

  @TempDir Path work;

  @Test
  void testsThatWriteInTheWorkingDirectoryRunOneAtATime() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("shared-file"));

    var run =
        Samples.mutastic(
            "run", project.toString(), "--workers=4", "--report=none", "--threshold=0");

    assertThat(run.err())
        .as(run.out())
        .contains(
            "note      tests write journal.txt in the working directory, so mutants ran one at a"
                + " time");
    assertThat(run.out())
        .contains("     Score  83.3%")
        .contains("✗ 2 missed")
        .contains(" · 1 worker");
  }

  /// A run whose tests write nothing there runs its workers side by side, with no note.
  @Test
  void testsThatWriteNothingThereRunSideBySide() throws Exception {
    var project =
        Samples.copy(Path.of(System.getProperty("mutastic.samples"), "pricing"), work.resolve("p"));

    var run = Samples.mutastic("run", project.toString(), "--workers=4", "--report=none");

    assertThat(run.err()).doesNotContain("in the working directory");
    assertThat(run.out()).contains(" · 4 workers");
  }
}
