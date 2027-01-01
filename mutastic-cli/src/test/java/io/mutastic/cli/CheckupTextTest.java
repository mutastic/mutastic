package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.cli.Checkup.Check;
import io.mutastic.cli.Checkup.Fix;
import io.mutastic.cli.Checkup.Found;
import io.mutastic.cli.Checkup.Place;
import io.mutastic.output.Style;
import io.mutastic.report.ReportedRun.SourceFile;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/// What `mutastic doctor` prints (decision 87), in each of its formats.
class CheckupTextTest {
  private static final Instant RAN = Instant.parse("2026-12-30T16:04:11Z");
  private static final Clock TODAY =
      Clock.fixed(Instant.parse("2027-01-01T20:00:00Z"), ZoneOffset.UTC);

  private static final Found CONFIG =
      Found.of(Check.CONFIG_UNREADABLE, "mutastic.yaml doesn't read, so every run stops")
          .at(new Place("mutastic.yaml", OptionalInt.of(4)))
          .saying(List.of("exclude-test: isn't a section. There's one called exclude-tests:."));

  private static final Found WEAK =
      Found.of(
              Check.WEAK_TESTS,
              "Your tests run this code but miss 93 of the 374 changes made to it")
          .in(
              List.of(
                  new SourceFile("src/PriceTable.java", 96, 55, 41, 0),
                  new SourceFile("src/Statement.java", 58, 36, 22, 0),
                  new SourceFile("src/Fees.java", 31, 17, 14, 0),
                  new SourceFile("src/Late.java", 109, 100, 9, 0),
                  new SourceFile("src/Other.java", 80, 73, 7, 0)))
          .fixedBy(
              new Fix("mutastic next", "the one most worth a test, and the test to write", false));

  private static final Checkup NEEDS_WORK =
      new Checkup(List.of(CONFIG, WEAK), List.of(), List.of(), "", Optional.of(RAN));

  @Test
  void aPersonReadsEachFindingThenTheVerdictLast() {
    assertThat(text(NEEDS_WORK).human(Style.PLAIN, 100))
        .isEqualTo(
            """
             ✗ mutastic.yaml doesn't read, so every run stops  config-unreadable
                 mutastic.yaml:4
                 exclude-test: isn't a section. There's one called exclude-tests:.

             ! Your tests run this code but miss 93 of the 374 changes made to it  weak-tests
                 PriceTable.java    41 of   96 missed  ━━━━━━━━━━━━━━──────────
                 Statement.java     22 of   58 missed  ━━━━━━━━━━━━━━━─────────
                 Fees.java          14 of   31 missed  ━━━━━━━━━━━━━───────────
                 and 16 more in 2 files
                 fix  mutastic next   the one most worth a test, and the test to write

                  From  the run on 30 December, 2 days ago
                Doctor  [FAIL] 1 broken · 1 to improve · 9 fine
            """);
  }

  private static final Found SLOW =
      Found.of(Check.SLOW_TESTS, "5 of 640 tests take 91% of the test time, 3m02s of 3m20s")
          .taking(
              new Checkup.Slow(
                  List.of(
                      new Checkup.SlowTest("com.shop.StatementIT#whole()", Duration.ofSeconds(100)),
                      new Checkup.SlowTest("com.shop.CsvIT#reads()", Duration.ofSeconds(48)),
                      new Checkup.SlowTest("com.shop.CloseIT#nightly()", Duration.ofMillis(4_200)),
                      new Checkup.SlowTest("com.shop.LateIT#late()", Duration.ofSeconds(3)),
                      new Checkup.SlowTest("com.shop.LateIT#later()", Duration.ofSeconds(2))),
                  Duration.ofSeconds(200)))
          .fixedBy(new Fix("", "make them faster", false))
          .opening(Optional.of("https://example.com/#slow"));

  private static final Checkup SLOW_ALONE =
      new Checkup(List.of(SLOW), List.of(), List.of(), "", Optional.of(RAN));

  @Test
  void slowTestsAreRowsWithTheirShareOfTheTime() {
    assertThat(text(SLOW_ALONE).human(Style.PLAIN, 100))
        .contains(
            """
                 StatementIT#whole()   1m40s  ━━━━━━━━━━━━────────────
                 CsvIT#reads()         48.0s  ━━━━━━──────────────────
                 CloseIT#nightly()      4.2s  ━───────────────────────
                 and 5.0s in 2 more
                 fix  make them faster
                 open https://example.com/#slow
            """);
    assertThat(text(SLOW_ALONE).human(Style.PLAIN, 50))
        .contains("     CsvIT#reads()         48.0s\n");
    assertThat(text(SLOW_ALONE).human(Style.COLOUR, 100))
        .contains(Style.COLOUR.amber("━".repeat(12)) + Style.COLOUR.dim("─".repeat(12)));
  }

  @Test
  void slowTestsAreEvidenceForAnAgentAndAllInTheEvent() {
    assertThat(text(SLOW_ALONE).agent())
        .contains(
            "   evidence: com.shop.StatementIT#whole(), 1m40s\n",
            """
               evidence: com.shop.CloseIT#nightly(), 4.2s
               fix: make them faster
               read: https://example.com/#slow
            """)
        .doesNotContain("LateIT");
    assertThat(text(SLOW_ALONE).events())
        .contains("{\"test\":\"com.shop.CloseIT#nightly()\",\"durationMs\":4200}")
        .contains("com.shop.LateIT#later()")
        .doesNotContain("\"command\"");
  }

