package io.mutastic.cli;

import io.mutastic.api.BuildTool;
import io.mutastic.api.RealPath;
import io.mutastic.api.Status;
import io.mutastic.cli.Checkup.Check;
import io.mutastic.cli.Checkup.Fix;
import io.mutastic.cli.Checkup.Found;
import io.mutastic.cli.Checkup.Place;
import io.mutastic.engine.RunRecord;
import io.mutastic.engine.RunTimes;
import io.mutastic.output.Correction;
import io.mutastic.output.Style;
import io.mutastic.report.Here;
import io.mutastic.report.ReportedRun;
import io.mutastic.report.ReportedRun.SourceFile;
import io.mutastic.report.Untrusted;
import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Pattern;

/// `mutastic doctor [DIR] [:MODULE]` (decision 87): what's wrong with how a project uses mutastic,
/// and what its last run says of its tests, each with the command that fixes it. It reads files: it
/// builds nothing, runs no test, loads no plugin, writes nothing and uses no network, so it's
/// quick, and safe to run anywhere.
///
/// What a run knows comes from the last full run's record and its `mutation.json`. Where there's
/// none, the checks that need one wait, and say so, rather than guess.
final class DoctorCommand {
  /// The formats `doctor` takes: for a person, an agent or a program.
  static final List<String> FORMATS = List.of("full", "agent", "jsonl");

  /// The checks that go by the last run.
  static final List<Check> OF_A_RUN =
      List.of(
          Check.WEAK_TESTS,
          Check.UNTESTED_CODE,
          Check.SLOW_TESTS,
          Check.LONG_RUN,
          Check.BASELINE_CAUGHT);

  /// The checks that go by its times, which a mutastic before 1.7.0 didn't keep.
  private static final List<Check> OF_ITS_TIMES = List.of(Check.SLOW_TESTS, Check.LONG_RUN);

  /// The most functions named to start with on code no test reaches.
  private static final int FIRST_TO_TEST = 3;

  /// The widest a line is, as help's.
  private static final int WIDEST = 100;

  private final Path directory;
  private final String module;
  private final BuildTool tool;
  private final String base;
  private final String version;
  private final Map<Check, Found> found = new EnumMap<>(Check.class);

  /// @param base what a pull request's changes are since, as git names it: `origin/main`
  DoctorCommand(Path directory, String module, BuildTool tool, String base, String version) {
    this.directory = directory;
    this.module = module;
    this.tool = tool;
    this.base = base;
    this.version = version;
  }

  /// Prints what it finds on the project `command` names; 1 when something is broken, else 0.
  static int run(Main.Command command, PrintStream out, Terminal terminal) {
    var directory = command.directory().toAbsolutePath().normalize();
    var tool = BuildTools.of(directory);
    if (!command.module().equals(Baseline.ROOT)) {
      tool.checkModule(directory, command.module(), Main.typed(directory));
    }
    var base = new Git(directory).remoteDefault().orElse("origin/main");
    var doctor = new DoctorCommand(directory, command.module(), tool, base, Main.version());
    var checkup = doctor.checkup();
    var text =
        new CheckupText(
            checkup, doctor.on("doctor", command.module()), Clock.system(ZoneId.systemDefault()));
    out.print(
        switch (command.format().orElse(terminal.defaultFormat())) {
          case "agent" -> text.agent();
          case "jsonl" -> text.events();
          default ->
              text.human(
                  terminal.colour(command.colour()) ? Style.COLOUR : Style.PLAIN,
                  terminal.interactive()
                      ? Math.clamp(Progress.Settings.columns(terminal.env()), 40, WIDEST)
                      : WIDEST);
        });
    return checkup.passes() ? Main.PASSED : Main.FAILED;
  }

  /// Every check, each once.
  Checkup checkup() {
    var skipped = configuration();
    var skippedIds = skipped.stream().map(Checkup.Skipped::check).toList();
    records();
    agentNotes();
    var work = tool.workDirectory(directory, module);
    var record = RunRecord.read(work.resolve("last-run.tsv"));
    var ranAt = record.map(last -> ofTheRun(last, work));
    var times = record.flatMap(last -> RunTimes.read(work, last));
    times.ifPresent(kept ->
        new RunLength(kept, command -> on(command, module), base, version)
            .found()
            .forEach(this::add));
    var waitingFor = record.isPresent() ? "a run" : withoutARun();
    found.keySet().removeIf(check -> skippedIds.contains(check.id()));
    return new Checkup(
        List.copyOf(found.values()),
        skipped,
        (record.isEmpty() ? OF_A_RUN : times.isEmpty() ? OF_ITS_TIMES : List.<Check>of())
            .stream().filter(check -> !skippedIds.contains(check.id())).toList(),
        waitingFor,
        ranAt);
  }

