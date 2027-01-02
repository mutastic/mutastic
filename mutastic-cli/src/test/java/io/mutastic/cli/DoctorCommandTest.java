package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.cli.Checkup.Check;
import io.mutastic.cli.Checkup.Found;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.LongStream;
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
    assertThat(checkup.waiting()).isEqualTo(DoctorCommand.OF_A_RUN);
    assertThat(checkup.waitingFor()).isEqualTo("a run");
    assertThat(checkup.fine()).isEqualTo(5);
    assertThat(checkup.passes()).isTrue();
  }

  @Test
  void aRunAtItsThresholdIsFine() throws IOException {
    run(80, new File("Fees.java", 80, 20, 0));

    var checkup = checkup();

    assertThat(ids(checkup)).isEmpty();
    assertThat(checkup.fine()).isEqualTo(11);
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

  /// What doctor says to do about a run's 30 untested mutants in 40, held to `threshold`.
  private String firstToTest(int threshold, String... functions) throws IOException {
    run(threshold, new File("src/Stock.java", 10, 0, 30));
    var mutants = new java.util.ArrayList<>(java.util.Collections.nCopies(10, status("Killed")));
    int left = 30;
    for (var function : functions) {
      var parts = function.split(" ", -1); // its mutants, line and name
      int count = Integer.parseInt(parts[0]);
      left -= count;
      mutants.addAll(
          java.util.Collections.nCopies(
              count,
              """
              {"status":"NoCoverage","location":{"start":{"line":%s}},"mutastic":{"method":"%s"}}\
              """
                  .formatted(parts[1], parts[2])));
    }
    mutants.addAll(java.util.Collections.nCopies(left, status("NoCoverage")));
    write(
        "build/mutastic/mutation.json",
        "{\"files\":{\"src/Stock.java\":{\"mutants\":[%s]}},\"mutastic\":{\"threshold\":%d}}"
            .formatted(String.join(",", mutants), threshold));
    return only(checkup(), Check.UNTESTED_CODE).fix().map(Checkup.Fix::why).orElse("");
  }

  @Test
  void codeNoTestReachesSaysWhereToStart() throws IOException {
    var boxes = "12 10 Stock.boxes()";
    var reorder = "7 5 Stock.reorder()";
    var item = "7 14 Stock.item()";
    var worth = "4 27 Stock.worth()";

    assertThat(firstToTest(50, worth, item, reorder, boxes))
        .isEqualTo(
            "start with Stock.boxes() at src/Stock.java:10: catching its changes reaches the"
                + " threshold of 50");
    assertThat(firstToTest(70, worth, item, reorder, boxes))
        .isEqualTo(
            "start with Stock.boxes() at src/Stock.java:10, then Stock.reorder() at"
                + " src/Stock.java:5: catching their changes reaches the threshold of 70");
    assertThat(firstToTest(95, worth, item, reorder, boxes))
        .isEqualTo(
            "start with Stock.boxes() at src/Stock.java:10, then Stock.reorder() at"
                + " src/Stock.java:5 and Stock.item() at src/Stock.java:14: 26 of the 30 are"
                + " there");
    assertThat(firstToTest(95)).as("a report that names no function").isEmpty();
  }

  @Test
  void lessThanATenthOfWhatWasntCaughtIsNotWhy() throws IOException {
    run(80, new File("A.java", 1, 91, 9));
    assertThat(ids(checkup())).containsExactly("weak-tests");

    run(80, new File("A.java", 1, 90, 10));
    assertThat(ids(checkup())).containsExactly("weak-tests", "untested-code");
  }

  @Test
  void aFewTestsThatTakeMostOfTheTimeAreNamed() throws IOException {
    run(80, new File("Fees.java", 10, 0, 0));
    var tests = suite(36, 50, 4, 4_000);
    tests[37] = 9_000;
    tests[39] = 3_000;

    var slow = slow(tests).orElseThrow();

    assertThat(slow.says()).isEqualTo("4 of 40 tests take 91% of the test time, 20.0s of 21.8s");
    assertThat(slow.slow().tests())
        .extracting(Checkup.SlowTest::test)
        .containsExactly(
            "com.example.T#t37()",
            "com.example.T#t36()",
            "com.example.T#t38()",
            "com.example.T#t39()");
    assertThat(slow.slow().all()).isEqualTo(Duration.ofMillis(21_800));
    assertThat(slow.open().orElseThrow()).endsWith("/guides/troubleshooting/#a-few-slow-tests");
    assertThat(slow.fix().orElseThrow().command()).isEmpty();
  }

  @Test
  void aTestIsSlowBesideTheOthersAndOnlyWhereItMatters() throws IOException {
    run(80, new File("Fees.java", 10, 0, 0));

    assertThat(slow(9_800, 100, 100).orElseThrow().says())
        .isEqualTo("1 of 3 tests takes 98% of the test time, 9.8s of 10.0s");
    assertThat(slow(9_799, 100, 100)).as("under ten seconds in all").isEmpty();
    assertThat(slow(9_000, 9_000, 9_000)).as("all alike").isEmpty();
    assertThat(slow(10_000, 1_000, 1_000)).as("ten times the rest").isPresent();
    assertThat(slow(10_000, 1_001, 1_001)).as("not ten times").isEmpty();
    assertThat(slow(suite(120, 100, 12, 1_000))).as("half the time").isPresent();
    assertThat(slow(suite(120, 100, 11, 1_000))).as("less than half").isEmpty();
    assertThat(slow(suite(120, 1, 12, 999))).as("under a second each").isEmpty();
    assertThat(slow()).isEmpty();
  }

  @ParameterizedTest
  @CsvSource({
    "600, 10m, every night",
    "3599, 59m, every night",
    "3600, 1h00m, once a week or before a release",
    "11430, 3h10m, once a week or before a release"
  })
  void aFullRunTooLongForEachChangeHasAPlaceToGo(long seconds, String took, String full)
      throws IOException {
    run(80, new File("Fees.java", 10, 0, 0));
    timed("build/mutastic", Duration.ofSeconds(599));
    assertThat(ids(checkup())).isEmpty();
    timed("build/mutastic", Duration.ofSeconds(seconds));

    var run = only(checkup(), Check.LONG_RUN);

    assertThat(run.says())
        .isEqualTo("The last full run took " + took + ", too long for every pull request");
    assertThat(run.fix().orElseThrow().command()).startsWith("mutastic run --since=origin/trunk ");
    assertThat(run.fix().orElseThrow().why()).isEqualTo("on pull requests; the full run " + full);
  }

  /// Every mutant a slow test reaches runs it again, so in a long run a few seconds of tests
  /// matter.
  @Test
  void aLongRunSaysWhichTestsAreSlowOrThatNoneIs() throws IOException {
    run(80, new File("Fees.java", 10, 0, 0));
    timed("build/mutastic", Duration.ofMinutes(12), 2_000, 2_000, 10, 10, 10);
    assertThat(ids(checkup())).containsExactly("slow-tests", "long-run");
    assertThat(only(checkup(), Check.LONG_RUN).detail()).isEmpty();
    timed("build/mutastic", Duration.ofMinutes(9), 2_000, 2_000, 10, 10, 10);
    assertThat(ids(checkup())).isEmpty();

    timed("build/mutastic", Duration.ofMinutes(12), 4_000, 3_500, 3_000);
    assertThat(only(checkup(), Check.LONG_RUN).detail())
        .containsExactly("no few tests are slow: all 3 take 10.5s, the longest 4.0s");
    timed("build/mutastic", Duration.ofMinutes(12), 700);
    assertThat(only(checkup(), Check.LONG_RUN).detail())
        .containsExactly("no test is slow: its only one takes 700ms");
  }

  /// A mutastic before 1.7.0 kept no times: what goes by them waits, and the rest is said.
  @Test
  void aRunThatKeptNoTimesLeavesWhatNeedsThemWaiting() throws IOException {
    run(80, new File("Fees.java", 10, 0, 0));
    Files.delete(project.resolve("build/mutastic/run-times.tsv"));

    var checkup = checkup();

    assertThat(checkup.waiting()).containsExactly(Check.SLOW_TESTS, Check.LONG_RUN);
    assertThat(checkup.waitingFor()).isEqualTo("a run");
    assertThat(checkup.fine()).isEqualTo(9);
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

    assertThat(checkup().waiting())
        .containsExactly(
            Check.UNTESTED_CODE, Check.SLOW_TESTS, Check.LONG_RUN, Check.BASELINE_CAUGHT);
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

    var checkup =
        new DoctorCommand(project, ":app", BuildTools.of(project), "origin/main", "1.7.0")
            .checkup();

    assertThat(ids(checkup)).containsExactly("config-unreadable", "weak-tests");
    assertThat(only(checkup, Check.WEAK_TESTS).fix().orElseThrow().command()).endsWith(" :app");
  }

  private Checkup checkup() {
    return new DoctorCommand(project, ":", BuildTools.of(project), "origin/trunk", "1.7.0")
        .checkup();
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
    timed(work, Duration.ofMinutes(1));
  }

  /// The times of the run [#run] records: how long it took, and each of its tests, in milliseconds.
  private void timed(String work, Duration took, long... tests) throws IOException {
    var times = new StringBuilder("operators\to\ncode\tc\ntook\t%d\n".formatted(took.toMillis()));
    for (int at = 0; at < tests.length; at++) {
      times.append("test\t%d\tcom.example.T#t%d()\n".formatted(tests[at], at));
    }
    write(work + "/run-times.tsv", times.toString());
  }

  /// What a run of tests that take `tests` milliseconds is said to be slow for.
  private Optional<Found> slow(long... tests) throws IOException {
    timed("build/mutastic", Duration.ofMinutes(1), tests);
    return checkup().found().stream()
        .filter(found -> found.check() == Check.SLOW_TESTS)
        .findFirst();
  }

  /// `quick` tests of `quickTime` ms, then `slow` of `slowTime`.
  private static long[] suite(int quick, long quickTime, int slow, long slowTime) {
    return LongStream.concat(
            LongStream.generate(() -> quickTime).limit(quick),
            LongStream.generate(() -> slowTime).limit(slow))
        .toArray();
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
