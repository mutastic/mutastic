package io.mutastic.report;

import static io.mutastic.report.AgentTextTest.boundary;
import static io.mutastic.report.AgentTextTest.report;
import static io.mutastic.report.AgentTextTest.result;
import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.BuiltIn;
import io.mutastic.api.ChangedLines;
import io.mutastic.api.Comparison;
import io.mutastic.api.FlakyTest;
import io.mutastic.api.Ignore;
import io.mutastic.api.LikelyFlaky;
import io.mutastic.api.Mutant;
import io.mutastic.api.MutantResult;
import io.mutastic.api.Report;
import io.mutastic.api.Status;
import io.mutastic.api.WatchedTest;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JsonEventsTest {
  @TempDir Path project;

  private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
  private JsonEvents events;

  @BeforeEach
  void source() throws Exception {
    var file = project.resolve("src/main/java/com/example/Pricing.java");
    Files.createDirectories(file.getParent());
    Files.writeString(
        file,
        """
        package com.example;

        public class Pricing {
          public int discount(int total) {
            if (total >= 100) {
              return total / 10;
            }
            return 0;
          }
        }
        """);
    events =
        new JsonEvents(
            new PrintStream(bytes, true, StandardCharsets.UTF_8),
            new SourceView(project, List.of(project.resolve("src/main/java"))),
            80);
  }

  /// Every event a test here writes is one the published schema describes, field for field.
  @AfterEach
  void everyEventIsInTheSchema() {
    Schemas.checkEvents(bytes.toString(StandardCharsets.UTF_8));
  }

  /// `run-finished` has `noTestReached` only for a run whose tests reached none of its mutants.
  @Test
  void aRunWhoseTestsReachedNoneOfItsMutantsIsFlagged() {
    events.runFinished(
        report(
            List.of(
                result(boundary(0), Status.NOT_COVERED), result(boundary(1), Status.NOT_COVERED)),
            List.of(),
            List.of()));
    assertThat(bytes.toString(StandardCharsets.UTF_8)).contains("\"noTestReached\":true");
    bytes.reset();
    events.runFinished(report(List.of(result(boundary(0), Status.CAUGHT)), List.of(), List.of()));
    assertThat(bytes.toString(StandardCharsets.UTF_8)).doesNotContain("noTestReached");
  }

  /// `run-finished`'s `notMutated` counts what javac worked out, by item in order of name, and is
  /// there only when there's something (decision 82).
  @Test
  void runFinishedCountsWhatJavacWorkedOut() {
    var report = report(List.of(result(boundary(0), Status.CAUGHT)), List.of(), List.of());

    events.runFinished(
        report.withFolded(
            List.of(
                new io.mutastic.api.FoldedConstant("Timeouts.week()", 3),
                new io.mutastic.api.FoldedConstant("Timeouts.day()", 1))));
    events.runFinished(report);

    var finished = bytes.toString(StandardCharsets.UTF_8).lines().toList();
    assertThat(finished.get(0))
        .contains(
            "\"notMutated\":{\"const\":4,\"constIn\":[{\"item\":\"Timeouts.day()\",\"mutants\":1},"
                + "{\"item\":\"Timeouts.week()\",\"mutants\":3}]}");
    assertThat(finished.get(1)).doesNotContain("notMutated");
  }

  /// With `--experimental=ghosts`, a run that found none has an empty list; one that didn't look,
  /// none at all.
  @Test
  void aGhostsRunThatFoundNoneListsNone() {
    var report = report(List.of(result(boundary(0), Status.MISSED)), List.of(), List.of());

    events.runFinished(HumanTextTest.withGhosts(report, Optional.of(List.of())));
    events.runFinished(report);

    var finished = bytes.toString(StandardCharsets.UTF_8).lines().toList();
    assertThat(finished.get(0)).contains("\"ghosts\":[]");
    assertThat(finished.get(1)).doesNotContain("\"ghosts\"");
  }

  /// A share's events read back are what it ran, result for result: `run --from-shards` makes the
  /// whole run's cards and report from them.
  @Test
  void aSharesEventsReadBackAsItsRun() throws Exception {
    var share = new JsonEvents.Share(2, 4, "0.6.0", "c0de");
    var caught =
        new MutantResult(
                boundary(0),
                Status.CAUGHT,
                List.of("com.example.PricingTest#a", "com.example.PricingTest#b"),
                Optional.of("com.example.PricingTest#b"),
                Optional.of("org.opentest4j.AssertionFailedError"),
                Optional.of("assertion"),
                2,
                Optional.of("com.example.PricingTest#a"),
                Map.of("total", List.of(50L, 250L)),
                Optional.empty(),
                Duration.ofMillis(7),
                Optional.of("com.example.PricingTest#c"),
                List.of("com.example.PricingTest#b"))
            .withCaughtByDisplayName(Optional.of("b pays\tless \\ \"quoted\""));
    var missed =
        result(boundary(1), Status.MISSED)
            .withSuggestion(
                Optional.of(
                    new io.mutastic.api.Suggestion(
                        "new Pricing().discount(100)",
                        List.of("total"),
                        List.of(100L),
                        List.of(new io.mutastic.api.Suggestion.Instance("Pricing", List.of(3L))),
                        "10",
                        "0",
                        Optional.of(
                            new io.mutastic.api.Suggestion.Named(
                                "FREE_FROM",
                                "FREE_FROM = 100",
                                Optional.empty(),
                                "FREE_FROM (Pricing.FREE_FROM = 100)")),
                        Optional.of("PricingTest#a"))));
    var uncovered = coveredOnlyBy(boundary(2), "com.example.PricingTest#c");
    var flaky =
        new FlakyTest("com.example.PricingTest#c", List.of("x.Y"), List.of(), List.of(), true);
    var report =
        new Report(
            "pricing",
            17,
            List.of(caught, missed, uncovered),
            2,
            List.of("com.example.PricingTest#c"),
            Duration.ofMillis(100),
            2,
            3,
            Duration.ofMillis(300),
            List.of(),
            Optional.empty(),
            List.of(),
            List.of(flaky));
    var shared =
        new JsonEvents(
            new PrintStream(bytes, true, StandardCharsets.UTF_8),
            new SourceView(project, List.of(project.resolve("src/main/java"))),
            0,
            Optional.of(share));
    shared.runStarted("pricing");
    report.results().forEach(shared::mutantFinished);
    shared.runFinished(report);
    var file = project.resolve("events.jsonl");
    Files.write(file, bytes.toByteArray());

    var read = ShareEvents.read(file);

    assertThat(read.share()).contains(share);
    assertThat(read.project()).isEqualTo("pricing");
    assertThat(read.finished()).isTrue();
    assertThat(read.partial()).isEmpty();
    assertThat(read.ids())
        .containsExactly(caught.mutant().id(), missed.mutant().id(), uncovered.mutant().id());
    assertThat(read.result(caught.mutant())).isEqualTo(caught);
    assertThat(read.result(missed.mutant())).isEqualTo(missed);
    assertThat(read.result(uncovered.mutant())).isEqualTo(uncovered);
    assertThat(read.status(missed.mutant().id())).isEqualTo(Status.MISSED);
    assertThat(List.of(read.jdk(), read.tests(), read.workers(), read.workersStarted()))
        .containsExactly(17, 2, 2, 3);
    assertThat(List.of(read.coverage(), read.took()))
        .containsExactly(Duration.ofMillis(100), Duration.ofMillis(300));
    assertThat(read.flaky()).containsExactly("com.example.PricingTest#c");
    assertThat(read.flakyEvidence()).containsExactly(flaky);
  }

  /// A catcher whose code gives it a display name has it as `caughtByDisplayName`, right after
  /// `caughtBy`, as the code gives it; one without has none (decision 83). `explain`'s last run has
  /// it too.
  @Test
  void aCatchersDisplayNameFollowsItsName() {
    events.mutantFinished(
        result(boundary(0), Status.CAUGHT)
            .withCaughtByDisplayName(Optional.of("big \"orders\" pay less")));
    events.mutantFinished(result(boundary(1), Status.CAUGHT));
    events.mutantExplained(
        boundary(0),
        Optional.of(
            new Explanation.LastRun(
                Status.CAUGHT, Optional.of("a.PricingTest#a"), Optional.of("big orders"))));

    var written = lines();
    assertThat(written.get(0))
        .contains(
            "\"caughtBy\":\"a.PricingTest#a\",\"caughtByDisplayName\":\"big \\\"orders\\\" pay"
                + " less\",");
    assertThat(written.get(1)).contains("\"caughtBy\"").doesNotContain("caughtByDisplayName");
    assertThat(written.get(2))
        .contains(
            "\"caughtBy\":\"a.PricingTest#a\",\"caughtByDisplayName\":\"big orders\","
                + "\"description\":\"caught by PricingTest#a (\\\"big orders\\\")\"");
  }

  @Test
  void theRunStartsWithItsProjectAndRules() {
    events.runStarted("pricing");

    assertThat(lines())
        .containsExactly(
            ("{\"schema\":\"mutastic.events/v1\",\"edition\":\"java\",\"reason\":\"run-started\","
                    + "\"project\":\"pricing\","
                    + "\"rule\":\"%s\","
                    + "\"decline\":\"%s\"}")
                .formatted(MutantCommand.RULE, MutantCommand.DECLINE));
  }

  @Test
  void aMissedMutantCarriesWhereWhatAndTheCommands() {
    events.mutantFinished(result(boundary(0), Status.MISSED));

    var id = boundary(0).id();
    assertThat(lines().getFirst())
        .startsWith(
            "{\"schema\":\"mutastic.events/v1\",\"edition\":\"java\",\"reason\":\"mutant-finished\",\"id\":\"%s\","
                .formatted(id))
        .contains(
            "\"status\":\"Survived\",\"operator\":\"mutastic/boundary\","
                + "\"docs\":\"https://docs.mutastic.io/java/operators/conditions/#boundary\"")
        .contains(
            "\"location\":{\"file\":\"src/main/java/com/example/Pricing.java\",\"line\":5,"
                + "\"class\":\"com.example.Pricing\",\"method\":\"discount(I)I\"}")
        .contains("\"original\":\">=\",\"replacement\":\">\"")
        .contains("\"applied\":{\"level\":\"bytecode\",\"text\":\"IF_ICMPLT -> IF_ICMPLE\"}},")
        .contains("\"coveredBy\":[\"com.example.PricingTest#a\"]")
        .contains("\"testsRun\":1,\"durationMs\":3")
        .contains("mutastic verify " + id + " passes")
        .contains("\"rendered\":\"missed " + id + ": ")
        .doesNotContain("caughtBy", "statusReason", "inputs");
  }

  /// A mutant whose only covering test was left out for failing with no mutant in is still not
  /// covered, but names that test, says why, and has a card that sends the reader to it (decision
  /// 80): no test is missing.
  @Test
  void aMutantCoveredOnlyByAFailingTestNamesItWithACard() {
    events.mutantRevised(coveredOnlyBy(boundary(0), "com.example.PricingTest#a"));
    events.mutantRevised(result(boundary(1), Status.NOT_COVERED));

    var id = boundary(0).id();
    assertThat(lines().get(0))
        .contains("\"status\":\"NoCoverage\"")
        .contains("\"statusReason\":\"covered only by a test that fails without the mutant\"")
        .contains(
            "\"coveredBy\":[],\"coveredOnlyBy\":[\"com.example.PricingTest#a\"],"
                + "\"falseCatchBy\":\"com.example.PricingTest#a\"")
        .contains(
            ("\"rendered\":\"not covered %1$s: covered only by a test that fails without the"
                    + " mutant\\n   at src/main/java/com/example/Pricing.java:5\\n")
                .formatted(id))
        .contains(
            "   covered by: PricingTest#a; it fails even without the mutant, so nothing could catch"
                + " the change\\n   fix: make PricingTest#a pass on its own, with no mutant in, or"
                + " propose leaving it out under `exclude-tests:` in mutastic.yaml with its reason,"
                + " for the person to decide; then run the mutant again\\n   done when:"
                + " PricingTest#a passes on its own, with no mutant in, and the mutant is caught or"
                + " listed as missed\\n   reproduce: mutastic run --only="
                + id
                + "\\n\"")
        .doesNotContain("\"doneWhen\"", "\"reproduce\"", "\"ignore\"", "\"propose\"");
    assertThat(lines().get(1)).doesNotContain("statusReason", "coveredOnlyBy", "rendered");
  }

  /// A not-covered result whose only covering test, `test`, caught it and was then left out for
  /// failing with no mutant in.
  private static MutantResult coveredOnlyBy(Mutant mutant, String test) {
    return result(mutant, Status.NOT_COVERED)
        .withFalseCatchBy(test)
        .withCoveredOnlyBy(List.of(test));
  }

  @Test
  void aCaughtMutantSaysByWhatAndASkippedOneWhy() {
    events.mutantFinished(result(boundary(0), Status.CAUGHT));
    events.mutantFinished(result(boundary(1).skippedFor("arid: only logs"), Status.SKIPPED));

    assertThat(lines().get(0))
        .contains("\"status\":\"Killed\"")
        .contains(
            "\"caughtBy\":\"a.PricingTest#a\","
                + "\"caughtWith\":\"org.opentest4j.AssertionFailedError\"")
        .contains("\"failureOrigin\":\"assertion\"")
        .doesNotContain("rendered");
    assertThat(lines().get(1))
        .contains("\"status\":\"Ignored\"")
        .contains("\"statusReason\":\"arid: only logs\",\"skipKind\":\"arid\"");
  }

  /// A plugin's reason needn't start with a kind: the schema's kinds are all `skipKind` may be.
  @Test
  void aSkipReasonWithoutAKnownKindHasNoSkipKind() {
    events.mutantFinished(result(boundary(0).skippedFor("not worth it"), Status.SKIPPED));
    events.mutantFinished(result(boundary(1).skippedFor("plugin: its own words"), Status.SKIPPED));

    assertThat(lines().get(0))
        .contains("\"statusReason\":\"not worth it\"")
        .doesNotContain("skipKind");
    assertThat(lines().get(1)).doesNotContain("skipKind");
  }

  @Test
  void inputsAndAnUnconfirmedCatchAreKept() {
    events.mutantFinished(
        new MutantResult(
            boundary(0),
            Status.MISSED,
            List.of("com.example.PricingTest#a"),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            2,
            Optional.of("com.example.PricingTest#b"),
            Map.of("total", List.of(50L)),
            Optional.empty(),
            Duration.ofMillis(3)));

    assertThat(lines().getFirst())
        .contains("\"unconfirmedCatchBy\":\"com.example.PricingTest#b\"")
        .contains("\"inputs\":{\"total\":[50]}");
  }

  @Test
  void theRunFinishesWithTotalsScoreAndVerdict() {
    events.runFinished(
        report(
            List.of(result(boundary(0), Status.MISSED), result(boundary(1), Status.CAUGHT)),
            List.of("com.example.PricingTest#f"),
            List.of(new Ignore("m1", "x", "y"))),
        Optional.empty(),
        List.of("build/mutastic/mutation.json"),
        false);

    assertThat(lines().getFirst())
        .contains(
            "\"edition\":\"java\",\"reason\":\"run-finished\",\"jdk\":17,"
                + "\"toolchain\":{\"name\":\"jdk\",\"version\":\"17\"},\"mutants\":2")
        .doesNotContain("\"Killed\":")
        .contains(
            "\"mutants\":2,\"killed\":1,\"survived\":1,\"timeout\":0,\"noCoverage\":0,\"ignored\":0")
        .contains("\"score\":50.0,\"threshold\":80,\"passed\":false,\"coveredScore\":50.0")
        .contains("\"tests\":2,\"workers\":1,\"workersStarted\":1,\"coverageMs\":100")
        .contains("\"flaky\":[\"com.example.PricingTest#f\"]")
        .contains("\"reports\":[\"build/mutastic/mutation.json\"]")
        .contains("\"staleIgnores\":[\"m1\"],\"hints\":[],\"durationMs\":300,\"sleptMs\":0}")
        .doesNotContain("previousScore", "\"only\"", "aridAudit", "scope");
  }

  /// `sleptMs` says how long the machine slept, which `durationMs` leaves out, as the summary does.
  @Test
  void theRunFinishedSaysHowLongTheMachineSlept() {
    events
        .sleptFrom(new Slept(Instant.now().minusSeconds(233), System.nanoTime()))
        .runFinished(report(List.of(), List.of(), List.of()));

    assertThat(lines().getFirst()).containsPattern("\"durationMs\":300,\"sleptMs\":23[23]\\d{3}}");
  }

  @Test
  void aComparisonSaysWhatChanged() {
    events.runFinished(
        report(List.of(result(boundary(0), Status.CAUGHT)), List.of(), List.of()),
        Optional.of(
            new Comparison(
                OptionalDouble.of(33.333),
                false,
                true,
                List.of(
                    new Comparison.Flip(
                        "m11111111", Status.MISSED, Status.CAUGHT, Optional.of("T#t")),
                    new Comparison.Flip(
                        "m22222222", Status.CAUGHT, Status.TIMED_OUT, Optional.empty())))));

    assertThat(lines().getFirst())
        .contains(
            "\"previousScore\":33.3,\"sameCodeAsLastRun\":false,\"sameMutasticAsLastRun\":true")
        .contains(
            "\"changedSinceLastRun\":[{\"id\":\"m11111111\",\"before\":\"Survived\","
                + "\"after\":\"Killed\",\"caughtBy\":\"T#t\"},"
                + "{\"id\":\"m22222222\",\"before\":\"Killed\",\"after\":\"Timeout\"}]");
  }

  /// Everything the last event can say of a run at once: an audit of the arid filters, a flaky
  /// test's evidence, a catch that didn't repeat, and a test that fails the same way everywhere.
  @Test
  void theLastEventSaysEverythingTheRunFoundOut() {
    var flaky =
        new FlakyTest(
                "com.example.PricingTest#f",
                List.of("java.net.SocketTimeoutException"),
                List.of("new Random()"),
                List.of())
            .failingAlone();
    var report =
        new Report(
                "pricing",
                17,
                List.of(
                    thrownByTheTest("now", true),
                    thrownByTheTest("code", false),
                    thrownByTheTest("rate", false)),
                2,
                List.of(flaky.test()),
                Duration.ofMillis(100),
                1,
                1,
                Duration.ofMillis(300),
                List.of(result(boundary(2), Status.CAUGHT)),
                Optional.empty(),
                List.of(),
                List.of(flaky))
            .withLikelyFlaky(
                List.of(
                    new LikelyFlaky(
                        "com.example.PricingTest#a",
                        Map.of(LikelyFlaky.NOT_REPEATED, List.of("m11111111")),
                        List.of("m11111111"))))
            .withWatched(List.of(new WatchedTest("com.example.PricingTest#w", 1, false)));

    events.runFinished(report);

    assertThat(lines().getFirst())
        .contains("\"failsAlone\":true,\"outside\":true")
        .contains(
            "\"likelyFlaky\":[{\"test\":\"com.example.PricingTest#a\",\"mutants\":[\"m11111111\"],"
                + "\"reasons\":[\"catch-not-repeated\"],\"rerun\":[\"m11111111\"]}]")
        .contains(
            "\"watched\":[{\"test\":\"com.example.PricingTest#w\",\"held\":1,\"needed\":3,"
                + "\"confirmations\":3}]")
        .contains("\"unrelatedCatches\":[{\"test\":\"com.example.PricingTest#a\"")
        .contains("\"aridAudit\":{\"ran\":1,\"caught\":1,\"caughtByAssertion\":1");
  }

  /// A catch of a mutant in `method` by an exception the test's own code threw.
  private static MutantResult thrownByTheTest(String method, boolean unconfirmed) {
    var mutant =
        new Mutant(
            "com/example/Pricing",
            method,
            "()I",
            0,
            5,
            BuiltIn.BOUNDARY,
            "IF_ICMPLT",
            "IF_ICMPLE",
            Optional.empty(),
            List.of(),
            List.of());
    var test = Optional.of("com.example.PricingTest#a");
    return new MutantResult(
        mutant,
        Status.CAUGHT,
        List.of(test.get()),
        test,
        Optional.of("java.lang.NullPointerException"),
        Optional.of("test"),
        1,
        unconfirmed ? Optional.of("com.example.PricingTest#b") : Optional.empty(),
        Map.of(),
        Optional.empty(),
        Duration.ofMillis(3));
  }

  @Test
  void oneMutantPassesWhenItIsCaughtAndNamesIt() {
    events.runFinished(
        report(List.of(result(boundary(0), Status.CAUGHT)), List.of(), List.of()),
        Optional.empty(),
        List.of(),
        true);
    events.runFinished(
        report(List.of(result(boundary(0), Status.MISSED)), List.of(), List.of()),
        Optional.empty(),
        List.of(),
        true);
    events.runFinished(report(List.of(), List.of(), List.of()), Optional.empty(), List.of(), true);

    assertThat(lines().get(0)).contains("\"passed\":true,\"only\":\"" + boundary(0).id() + "\"");
    assertThat(lines().get(1)).contains("\"passed\":false,\"only\":\"" + boundary(0).id() + "\"");
    assertThat(lines().get(2))
        .contains("\"score\":null")
        .contains("\"only\":null")
        .contains("\"coveredScore\":null");
  }

  /// A run of the mutants on some lines (`--at`) names them in `run-started` and `run-finished`,
  /// where it passes when each is caught, and names no mutant asked for by id.
  @Test
  void mutantsOnSomeLinesNameTheLines() {
    var lines = List.of("src/main/java/com/example/Pricing.java:5-6");
    var at = events.at(lines);

    at.runStarted("sample");
    at.runFinished(
        report(List.of(result(boundary(0), Status.CAUGHT)), List.of(), List.of()),
        Optional.empty(),
        List.of(),
        true);

    var at5 = "\"at\":[\"src/main/java/com/example/Pricing.java:5-6\"]";
    assertThat(lines().get(0)).contains(at5);
    assertThat(lines().get(1)).contains("\"passed\":true," + at5).doesNotContain("\"only\"");
  }

  /// A skipped mutant asked for by id passes, as the exit code says: there's nothing to catch.
  @Test
  void oneSkippedMutantPasses() {
    var skipped = boundary(0).skippedFor("arid: only logs");
    events.runFinished(
        report(List.of(result(skipped, Status.SKIPPED)), List.of(), List.of()),
        Optional.empty(),
        List.of(),
        true);

    assertThat(lines().get(0)).contains("\"passed\":true,\"only\":\"" + skipped.id() + "\"");
  }

  @Test
  void aScopedRunSaysWhatItIsSince() {
    var file = project.resolve("src/main/java/com/example/Pricing.java");
    var scoped =
        new Report(
            "pricing",
            17,
            List.of(),
            2,
            List.of(),
            Duration.ofMillis(100),
            1,
            1,
            Duration.ofMillis(300),
            List.of(),
            Optional.of(new ChangedLines("main", Map.of(file, Set.of(5, 6)))),
            List.of());

    events.runFinished(scoped);

    assertThat(lines().getFirst())
        .contains("\"scope\":{\"since\":\"main\",\"fileCount\":1,\"lineCount\":2}");
  }

  private List<String> lines() {
    return bytes.toString(StandardCharsets.UTF_8).lines().toList();
  }
}