  private void add(Found finding) {
    found.put(finding.check(), finding);
  }

  // ── the project's files ──

  /// `mutastic.yaml line 4: …`: what a file that doesn't read says, by its place.
  private static final Pattern PLACED =
      Pattern.compile("(?<file>\\S.*?) line (?<line>\\d+): (?<said>.*)", Pattern.DOTALL);

  /// Reads `mutastic.yaml` as a run does; the checks it skips, none when it doesn't read.
  private List<Checkup.Skipped> configuration() {
    var from = Configuration.nearest(moduleDirectory(), directory);
    try {
      return Configuration.read(from).skippedChecks();
    } catch (Main.ConfigException | UncheckedIOException e) {
      var says = "%s doesn't read, so every run stops".formatted(Configuration.FILE);
      add(unreadable(Found.of(Check.CONFIG_UNREADABLE, says), e, from, Configuration.FILE));
      return List.of();
    }
  }

  /// A module's directory, as far as its name says: the build's own where it isn't there, as a
  /// build can put a module anywhere and only running it says where.
  private Path moduleDirectory() {
    var named = directory.resolve(module.substring(1).replace(':', '/')).normalize();
    return Files.isDirectory(named) ? named : directory;
  }

  /// `finding` with where the file stopped reading, and why.
  private static Found unreadable(Found finding, RuntimeException why, Path from, String file) {
    var said = String.valueOf(why.getMessage());
    var placed = PLACED.matcher(said);
    return placed.matches()
        ? finding
            .at(
                new Place(
                    Here.shown(from.resolve(placed.group("file"))),
                    OptionalInt.of(Integer.parseInt(placed.group("line")))))
            .saying(List.of(placed.group("said")))
        : finding.at(new Place(Here.shown(from.resolve(file)))).saying(List.of(said));
  }

  /// The ignores and proposals, read as a run reads them; and how many proposals wait.
  private void records() {
    try {
      Ignores.read(directory);
    } catch (Main.ConfigException | UncheckedIOException e) {
      add(unreadableRecord(Ignores.FILE, e));
    }
    try {
      var proposed = Ignores.proposed(directory);
      if (!proposed.isEmpty()) {
        add(waitingProposals(proposed));
      }
    } catch (Main.ConfigException | UncheckedIOException e) {
      found.putIfAbsent(Check.RECORDS_UNREADABLE, unreadableRecord(Ignores.PROPOSALS, e));
    }
  }

  private Found unreadableRecord(Path file, RuntimeException why) {
    var name = Main.slashed(file);
    return unreadable(
        Found.of(Check.RECORDS_UNREADABLE, name + " doesn't read, so every run stops"),
        why,
        directory,
        name);
  }

  private Found waitingProposals(List<Ignores.Entry> proposed) {
    int count = proposed.size();
    // The file is anyone's to write: what isn't an id goes in no command.
    var first = proposed.getFirst().ignore().id();
    var id = Untrusted.isId(first) ? first : "<id>";
    return Found.of(
            Check.PROPOSALS_WAITING,
            "%d proposed %s for a person to accept or withdraw"
                .formatted(count, count == 1 ? "ignore waits" : "ignores wait"))
        .at(new Place(Here.shown(directory.resolve(Ignores.PROPOSALS))))
        .fixedBy(
            new Fix(on("ignore --accept " + id, Baseline.ROOT), "or --remove, for each", true));
  }

  // ── an agent's notes ──

  /// A file with mutastic's notes for a coding agent, an older mutastic's.
  private record OldNotes(Path directory, Path file, InitCommand.Block block) {}

  /// Notes an older mutastic wrote, in the project's directory or its repository's top; and notes
  /// in an AGENTS.md whose CLAUDE.md doesn't read it.
  private void agentNotes() {
    var old = new ArrayList<OldNotes>();
    var seen = new LinkedHashSet<Path>();
    for (var at : noteDirectories()) {
      for (var name : List.of(InitCommand.AGENTS, InitCommand.CLAUDE)) {
        var file = at.resolve(name);
        var block = InitCommand.blockIn(file);
        if (block.isPresent()
            && seen.add(RealPath.of(file)) // CLAUDE.md is often a link to AGENTS.md
            && olderThan(block.get().version(), version)) {
          old.add(new OldNotes(at, file, block.get()));
        }
      }
      unread(at).ifPresent(this::add);
    }
    if (!old.isEmpty()) {
      add(oldNotes(old));
    }
  }

