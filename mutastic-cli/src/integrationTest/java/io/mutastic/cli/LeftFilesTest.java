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
        .contains("\"statusReason\":\"covered only by a test that fails without the mutant\"")
        .contains("\"coveredOnlyBy\":[\"" + TEST + "\"]")
        .contains(
            "\"rendered\":\"not covered %s: covered only by a test that fails without the mutant"
                .formatted(FORGET))
        .contains(
            "   covered by: OutboxTest#aSentMessageIsNotLeftUnsent; it fails even without the"
                + " mutant, so nothing could catch the change");
    assertThat(Files.readString(project.resolve("build/mutastic/mutation.json")))
        .contains("\"statusReason\":\"covered only by a test that fails without the mutant\"")
        .doesNotContain("no test reaches this line");

    var agent =
        Samples.mutastic(
            "run", Samples.copy(SAMPLE, work.resolve("agent")).toString(), "--format=agent");
    assertThat(agent.out())
        .containsPattern(
            "\\n\\d+\\. not covered "
                + FORGET
                + ": covered only by a test that fails without the mutant\\n")
        .contains(
            "   fix: make OutboxTest#aSentMessageIsNotLeftUnsent pass on its own, with no mutant in,"
                + " or propose leaving it out under `exclude-tests:` in mutastic.yaml with its"
                + " reason, for the person to decide; then run the mutant again\n")
        .doesNotContain("or only a test that fails", "or propose: mutastic ignore " + FORGET);

    var human = Samples.mutastic("run", Samples.copy(SAMPLE, work.resolve("human")).toString());
    assertThat(human.out())
        .contains(
            " Not covered (only tests that fail without the mutant reach these)\n",
            "covered only by a test that fails without the mutant · " + FORGET,
            "= note: OutboxTest#aSentMessageIsNotLeftUnsent fails even without the mutant, so"
                + " nothing could catch the change",
            "= help: make OutboxTest#aSentMessageIsNotLeftUnsent pass on its own, with no mutant"
                + " in, or leave it out under exclude-tests: in mutastic.yaml with its reason; then"
                + " run the mutant again");
  }

  private static final String TEST = "com.example.outbox.OutboxTest#aSentMessageIsNotLeftUnsent";

  /// `forget(message)` in `Outbox.send`, removed: the test catches it.
  private static final String FORGET = "mf7315252";
}
