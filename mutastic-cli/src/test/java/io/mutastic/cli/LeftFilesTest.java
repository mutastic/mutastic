package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// A test that fails on its own after the mutants only for what earlier runs left in the working
/// directory passes in a clean copy of it, so it doesn't fail the run (decision 79). The
/// `left-files` sample's test starts from `outbox.txt`, which a mutant that keeps a sent message
/// leaves behind for good, as a mutated run left a flow unfinished in persistasaurus's SQLite
/// execution log: the run exited 3, the test said to fail on its own.
class LeftFilesTest {
  private static final Path SAMPLE = Path.of(System.getProperty("mutastic.samples"), "left-files");

  @TempDir Path work;

  @Test
  void aTestThatFailsOnlyForLeftFilesDoesntFailTheRun() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("left-files"));
    var run = Samples.mutastic("run", project.toString(), "--threshold=0", "--format=jsonl");
    assertThat(run.out()).as(run.err()).contains("\"reason\":\"run-finished\"");
    var finished = run.out().lines().filter(line -> line.contains("run-finished")).findFirst();
    assertThat(finished)
        .hasValueSatisfying(
            line ->
                assertThat(line)
                    .contains("\"leftFiles\":[{\"test\":\"com.example.outbox.OutboxTest#")
                    .contains("\"files\":[\"outbox.txt\"]")
                    .contains("\"passed\":true")
                    .doesNotContain("fails-alone"));
    assertThat(run.exit()).isZero();
  }
}
