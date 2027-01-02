package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.BuiltIn;
import io.mutastic.api.Mutant;
import io.mutastic.api.MutantResult;
import io.mutastic.api.Report;
import io.mutastic.api.Status;
import io.mutastic.report.Hint;
import io.mutastic.report.Invocation;
import io.mutastic.report.SourceView;
import io.mutastic.report.Vocabulary;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// What a run says to run next (decision 74): each rule on and off at its edge, and nothing said
/// where git can't say.
class NextHintsTest {
  @TempDir Path temp;

  private static final Duration SLOW = Duration.ofMinutes(2);
  private static final Duration QUICK = SLOW.minusSeconds(1);

  /// Ten lines, a mutant on each of 3 to 8.
  private static final String PRICING =
      """
      package com.example;

      public class Pricing {
        int a(int x) { return x + 1; }
        int b(int x) { return x + 2; }
        int c(int x) { return x + 3; }
        int d(int x) { return x + 4; }
        int e(int x) { return x + 5; }
      }
      """;

  @Test
  void oneMissIsExplainedThenVerified() {
    var hints = hints(project(temp), "run", report(missed(4), caught(5)), QUICK);

    assertThat(said(hints))
        .containsExactly(
            "mutastic explain %1$s .   (why no test catches it; then mutastic verify %1$s . once"
                    .formatted(mutant(4).id())
                + " one does)");
  }

  @Test
  void noMissSaysNothing() {
    assertThat(hints(project(temp), "run", report(caught(4), caught(5)), QUICK)).isEmpty();
  }

  @Test
  void twoMissesGoOneAtATimeWithTheRunsSince() {
    var directory = project(temp);

    assertThat(said(hints(directory, "run", report(missed(4), missed(5)), QUICK)))
        .containsExactly(
            "mutastic next .   (the 2 missed mutants one at a time, the one most worth a test"
                + " first)");
    assertThat(said(hints(directory, "run --since=main", report(missed(4), missed(5)), QUICK)))
        .containsExactly(
            "mutastic next --since=main .   (the 2 missed mutants one at a time, the one most"
                + " worth a test first)");
  }

  /// `next` walks the misses of the operators it's given: without the run's, it would offer misses
  /// the run never had, and leave out the ones only its operators make (mutastic#440).
  @Test
  void theQueueKeepsTheRunsOperatorsAsTyped() {
    var directory = project(temp);
    var report = report(missed(4), missed(5));

    assertThat(said(hints(directory, "run --operators=stronger,-stream", report, QUICK)))
        .containsExactly(
            "mutastic next --operators=stronger,-stream .   (the 2 missed mutants one at a time,"
                + " the one most worth a test first)");
    assertThat(
            said(
                hints(
                    directory,
                    "run --operators=stronger --since=main --operators=-stream",
                    report,
                    QUICK)))
        .containsExactly(
            "mutastic next --since=main --operators=stronger,-stream .   (the 2 missed mutants one"
                + " at a time, the one most worth a test first)");
  }

  /// A shell's one word with spaces in it, `--operators='stronger, -stream'`, reads as the run took
  /// it, with no spaces to quote; an agent's command has `--format=agent` after it.
  @Test
  void theOperatorsAreWrittenWithoutTheirSpaces() {
    var directory = project(temp);
    var report = report(missed(4), missed(5));
    var asked =
        new NextHints.Asked(
            Main.Command.parse(new String[] {"run", "--operators=stronger, -stream"}),
            directory,
            sources(directory),
            Vocabulary.PLAIN,
            List.of());

    var hints = NextHints.after(asked, report, QUICK);

    assertThat(hints.getFirst().command(TYPED))
        .isEqualTo("mutastic next --operators=stronger,-stream .");
    assertThat(hints.getFirst().forAgent(TYPED))
        .isEqualTo("mutastic next --operators=stronger,-stream --format=agent .");
  }