  @Test
  void aNarrowTerminalLosesTheBarsAndWrapsTheRest() {
    var narrow = text(NEEDS_WORK).human(Style.PLAIN, 60);

    assertThat(narrow.lines())
        .allMatch(line -> line.length() <= 60)
        .noneMatch(line -> line.contains("━"));
    assertThat(narrow)
        .contains(
            " ! Your tests run this code but miss 93 of the 374 changes\n   made to it  weak-tests\n")
        .contains(
            "     fix  mutastic next\n          the one most worth a test, and the test to write\n");
  }

  @Test
  void nothingToSayIsTwoRows() {
    var well = new Checkup(List.of(), List.of(), List.of(), "", Optional.of(RAN));

    assertThat(text(well).human(Style.PLAIN, 100))
        .isEqualTo(
            """
                  From  the run on 30 December, 2 days ago
                Doctor  [PASS] 11 fine
            """);
  }

  @Test
  void whatIsSkippedAndWhatWaitsAreRows() {
    var checkup =
        new Checkup(
            List.of(),
            List.of(new Checkup.Skipped("no-run", "CI runs it")),
            List.of(Check.WEAK_TESTS),
            "a run",
            Optional.empty());

    assertThat(text(checkup).human(Style.PLAIN, 100))
        .isEqualTo(
            """
               Skipped  no-run
                        CI runs it
               Waiting  1 check needs a run
                Doctor  [PASS] 9 fine
            """);
  }

  @Test
  void colourMarksWhatsBrokenAndWhatToCopy() {
    assertThat(text(NEEDS_WORK).human(Style.COLOUR, 100))
        .contains(" " + Style.COLOUR.red("✗") + " ")
        .contains(" " + Style.COLOUR.amber("!") + " ")
        .contains(Style.COLOUR.cyan("mutastic next"))
        .contains(Style.COLOUR.label("FAIL", Style.RED));
  }

  @Test
  void anAgentReadsTheVerdictFirstAndTheProjectsTextFenced() {
    var text = text(NEEDS_WORK).agent();

    assertThat(text)
        .startsWith(
            """
            mutastic doctor: FAIL · 1 broken, 1 to improve, 9 fine
            from: the run on 30 December, 2 days ago
            rules: %s
            <<mutastic-data\
            """
                .formatted(CheckupText.RULES))
        .contains(
            """

            1. broken config-unreadable: mutastic.yaml doesn't read, so every run stops
               at mutastic.yaml:4
               evidence: exclude-test: isn't a section. There's one called exclude-tests:.
               done when: `mutastic doctor .` no longer lists config-unreadable

            2. to improve weak-tests: Your tests run this code but miss 93 of the 374 changes made to it
               evidence: src/PriceTable.java, 41 of 96 missed
               evidence: src/Statement.java, 22 of 58 missed
               evidence: src/Fees.java, 14 of 31 missed
               fix: `mutastic next` (the one most worth a test, and the test to write)
               done when: `mutastic doctor .` no longer lists weak-tests
            """);
  }

  @Test
  void whatIsAPersonsToDecideIsAskedOfOne() {
    var proposal =
        Found.of(Check.PROPOSALS_WAITING, "1 proposed ignore waits")
            .fixedBy(new Fix("mutastic ignore --accept m00000001", "or --remove", true));
    var checkup = new Checkup(List.of(proposal), List.of(), List.of(), "", Optional.empty());

    assertThat(text(checkup).agent())
        .contains("\n   ask a person to run: `mutastic ignore --accept m00000001` (or --remove)\n")
        .doesNotContain("fix: ");
  }

  @Test
  void anAgentWithNothingToDoReadsNoRules() {
    var well = new Checkup(List.of(), List.of(), List.of(), "", Optional.empty());

    assertThat(text(well).agent())
        .isEqualTo("mutastic doctor: PASS · 0 broken, 0 to improve, 11 fine\n");
  }

  @Test
  void theEventsAreOneAFindingThenTheVerdict() {
    assertThat(text(NEEDS_WORK).events().lines())
        .first()
        .isEqualTo(
            "{\"schema\":\"mutastic.events/v1\",\"edition\":\"java\",\"reason\":\"doctor-finding\","
                + "\"check\":\"config-unreadable\",\"level\":\"broken\","
                + "\"message\":\"mutastic.yaml doesn't read, so every run stops\","
                + "\"location\":{\"file\":\"mutastic.yaml\",\"line\":4},"
                + "\"detail\":[\"exclude-test: isn't a section. There's one called"
                + " exclude-tests:.\"]}");
    assertThat(text(NEEDS_WORK).events().lines())
        .last()
        .isEqualTo(
            "{\"schema\":\"mutastic.events/v1\",\"edition\":\"java\",\"reason\":\"doctor-finished\","
                + "\"passed\":false,\"broken\":1,\"improve\":1,\"fine\":9,\"waiting\":[],"
                + "\"skipped\":[],\"ranAt\":\"2026-12-30T16:04:11Z\"}");
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          2027-01-01T01:00:00Z | on 1 January, today
          2026-12-31T23:00:00Z | on 31 December, yesterday
          2026-12-30T16:04:11Z | on 30 December, 2 days ago
          2026-01-02T12:00:00Z | on 2 January 2026, 364 days ago
          """)
  void theRunsDayIsSaidWithHowLongAgo(Instant ran, String said) {
    assertThat(text(NEEDS_WORK).when(ran)).isEqualTo(said);
  }

  private static CheckupText text(Checkup checkup) {
    return new CheckupText(checkup, "mutastic doctor .", TODAY);
  }
}
