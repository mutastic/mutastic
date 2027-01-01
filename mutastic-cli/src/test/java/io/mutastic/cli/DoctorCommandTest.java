package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.cli.Checkup.Check;
import io.mutastic.cli.Checkup.Found;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/// What `mutastic doctor` finds (decision 87), from the files a project and its last run left: no
/// build is run to know it.
class DoctorCommandTest {
  @TempDir Path project;

  @BeforeEach
  void aGradleBuild() throws IOException {
    write("settings.gradle", "");
  }

  @Test
  void aProjectNeverRunSaysSoAndItsOtherChecksWait() {
    var checkup = checkup();

    assertThat(ids(checkup)).containsExactly("no-run");
    assertThat(checkup.waiting())
        .containsExactly(Check.WEAK_TESTS, Check.UNTESTED_CODE, Check.BASELINE_CAUGHT);
    assertThat(checkup.waitingFor()).isEqualTo("a run");
    assertThat(checkup.fine()).isEqualTo(5);
    assertThat(checkup.passes()).isTrue();
  }

  @Test
  void aRunAtItsThresholdIsFine() throws IOException {
    run(80, new File("Fees.java", 80, 20, 0));

    var checkup = checkup();

    assertThat(ids(checkup)).isEmpty();
    assertThat(checkup.fine()).isEqualTo(9);
    assertThat(checkup.ranAt()).contains(Instant.parse("2026-12-30T16:04:11Z"));
  }

  @Test
  void aRunBelowItsThresholdNamesTheFilesItsTestsMiss() throws IOException {
    run(
        80,
        new File("src/A.java", 10, 5, 0),
        new File("src/B.java", 3, 9, 0),
        new File("src/C.java", 7, 0, 0));

    var weak = only(checkup(), Check.WEAK_TESTS);

    assertThat(weak.says())
        .isEqualTo("Your tests run this code but miss 14 of the 34 changes made to it");
    assertThat(weak.files())
        .extracting(file -> file.path())
        .containsExactly("src/B.java", "src/A.java");
    assertThat(weak.fix().orElseThrow().command()).startsWith("mutastic next");
  }

  @Test
  void theThresholdIsTheRunsOwn() throws IOException {
    run(60, new File("Fees.java", 70, 30, 0));

    assertThat(ids(checkup())).isEmpty();
  }

  @Test
  void codeNoTestReachesIsSaidApart() throws IOException {
    run(80, new File("src/A.java", 10, 5, 0), new File("src/CsvImport.java", 0, 0, 5));

    var checkup = checkup();

    assertThat(ids(checkup)).containsExactly("weak-tests", "untested-code");
    var untested = only(checkup, Check.UNTESTED_CODE);
    assertThat(untested.says()).isEqualTo("No test reaches 5 of the 20 changes made");
    assertThat(untested.files())
        .extracting(file -> file.path())
        .containsExactly("src/CsvImport.java");
  }

  @Test
  void lessThanATenthOfWhatWasntCaughtIsNotWhy() throws IOException {
    run(80, new File("A.java", 1, 91, 9));
    assertThat(ids(checkup())).containsExactly("weak-tests");

    run(80, new File("A.java", 1, 90, 10));
    assertThat(ids(checkup())).containsExactly("weak-tests", "untested-code");
  }

  /// `run --since` writes mutation.json over the whole run's, and keeps no record: the counts are
  /// still the record's, and no file is named from a report of some lines.
  @Test
  void aReportOfAnotherRunNamesNoFiles() throws IOException {
    run(80, new File("A.java", 1, 9, 0));
    write("build/mutastic/mutation.json", report(80, new File("B.java", 0, 1, 0)));

    var weak = only(checkup(), Check.WEAK_TESTS);

    assertThat(weak.says()).contains("miss 9 of the 10");
    assertThat(weak.files()).isEmpty();
  }

  @Test
  void aReportCutShortIsNoReport() throws IOException {
    run(80, new File("A.java", 1, 9, 0));
    write("build/mutastic/mutation.json", "{\"files\":{\"A.java\":");

    assertThat(only(checkup(), Check.WEAK_TESTS).files()).isEmpty();
  }

  @Test
  void aConfigurationThatDoesntReadIsBrokenAndTheRestIsStillChecked() throws IOException {
    write("mutastic.yaml", "operators:\n  - stronger\nexclude-test:\n");

    var checkup = checkup();

    assertThat(ids(checkup)).containsExactly("config-unreadable", "no-run");
    assertThat(checkup.passes()).isFalse();
    var config = only(checkup, Check.CONFIG_UNREADABLE);
    assertThat(config.place().orElseThrow()).hasToString(project.resolve("mutastic.yaml") + ":3");
    assertThat(config.detail())
        .containsExactly("exclude-test: isn't a section. There's one called exclude-tests:.");
  }