  /// A long run with no cheaper scope, as on the default branch, is `doctor`'s to explain.
  @Test
  void aLongRunWithNoCheaperScopePointsAtDoctor() {
    var directory = project(temp);
    var long14 = Duration.ofMinutes(14).plusSeconds(2);

    var hints = hints(directory, "run", report(missed(4), missed(5)), long14);

    assertThat(said(hints))
        .containsExactly(
            "mutastic doctor .   (this run took 14m: which tests are slow, and how often to run it"
                + " all)",
            "mutastic next .   (the 2 missed mutants one at a time, the one most worth a test"
                + " first)");
    assertThat(hints.getFirst().forAgent(TYPED)).isEqualTo("mutastic doctor --format=agent .");
    var caught = report(caught(4), caught(5));
    assertThat(hints(directory, "run", caught, Duration.ofMinutes(10))).hasSize(1);
    assertThat(hints(directory, "run", caught, Duration.ofMinutes(10).minusMillis(1))).isEmpty();
    assertThat(hints(directory, "run --since=main", caught, long14)).isEmpty();
    assertThat(NextHints.after(skipping(directory, "long-run"), caught, long14)).isEmpty();
    assertThat(NextHints.after(through(directory, "gradle", List.of()), caught, long14))
        .as("a build plugin has no doctor")
        .isEmpty();
    var suite = List.of(".", "--suite=integrationTest");
    assertThat(NextHints.after(through(directory, "mutastic", suite), caught, long14))
        .as("doctor reads the default suite's run")
        .isEmpty();
  }

  /// Nothing missed, and a low score for want of tests: `doctor` says where to start.
  @Test
  void codeNoTestReachesPointsAtDoctor() {
    var directory = project(temp);
    var low = report(caught(3), untested(4), untested(5), skipped(6));

    assertThat(said(hints(directory, "run", low, QUICK)))
        .containsExactly(
            "mutastic doctor .   (no test reaches 2 of the 3 changes: which to test first)");
    assertThat(hints(directory, "run --threshold=33", low, QUICK)).isEmpty();
    assertThat(hints(directory, "run --since=main", low, QUICK)).isEmpty();
    assertThat(NextHints.after(skipping(directory, "untested-code"), low, QUICK)).isEmpty();
    // a miss has a surer next step, and a command is offered once
    assertThat(said(hints(directory, "run", report(missed(3), untested(4)), QUICK)))
        .singleElement()
        .asString()
        .startsWith("mutastic explain ");
    assertThat(said(hints(directory, "run", low, Duration.ofMinutes(12))))
        .singleElement()
        .asString()
        .contains("this run took 12m");
  }

  private static NextHints.Asked skipping(Path directory, String check) {
    return new NextHints.Asked(
        command("run"),
        directory,
        sources(directory),
        Vocabulary.PLAIN,
        List.of(new Checkup.Skipped(check, "known")));
  }

  private static NextHints.Asked through(Path directory, String commands, List<String> target) {
    var sources = sources(directory).withInvocation(Invocation.of(commands, target));
    return new NextHints.Asked(command("run"), directory, sources, Vocabulary.PLAIN, List.of());
  }

  private static MutantResult untested(int line) {
    return result(line, Status.NOT_COVERED);
  }

  @Test
  void theClassicVocabularySaysSurvived() {
    var asked =
        new NextHints.Asked(
            command("run"), project(temp), sources(temp), Vocabulary.CLASSIC, List.of());

    var hints = NextHints.after(asked, report(missed(4), missed(5)), QUICK);

    assertThat(hints.getFirst().why()).startsWith("the 2 survived mutants one at a time");
  }

  /// A run of some mutants is about those: its misses aren't a queue to work through.
  @Test
  void aRunOfSomeMutantsHasNoQueue() {
    var hints =
        hints(
            project(temp),
            "run --only=%s,%s".formatted(mutant(4).id(), mutant(5).id()),
            report(missed(4), missed(5)),
            QUICK);

    assertThat(hints).isEmpty();
  }

  @Test
  void aSlowRunOnABranchOffersTheBranchsChanges() throws Exception {
    var directory = branch(temp, 6);

    var hints = hints(directory, "run", report(caught(3), caught(4), caught(5), caught(6)), SLOW);

    assertThat(said(hints))
        .containsExactly(
            "mutastic run --since=origin/main .   (only the 1 mutant on this branch's changes, of"
                + " the 4 this run checked in 2m00s)");
  }

  /// The cheaper scope checks the same operators' mutants, as its count of them says.
  @Test
  void theScopeKeepsTheRunsOperators() throws Exception {
    var directory = branch(temp, 6);

    var hints =
        hints(
            directory,
            "run --operators=stronger",
            report(caught(3), caught(4), caught(5), caught(6)),
            SLOW);

    assertThat(said(hints))
        .containsExactly(
            "mutastic run --since=origin/main --operators=stronger .   (only the 1 mutant on this"
                + " branch's changes, of the 4 this run checked in 2m00s)");
  }

