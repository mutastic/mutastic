package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// What a Gradle test task depends on is built before mutastic runs the tests: the
/// `generated-input` sample's tests read a file `writeRates` writes, a task its test task depends
/// on, as proptastic's read the TLC jar `fetchTlaTools` fetches. mutastic built only the test
/// classes, so on a fresh checkout the tests failed in its coverage pass and nowhere else.
class TestTaskDependenciesTest {
  private static final Path SAMPLE =
      Path.of(System.getProperty("mutastic.samples"), "generated-input");

  @TempDir Path work;

  @Test
  void whatTheTestTaskDependsOnIsBuilt() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("generated-input"));
    assertThat(project.resolve("build/rates.txt")).doesNotExist();
    var run = Samples.mutastic("run", project.toString(), "--threshold=0", "--format=jsonl");
    assertThat(run.out()).as(run.err()).contains("\"reason\":\"run-finished\"");
    assertThat(Files.exists(project.resolve("build/rates.txt"))).isTrue();
  }
}