  @Test
  void anIgnoreWithNoReasonIsBroken() throws IOException {
    write(".mutastic/ignores.yaml", "ignores:\n  - id: m00000001\n");

    var records = only(checkup(), Check.RECORDS_UNREADABLE);

    assertThat(records.says()).isEqualTo(".mutastic/ignores.yaml doesn't read, so every run stops");
    assertThat(records.place().orElseThrow().line()).hasValue(2);
  }

  @Test
  void proposalsWaitForAPerson() throws IOException {
    write(
        ".mutastic/proposals.yaml",
        "proposals:\n  - id: m00000001\n    reason: 'a'\n  - id: m00000002\n    reason: 'b'\n");

    var waiting = only(checkup(), Check.PROPOSALS_WAITING);

    assertThat(waiting.says()).startsWith("2 proposed ignores wait");
    assertThat(waiting.fix().orElseThrow().person()).isTrue();
    assertThat(waiting.fix().orElseThrow().command())
        .startsWith("mutastic ignore --accept m00000001");
  }

  /// The file is anyone's to write: what isn't an id goes in no command.
  @Test
  void aProposalOfNoIdIsNotPutInACommand() throws IOException {
    write(".mutastic/proposals.yaml", "proposals:\n  - id: m1;reboot\n    reason: 'a'\n");

    assertThat(only(checkup(), Check.PROPOSALS_WAITING).fix().orElseThrow().command())
        .startsWith("mutastic ignore --accept <id> ");
  }

  @Test
  void aBaselineHoldingWhatsCaughtNowIsToPrune() throws IOException {
    run(10, new File("A.java", 2, 1, 0)); // m00000001 and 2 are caught, 3 is missed
    write(
        ".mutastic/baseline.yaml",
        "baseline:\n  - id: m00000002\n  - id: m00000003\n  - id: mffffffff\n");

    assertThat(only(checkup(), Check.BASELINE_CAUGHT).says())
        .isEqualTo("1 of the baseline's mutants is caught now");
  }

  @Test
  void anOlderVersionsNotesAreToReplace() throws IOException {
    write("AGENTS.md", "# Agents\n\n" + InitCommand.notes("1.5.0"));
    write("CLAUDE.md", "@AGENTS.md\n");

    var old = only(checkup(), Check.AGENT_NOTES_OLD);

    assertThat(old.says())
        .isEqualTo("AGENTS.md has mutastic 1.5.0's agent notes, and this is 1.7.0");
    assertThat(old.place().orElseThrow().line()).hasValue(3);
    assertThat(old.fix().orElseThrow().command()).startsWith("mutastic init --agents --write ");
  }

  @Test
  void bothFilesNotesAreNamedOnceEach() throws IOException {
    write("AGENTS.md", InitCommand.notes("1.5.0"));
    write("CLAUDE.md", InitCommand.notes("1.4.0"));

    assertThat(only(checkup(), Check.AGENT_NOTES_OLD).detail())
        .containsExactly(project.resolve("CLAUDE.md") + " has 1.4.0's");
  }

  @Test
  void thisVersionsNotesThatClaudeDoesntReadAreSaid() throws IOException {
    write("AGENTS.md", InitCommand.notes("1.7.0"));
    write("CLAUDE.md", "# Ours\n");

    assertThat(ids(checkup())).containsExactly("no-run", "agent-notes-unread");
  }

  @Test
  void aClaudeFileWithNoNotesAnywhereIsNoFinding() throws IOException {
    write("AGENTS.md", "# Ours\n");
    write("CLAUDE.md", "# Ours\n");

    assertThat(ids(checkup())).containsExactly("no-run");
  }

  @ParameterizedTest
  @CsvSource({
    "1.5.0, 1.7.0, true",
    "1.6.9, 1.10.0, true",
    "1.7.0, 1.7.1, true",
    "1.7.0, 1.7.0, false",
    "2.0.0, 1.9.0, false",
    "dev, 1.7.0, false",
    "1.5.0, dev, false",
    "1.5.0, 1.1.0-SNAPSHOT, false"
  })
  void onlyReleasesAreCompared(String one, String other, boolean older) {
    assertThat(DoctorCommand.olderThan(one, other)).isEqualTo(older);
  }