  @Test
  void aQuickRunOffersNoScope() throws Exception {
    var directory = branch(temp, 6);

    assertThat(hints(directory, "run", report(caught(3), caught(4), caught(5), caught(6)), QUICK))
        .isEmpty();
  }

  /// Half of the run's mutants, skipped ones aside, is the most the cheaper scope is offered for:
  /// past that it saves little.
  @Test
  void theScopeIsOfferedForAtMostHalfTheMutants() throws Exception {
    var directory = branch(temp, 6);

    var half = hints(directory, "run", report(caught(5), caught(6)), SLOW);
    var more = hints(directory, "run", report(caught(6), skipped(3), skipped(4)), SLOW);

    assertThat(said(half)).singleElement().asString().contains("only the 1 mutant");
    assertThat(more).isEmpty();
  }

  @Test
  void noMutantOnTheChangeOffersNoScope() throws Exception {
    var directory = branch(temp, 6);

    assertThat(hints(directory, "run", report(caught(3), caught(4), caught(5)), SLOW)).isEmpty();
  }

  /// Only a run of every mutant: one of a change, or of some, is already scoped.
  @Test
  void aScopedRunOffersNoScope() throws Exception {
    var directory = branch(temp, 6);
    var report = report(caught(3), caught(4), caught(5), caught(6));

    assertThat(hints(directory, "run --since=main", report, SLOW)).isEmpty();
    assertThat(hints(directory, "run --shard=1/2", report, SLOW)).isEmpty();
  }

  @Test
  void withNoBranchTheUncommittedChangesAreOffered() throws Exception {
    var directory = project(temp);
    git(directory, "init", "-q", "-b", "main");
    commitAll(directory);
    change(directory, 7);

    var hints = hints(directory, "run", report(caught(3), caught(4), caught(7), missed(8)), SLOW);

    assertThat(said(hints))
        .containsExactly(
            "mutastic run --since=HEAD .   (only the 1 mutant on your uncommitted changes, of the 4"
                + " this run checked in 2m00s)",
            "mutastic explain %1$s .   (why no test catches it; then mutastic verify %1$s . once"
                    .formatted(mutant(8).id())
                + " one does)");
  }

  /// Outside a repository git can't say what changed: nothing is guessed.
  @Test
  void withoutGitNoScopeIsSaid() {
    var directory = project(temp);

    assertThat(hints(directory, "run", report(caught(3), caught(4), caught(5)), SLOW)).isEmpty();
    assertThat(NextHints.Scope.of(directory)).isEmpty();
  }

  @Test
  void hintsAreOffUnderMutasticHintsZero() {
    assertThat(NextHints.on(Map.of("MUTASTIC_HINTS", "0"))).isFalse();
    assertThat(NextHints.on(Map.of("MUTASTIC_HINTS", "1"))).isTrue();
    assertThat(NextHints.on(Map.of())).isTrue();
  }

  /// `run-finished` always has `hints`: what to run, without a format, or nothing at all under
  /// `MUTASTIC_HINTS=0`.
  @Test
  void runFinishedSaysWhatsNextUnlessHintsAreOff() throws Exception {
    var project =
        Samples.copy(
            Path.of(System.getProperty("mutastic.samples"), "pricing"), temp.resolve("pricing"));

    var on = Samples.mutastic(Map.of("MUTASTIC_FORMAT", "jsonl"), "run", project.toString());
    var off =
        Samples.mutastic(
            Map.of("MUTASTIC_FORMAT", "jsonl", "MUTASTIC_HINTS", "0"), "run", project.toString());

    assertThat(on.out().strip().lines().toList().getLast())
        .contains(
            ("\"hints\":[{\"command\":\"mutastic explain m855c8e3c %1$s\",\"why\":\"why no test"
                    + " catches it; then mutastic verify m855c8e3c %1$s once one does\"}]")
                .formatted(project));
    assertThat(off.out().strip().lines().toList().getLast()).contains("\"hints\":[]");
  }

  /// Before a long wait, the note names the cheaper scope, as the hint after it would.
  @Test
  void thePlanningNoteNamesTheScopeBeforeTheWait() throws Exception {
    var directory = branch(temp, 6);
    var mutants = List.of(mutant(3), mutant(4), mutant(5), mutant(6));

    var scope = NextHints.Scope.of(directory).orElseThrow();

    assertThat(scope.counted(mutants, asked(directory, "run")).orElseThrow().note(SLOW))
        .isEqualTo(
            "about 2m00s for 4 mutants; mutastic run --since=origin/main . would check 1 of them"
                + " (this branch's changes)");
    assertThat(
            scope
                .counted(mutants, asked(directory, "run --operators=stronger"))
                .orElseThrow()
                .note(Duration.ofSeconds(150)))
        .isEqualTo(
            "about 2m30s for 4 mutants; mutastic run --since=origin/main --operators=stronger ."
                + " would check 1 of them (this branch's changes)");
  }