  /// Where an agent's notes are looked for: the project's directory, and its repository's top.
  private java.util.SequencedSet<Path> noteDirectories() {
    var directories = new LinkedHashSet<>(List.of(directory));
    Configuration.repository(directory).ifPresent(directories::add);
    return directories;
  }

  private Found oldNotes(List<OldNotes> old) {
    var first = old.getFirst();
    var name = first.file().getFileName().toString();
    return Found.of(
            Check.AGENT_NOTES_OLD,
            "%s has mutastic %s's agent notes, and this is %s"
                .formatted(name, first.block().version(), version))
        .at(new Place(Here.shown(first.file()), OptionalInt.of(first.block().line())))
        .saying(
            old.stream()
                .skip(1)
                .map(more ->
                    "%s has %s's".formatted(Here.shown(more.file()), more.block().version()))
                .toList())
        .fixedBy(
            Fix.run(
                inDirectory(
                    "init --agents --write" + (name.equals(InitCommand.AGENTS) ? "" : "=" + name),
                    first.directory())));
  }

  private static Optional<Found> unread(Path at) {
    if (InitCommand.blockIn(at.resolve(InitCommand.AGENTS)).isEmpty()
        || InitCommand.claudeReadsItsOwn(at.resolve(InitCommand.CLAUDE)).isEmpty()) {
      return Optional.empty();
    }
    return Optional.of(
        Found.of(
                Check.AGENT_NOTES_UNREAD,
                "Claude Code reads CLAUDE.md, which doesn't read the notes in AGENTS.md")
            .at(new Place(Here.shown(at.resolve(InitCommand.CLAUDE))))
            .fixedBy(new Fix("", "add a line to it: @AGENTS.md", false)));
  }

  private static final Pattern RELEASE =
      Pattern.compile("(?<major>\\d{1,6})\\.(?<minor>\\d{1,6})\\.(?<patch>\\d{1,6})");

  /// Whether release `one` came before release `other`: not when either isn't a release, as a build
  /// from source isn't.
  static boolean olderThan(String one, String other) {
    var first = RELEASE.matcher(one);
    var second = RELEASE.matcher(other);
    if (!first.matches() || !second.matches()) {
      return false;
    }
    for (var part : List.of("major", "minor", "patch")) {
      int order =
          Integer.compare(
              Integer.parseInt(first.group(part)), Integer.parseInt(second.group(part)));
      if (order != 0) {
        return order < 0;
      }
    }
    return false;
  }

  // ── the last run ──

  /// How a run's mutants fared, as its score counts them.
  private record Counts(int caught, int missed, int notCovered) {
    static Counts of(RunRecord record) {
      int caught = 0;
      int missed = 0;
      int notCovered = 0;
      for (var entry : record.results().values()) {
        if (entry.status().detected()) {
          caught++;
        } else if (entry.status() == Status.MISSED) {
          missed++;
        } else if (entry.status() == Status.NOT_COVERED) {
          notCovered++;
        }
      }
      return new Counts(caught, missed, notCovered);
    }

    int all() {
      return caught + missed + notCovered;
    }

    int uncaught() {
      return missed + notCovered;
    }

    /// These with tests that catch `more` of the mutants none reaches.
    Counts catching(int more) {
      return new Counts(caught + more, missed, notCovered - more);
    }

    boolean below(int threshold) {
      return 100.0 * caught < (double) threshold * all();
    }

    /// Whether `part` is at least a tenth of what wasn't caught: less isn't why a run is below its
    /// threshold.
    boolean matters(int part) {
      return part > 0 && part * 10 >= uncaught();
    }
  }

  /// What the last run says of the tests; when it ran.
  private Instant ofTheRun(RunRecord last, Path work) {
    // A run of some lines writes mutation.json too, and keeps no record: a report that isn't the
    // record's run says nothing of which files the whole run's misses are in.
    var report =
        ReportedRun.read(work.resolve("mutation.json"))
            .filter(each -> each.mutants() == last.results().size());
    var counts = Counts.of(last);
    var files = report.map(ReportedRun::files).orElse(List.of());
    if (counts.below(report.map(ReportedRun::threshold).orElse(Main.DEFAULT_THRESHOLD))) {
      if (counts.matters(counts.missed())) {
        add(weakTests(counts, files));
      }
      if (counts.matters(counts.notCovered())) {
        add(untestedCode(counts, report, work));
      }
    }
    baselineCaught(last);
    return report
        .flatMap(ReportedRun::startedAt)
        .orElseGet(() -> modified(work.resolve("last-run.tsv")));
  }

