package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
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

  /// The mutants only that test reached run again without it and come back not covered, but no test
  /// is missing: each names the test, says why, and has a card that sends the reader to it
  /// (decision 80). `Outbox.send`'s `forget(message)` removed is one it caught.
  @Test
  void aMutantOnlyThatTestReachedNamesIt() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("left-files"));
    var run = Samples.mutastic("run", project.toString(), "--threshold=0", "--format=jsonl");
    var revised =
        run.out().lines().filter(line -> line.contains("\"id\":\"" + FORGET + "\"")).toList();

    assertThat(revised).as(run.err()).hasSize(2);
    assertThat(revised.getLast())
        .contains("\"reason\":\"mutant-revised\"", "\"status\":\"NoCoverage\"")
        .contains("\"statusReason\":\"covered only by a test that fails with no mutant in\"")
        .contains("\"coveredOnlyBy\":[\"" + TEST + "\"]")
        .contains(
            "\"rendered\":\"not covered %s: covered only by a test that fails with no mutant in"
                .formatted(FORGET))
        .contains(
            "   covered by: OutboxTest#aSentMessageIsNotLeftUnsent, which fails with no mutant in,"
                + " so its catch didn't count");
    assertThat(Files.readString(project.resolve("build/mutastic/mutation.json")))
        .contains("\"statusReason\":\"covered only by a test that fails with no mutant in\"")
        .doesNotContain("no test reaches this line");

    var agent =
        Samples.mutastic(
            "run", Samples.copy(SAMPLE, work.resolve("agent")).toString(), "--format=agent");
    assertThat(agent.out())
        .contains(
            "no test reaches these lines, or only a test that fails with no mutant in does",
            "  only OutboxTest#aSentMessageIsNotLeftUnsent reached it, and it fails with no mutant"
                + " in: it was left out");
  }

  private static final String TEST = "com.example.outbox.OutboxTest#aSentMessageIsNotLeftUnsent";

  /// `forget(message)` in `Outbox.send`, removed: the test catches it.
  private static final String FORGET = "mf7315252";
}
