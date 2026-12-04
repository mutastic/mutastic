package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// A project's classes have a code source in the worker, as in the build's test JVM: the
/// `code-source` sample finds its home from `Shelf.class.getProtectionDomain().getCodeSource()`.
/// The worker defined the project's classes with none, so that test failed in the coverage pass
/// only, and the run stopped; proptastic's own tests failed 47 ways for it.
class CodeSourceTest {
  private static final Path SAMPLE = Path.of(System.getProperty("mutastic.samples"), "code-source");

  @TempDir Path work;

  @Test
  void aProjectsClassesHaveTheirCodeSource() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("code-source"));
    var run = Samples.mutastic("run", project.toString(), "--threshold=0", "--format=jsonl");
    assertThat(run.out()).as(run.err()).contains("\"reason\":\"run-finished\"");
    assertThat(run.out())
        .contains("\"status\":\"Killed\"")
        .doesNotContain("\"reason\":\"run-failed\"");
  }
}