  private Found weakTests(Counts counts, List<SourceFile> files) {
    return Found.of(
            Check.WEAK_TESTS,
            "Your tests run this code but miss %d of the %d changes made to it"
                .formatted(counts.missed(), counts.caught() + counts.missed()))
        .in(worst(files, SourceFile::missed))
        .fixedBy(
            new Fix(on("next", module), "the one most worth a test, and the test to write", false));
  }

  private Found untestedCode(Counts counts, Optional<ReportedRun> report, Path work) {
    var files = report.map(ReportedRun::files).orElse(List.of());
    var html = work.resolve("mutation.html");
    var untested =
        Found.of(
                Check.UNTESTED_CODE,
                "No test reaches %d of the %d changes made"
                    .formatted(counts.notCovered(), counts.all()))
            .in(worst(files, SourceFile::notCovered))
            .opening(
                files.isEmpty() || !Files.isRegularFile(html)
                    ? Optional.empty()
                    : Optional.of(Here.shown(html)));
    return report
        .filter(run -> !run.untested().isEmpty())
        .map(run -> untested.fixedBy(new Fix("", firstToTest(counts, run), false)))
        .orElse(untested);
  }

  /// Where to start on code no test reaches: the functions with the most of it, until catching
  /// theirs would reach the run's threshold, and three at most. A run lists every line, and not
  /// which of them matter.
  private static String firstToTest(Counts counts, ReportedRun run) {
    int there = 0;
    var first = new ArrayList<String>();
    for (var function : run.untested().subList(0, Math.min(FIRST_TO_TEST, run.untested().size()))) {
      there += function.mutants();
      var place = function.path() + ":" + function.line();
      first.add(Untrusted.value(function.name()) + " at " + Untrusted.value(place));
      if (!counts.catching(there).below(run.threshold())) {
        break;
      }
    }
    var so =
        counts.catching(there).below(run.threshold())
            ? "%d of the %d are there".formatted(there, counts.notCovered())
            : "catching %s reaches the threshold of %d"
                .formatted(first.size() == 1 ? "its changes" : "their changes", run.threshold());
    var then = String.join(" and ", first.subList(1, first.size()));
    return "start with %s%s: %s"
        .formatted(first.getFirst(), then.isEmpty() ? "" : ", then " + then, so);
  }

  /// The files with any, the most first, then by name.
  private static List<SourceFile> worst(
      List<SourceFile> files, java.util.function.ToIntFunction<SourceFile> count) {
    return files.stream()
        .filter(file -> count.applyAsInt(file) > 0)
        .sorted(Comparator.comparingInt(count).reversed().thenComparing(SourceFile::path))
        .toList();
  }

  /// The baseline's misses that the last run caught: each is a hole a later change can fall into
  /// unseen, as the gate and `--fail-on-new` take it for an old one.
  private void baselineCaught(RunRecord last) {
    var caught =
        (int)
            Baseline.idsOf(directory, module).stream()
                .map(last.results()::get)
                .filter(entry -> entry != null && entry.status().detected())
                .count();
    if (caught > 0) {
      add(
          Found.of(Check.BASELINE_CAUGHT, Main.caughtNow(caught))
              .at(new Place(Here.shown(directory.resolve(Baseline.FILE))))
              .fixedBy(Fix.run(on("baseline --prune", module))));
    }
  }

  private static Instant modified(Path file) {
    try {
      return Files.getLastModifiedTime(file).toInstant();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /// No record here: a finding, unless it's a build of modules and one of them has one. What the
  /// waiting checks need.
  private String withoutARun() {
    if (module.equals(Baseline.ROOT)) {
      var run = ModuleRuns.find(tool, directory);
      if (run.isPresent()) {
        return "a module: " + on("doctor", run.get());
      }
    }
    add(
        Found.of(
                Check.NO_RUN,
                "There's no full run on record here, so nothing is known of the tests")
            .fixedBy(
                new Fix(
                    on("run", module),
                    "to see how long it would take first: " + on("mutants --estimate", module),
                    false)));
    return "a run";
  }

  // ── commands ──

  /// `mutastic <command>` on the project and `of`, one of its modules, as typed from here.
  private String on(String command, String of) {
    var words =
        Main.target(Path.of("").toAbsolutePath().normalize(), directory, of).stream()
            .map(Correction::quoted)
            .toList();
    return String.join(" ", joined("mutastic " + command, words));
  }

  private static List<String> joined(String command, List<String> words) {
    var all = new ArrayList<>(List.of(command));
    all.addAll(words);
    return all;
  }

  /// `mutastic <command>` in `at`, as typed from here.
  private static String inDirectory(String command, Path at) {
    var typed = Main.typed(at);
    return "mutastic " + command + (typed.isEmpty() ? "" : " " + Correction.quoted(typed));
  }
}