  @Test
  void aSkippedCheckIsLeftOutWithItsReason() throws IOException {
    write("mutastic.yaml", "doctor:\n  - skip: no-run\n    reason: CI runs it\n");

    var checkup = checkup();

    assertThat(ids(checkup)).isEmpty();
    assertThat(checkup.skipped()).containsExactly(new Checkup.Skipped("no-run", "CI runs it"));
    assertThat(checkup.fine()).isEqualTo(5);
  }

  @Test
  void aSkippedCheckThatWouldWaitDoesnt() throws IOException {
    write("mutastic.yaml", "doctor:\n  - skip: weak-tests\n    reason: later\n");

    assertThat(checkup().waiting()).containsExactly(Check.UNTESTED_CODE, Check.BASELINE_CAUGHT);
  }

  /// A build of modules keeps its runs by module: the build itself has none, and that's no finding
  /// where one of them has.
  @Test
  void aBuildWhoseModulesRanPointsAtOne() throws IOException {
    run("build/mutastic/app/core", 80, new File("A.java", 1, 0, 0));

    var checkup = checkup();

    assertThat(ids(checkup)).isEmpty();
    assertThat(checkup.waitingFor())
        .startsWith("a module: mutastic doctor ")
        .endsWith(" :app:core");
  }

  @Test
  void aMavenModulesRunIsFoundInItsOwnDirectory() throws IOException {
    Files.delete(project.resolve("settings.gradle"));
    write("pom.xml", "<project/>");
    run("services/api/target/mutastic", 80, new File("A.java", 1, 0, 0));

    assertThat(checkup().waitingFor()).endsWith(" :services/api");
  }

  @Test
  void aModuleIsReadByItself() throws IOException {
    run("build/mutastic/app", 80, new File("A.java", 1, 9, 0));
    write("app/mutastic.yaml", "nonsense\n");

    var checkup = new DoctorCommand(project, ":app", BuildTools.of(project), "1.7.0").checkup();

    assertThat(ids(checkup)).containsExactly("config-unreadable", "weak-tests");
    assertThat(only(checkup, Check.WEAK_TESTS).fix().orElseThrow().command()).endsWith(" :app");
  }

  private Checkup checkup() {
    return new DoctorCommand(project, ":", BuildTools.of(project), "1.7.0").checkup();
  }

  private static List<String> ids(Checkup checkup) {
    return checkup.found().stream().map(found -> found.check().id()).toList();
  }

  private static Found only(Checkup checkup, Check check) {
    return checkup.found().stream()
        .filter(found -> found.check() == check)
        .findFirst()
        .orElseThrow(() -> new AssertionError(check.id() + " isn't in " + ids(checkup)));
  }

  /// A file of a run: how many of its mutants were caught, missed and not covered.
  private record File(String path, int caught, int missed, int notCovered) {}

  /// The record and the report a run of `files` leaves.
  private void run(int threshold, File... files) throws IOException {
    run("build/mutastic", threshold, files);
  }

  private void run(String work, int threshold, File... files) throws IOException {
    var record = new StringBuilder("project\tp\noperators\to\ncode\tc\ntool\tt\nscore\t-\n");
    int id = 0;
    for (var file : files) {
      for (int at = 0; at < file.caught(); at++) {
        record.append("m%08x\tCAUGHT\t-\n".formatted(++id));
      }
      for (int at = 0; at < file.missed(); at++) {
        record.append("m%08x\tMISSED\t-\n".formatted(++id));
      }
      for (int at = 0; at < file.notCovered(); at++) {
        record.append("m%08x\tNOT_COVERED\t-\n".formatted(++id));
      }
    }
    write(work + "/last-run.tsv", record.toString());
    write(work + "/mutation.json", report(threshold, files));
  }

  private static String report(int threshold, File... files) {
    var entries =
        java.util.Arrays.stream(files)
            .map(file -> {
              var mutants = new java.util.ArrayList<String>();
              mutants.addAll(java.util.Collections.nCopies(file.caught(), status("Killed")));
              mutants.addAll(java.util.Collections.nCopies(file.missed(), status("Survived")));
              mutants.addAll(
                  java.util.Collections.nCopies(file.notCovered(), status("NoCoverage")));
              return "\"%s\":{\"mutants\":[%s]}".formatted(file.path(), String.join(",", mutants));
            })
            .toList();
    return "{\"files\":{%s},\"mutastic\":{\"threshold\":%d,\"startedAt\":\"2026-12-30T16:04:11Z\"}}"
        .formatted(String.join(",", entries), threshold);
  }

  private static String status(String status) {
    return "{\"status\":\"%s\"}".formatted(status);
  }

  private void write(String file, String text) throws IOException {
    var path = project.resolve(file);
    Files.createDirectories(path.getParent());
    Files.writeString(path, text);
  }
}