  private List<Hint> hints(Path directory, String commandLine, Report report, Duration took) {
    return NextHints.after(asked(directory, commandLine), report, took);
  }

  private static NextHints.Asked asked(Path directory, String commandLine) {
    return new NextHints.Asked(
        command(commandLine), directory, sources(directory), Vocabulary.PLAIN, List.of());
  }

  /// Each hint as the summary says it, after ` hint: `.
  private static List<String> said(List<Hint> hints) {
    return hints.stream().map(hint -> hint.humanLine(TYPED).substring(" hint: ".length())).toList();
  }

  /// The project as typed: its directory, `.`.
  private static final Invocation TYPED = Invocation.of("mutastic", List.of("."));

  private static Main.Command command(String commandLine) {
    var words = new ArrayList<>(List.of(commandLine.split(" ", -1)));
    return Main.Command.parse(words.toArray(String[]::new));
  }

  private static SourceView sources(Path directory) {
    return new SourceView(directory, List.of(directory.resolve("src/main/java")))
        .withInvocation(TYPED);
  }

  private static Path project(Path directory) {
    try {
      var file = directory.resolve("src/main/java/com/example/Pricing.java");
      Files.createDirectories(file.getParent());
      Files.writeString(file, PRICING, StandardCharsets.UTF_8);
      return directory.toRealPath();
    } catch (IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }

  /// A clone whose origin's default branch is `main`, on a branch with a commit changing `line`.
  private static Path branch(Path temp, int line) throws Exception {
    var origin = project(temp.resolve("origin"));
    git(origin, "init", "-q", "-b", "main");
    commitAll(origin);
    git(temp, "clone", "-q", origin.toString(), "clone");
    var clone = temp.resolve("clone").toRealPath();
    git(clone, "switch", "-q", "-c", "work");
    change(clone, line);
    commitAll(clone);
    return clone;
  }

  private static void change(Path directory, int line) throws IOException {
    var file = directory.resolve("src/main/java/com/example/Pricing.java");
    var lines = new ArrayList<>(Files.readAllLines(file));
    lines.set(line - 1, lines.get(line - 1).replace("+", "-"));
    Files.write(file, lines);
  }

  private static void commitAll(Path directory) throws Exception {
    git(directory, "add", "-A");
    git(directory, "commit", "-q", "-m", "change");
  }

  private static void git(Path directory, String... args) throws Exception {
    var command =
        new ArrayList<>(
            List.of(
                "git",
                "-C",
                directory.toString(),
                "-c",
                "user.name=test",
                "-c",
                "user.email=test@example.com",
                "-c",
                "commit.gpgsign=false"));
    command.addAll(List.of(args));
    var process = new ProcessBuilder(command).redirectErrorStream(true).start();
    var out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    assertThat(process.waitFor()).as(out).isZero();
  }

  private static Mutant mutant(int line) {
    return new Mutant(
        "com/example/Pricing",
        "m" + line,
        "(I)I",
        0,
        line,
        BuiltIn.MATH,
        "IADD",
        "ISUB",
        Optional.empty(),
        List.of(),
        List.of());
  }

  private static MutantResult missed(int line) {
    return result(line, Status.MISSED);
  }

  private static MutantResult caught(int line) {
    return result(line, Status.CAUGHT);
  }

  private static MutantResult skipped(int line) {
    return MutantResult.skipped(mutant(line).skippedFor("arid: a log"));
  }

  private static MutantResult result(int line, Status status) {
    return new MutantResult(
        mutant(line),
        status,
        List.of("com.example.PricingTest#a"),
        status == Status.CAUGHT ? Optional.of("com.example.PricingTest#a") : Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        1,
        Optional.empty(),
        Map.of(),
        Optional.empty(),
        Duration.ofMillis(5));
  }

  private static Report report(MutantResult... results) {
    return new Report(
        "pricing",
        17,
        List.of(results),
        3,
        List.of(),
        Duration.ofMillis(200),
        1,
        1,
        Duration.ofMillis(400));
  }
}
