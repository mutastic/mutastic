package io.mutastic.cli;

import io.mutastic.api.BuildTool;
import io.mutastic.api.Comparison;
import io.mutastic.api.FoldedConstant;
import io.mutastic.api.Listener;
import io.mutastic.api.MutantResult;
import io.mutastic.api.Policy;
import io.mutastic.api.Project;
import io.mutastic.api.PropertyTests;
import io.mutastic.api.RealPath;
import io.mutastic.api.Report;
import io.mutastic.api.Status;
import io.mutastic.engine.ClassSources;
import io.mutastic.engine.Engine;
import io.mutastic.engine.FlakyHistory;
import io.mutastic.engine.FlakyWatch;
import io.mutastic.engine.FoldedConstants;
import io.mutastic.engine.OperatorSet;
import io.mutastic.engine.RunRecord;
import io.mutastic.engine.RunRecords;
import io.mutastic.engine.RunTimes;
import io.mutastic.engine.Shard;
import io.mutastic.engine.TestTimes;
import io.mutastic.engine.tests.PropertyLibraries;
import io.mutastic.output.Correction;
import io.mutastic.output.Style;
import io.mutastic.report.AgentText;
import io.mutastic.report.Explanation;
import io.mutastic.report.FailOnNew;
import io.mutastic.report.GitHubActions;
import io.mutastic.report.Here;
import io.mutastic.report.Hint;
import io.mutastic.report.HumanText;
import io.mutastic.report.Invocation;
import io.mutastic.report.JsonEvents;
import io.mutastic.report.LeftOut;
import io.mutastic.report.LiveEvents;
import io.mutastic.report.MutantCommand;
import io.mutastic.report.MutantList;
import io.mutastic.report.NextText;
import io.mutastic.report.NotMutated;
import io.mutastic.report.OperatorDocs;
import io.mutastic.report.Queue;
import io.mutastic.report.ReportFiles;
import io.mutastic.report.Slept;
import io.mutastic.report.SourceView;
import io.mutastic.report.Untrusted;
import io.mutastic.report.Vocabulary;
import io.mutastic.worker.TestNames;
import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/// `mutastic`: mutation testing for a Java build, read through Gradle or Maven. `mutastic --help`
/// lists every command and option ([Help]), from the one place each option is declared ([Options]).
///
/// The result goes to stdout, progress to stderr. A full run writes report files and keeps its
/// results in the module's work directory (`build/mutastic` or `target/mutastic`), and the next
/// full run compares against them: with the code unchanged, a mutant that changed result names a
/// flaky test.
public final class Main {
  /// The score reaches the threshold, or with `--fail-on-new` no miss is new; for `verify`, the
  /// mutant is caught.
  static final int PASSED = 0;

  /// The score is below the threshold, or with `--fail-on-new` a miss is new; for `verify`, the
  /// mutant isn't caught.
  static final int FAILED = 1;

  /// A usage error, or a build mutastic couldn't read.
  static final int USAGE = 2;

  /// The tests fail without any mutant: before the mutants, or a test that caught one, run again
  /// after them.
  static final int TESTS_FAIL = 3;

  /// mutastic itself went wrong.
  static final int INTERNAL = 4;

  static final int DEFAULT_THRESHOLD = 80;

  /// `--tests-from=dependents`: every module that depends on the one run.
  static final String DEPENDENTS = "dependents";

  static final List<String> FORMATS =
      List.of("full", "brief", "concise", "grouped", "agent", "jsonl");

  /// The formats `explain` takes: its text, or its events.
  private static final List<String> EXPLAIN_FORMATS = List.of("full", "jsonl");

  /// The formats for people: they get each file's line as it finishes.
  private static final List<String> PEOPLE = List.of("full", "brief", "concise", "grouped");

  static final List<String> VOCABULARIES = List.of("plain", "classic");

  private static HumanText.Detail detail(String format) {
    return switch (format) {
      case "brief" -> HumanText.Detail.BRIEF;
      case "concise" -> HumanText.Detail.CONCISE;
      case "grouped" -> HumanText.Detail.GROUPED;
      default -> HumanText.Detail.FULL;
    };
  }

  private Main() {}

  /// Runs `mutastic` with `args`, the command line after its name, and exits with the status the
  /// command returns. Output for a pipe or a file is written in UTF-8.
  public static void main(String[] args) {
    var terminal = Terminal.current();
    System.exit(run(args, utf8(System.out, terminal), utf8(System.err, terminal), terminal));
  }

  /// Output for a pipe or a file in UTF-8 on every platform, as agents, JSON readers and the other
  /// edition write it. Windows would write it in its legacy code page, which has no `✓`. A terminal
  /// keeps its own encoding, which is the one it shows, with an ASCII stand-in for what that can't
  /// show: a Windows console not set to UTF-8 would otherwise show `?`.
  private static PrintStream utf8(PrintStream stream, Terminal terminal) {
    if (stream.charset().equals(StandardCharsets.UTF_8)) {
      return stream;
    }
    return terminal.interactive()
        ? StandIns.over(stream)
        : new PrintStream(stream, true, StandardCharsets.UTF_8);
  }

  static int run(String[] args, PrintStream out, PrintStream err, Terminal terminal) {
    var answered = answeredWithoutRunning(List.of(args), out, err);
    if (answered.isPresent()) {
      return answered.getAsInt();
    }
    try {
      var parsed = Command.parse(args);
      if (parsed.subcommand() == Subcommand.INIT) {
        return InitCommand.run(parsed, List.of(args), out, err);
      }
      if (parsed.subcommand() == Subcommand.DOCTOR) {
        return DoctorCommand.run(enclosing(parsed), out, terminal);
      }
      var command = AtFiles.onItsModule(enclosing(parsed));
      return nothingToGate(command) ? PASSED : run(command, out, err, terminal);
    } catch (RuntimeException e) {
      var failure = Failure.of(e, List.of(args), terminal.env());
      // A build's or a test's output comes with it: escaped, a line at a time. Its logs are named
      // as typed from here, and linked, after the escaping, which would undo the links.
      err.print(Here.logs(Untrusted.escapeLines(failure.said()), linked(List.of(args), terminal)));
      if (forAgents(List.of(args), terminal)) {
        new LiveEvents(out).runFailed(failure.event(typedDirectory(List.of(args))));
      }
      return failure.exit();
    }
  }

  /// Plain text, with file links when `--hyperlinks` (the last one given) or the terminal says so,
  /// read from the arguments alone: a failure can come before they're parsed, or from parsing them.
  private static Style linked(List<String> args, Terminal terminal) {
    var choice = "auto";
    var own = BuildArgs.own(args);
    for (int at = 0; at < own.size(); at++) {
      if (own.get(at).startsWith("--hyperlinks=")) {
        choice = own.get(at).substring("--hyperlinks=".length());
      } else if (own.get(at).equals("--hyperlinks") && at + 1 < own.size()) {
        choice = own.get(at + 1);
      }
    }
    return terminal.links(choice) ? Style.PLAIN.withLinks() : Style.PLAIN;
  }

  /// The directory the command line names, as typed, `.` when it names none: read as a command is,
  /// or, from a line that isn't one, its first word that could be a directory.
  private static String typedDirectory(List<String> args) {
    try {
      return Command.parse(args.toArray(String[]::new)).directory().toString();
    } catch (RuntimeException e) {
      return BuildArgs.own(args).stream()
          .skip(Subcommand.at(args).map(command -> Subcommand.length(args)).orElse(1))
          .filter(arg -> !arg.startsWith("-") && !arg.startsWith(":"))
          .filter(arg -> !arg.matches("m[0-9a-f]{8}(,m[0-9a-f]{8})*"))
          .findFirst()
          .orElse(".");
    }
  }

  /// Whether stdout is an agent's or a program's, `--format=agent` or `jsonl`, as the command line
  /// asked (a format it doesn't have is no answer) or else the environment: then a failure is an
  /// event there too, its last. Not for a hook, whose stdout is its answer in the agent's own form.
  private static boolean forAgents(List<String> typed, Terminal terminal) {
    var args = BuildArgs.own(typed);
    if (args.stream().anyMatch(arg -> arg.startsWith("--hook"))) {
      return false;
    }
    var format =
        java.util.stream.IntStream.range(0, args.size())
            .mapToObj(at ->
                args.get(at).startsWith("--format=")
                    ? Optional.of(args.get(at).substring("--format=".length()))
                    : args.get(at).equals("--format") && at + 1 < args.size()
                        ? Optional.of(args.get(at + 1))
                        : Optional.<String>empty())
            .flatMap(Optional::stream)
            .filter(FORMATS::contains)
            .reduce((first, last) -> last)
            .orElseGet(terminal::defaultFormat);
    return format.equals("agent") || format.equals("jsonl");
  }

  /// The command on the build its directory is in, when the directory is below a build's own (its
  /// `src`, say) and names no module: the build, or the Maven module, that directory belongs to, as
  /// the Rust edition runs the package a directory is in. The top of a build of modules is then
  /// refused as it is when named, with the module commands to run. A build plugin names its build.
  private static Command enclosing(Command command) {
    if (!command.module().equals(":") || command.setup().isPresent()) {
      return command;
    }
    var directory = command.directory().toAbsolutePath().normalize();
    return BuildTools.enclosing(directory)
        .map(address -> command.on(typedPath(address.directory()), address.module()))
        .orElse(command);
  }

  /// A directory as it would be typed from where mutastic runs: relative when one is inside the
  /// other, `..`, and `.` for here.
  private static Path typedPath(Path directory) {
    var here = RealPath.of(Path.of(""));
    var real = RealPath.of(directory);
    if (real.equals(here)) {
      return Path.of(".");
    }
    return here.startsWith(real) || real.startsWith(here) ? here.relativize(real) : directory;
  }

  /// A hook runs in whatever project the agent is in. Where mutastic reads no build, there's
  /// nothing to gate: the hook says nothing and the agent goes on, so a plugin needn't know which
  /// builds mutastic reads. Run by a person, the same command says what's wrong.
  private static boolean nothingToGate(Command command) {
    return command.subcommand().gate()
        && !command.gating().hook().isEmpty()
        && BuildTools.find(command.directory().toAbsolutePath().normalize()).isEmpty();
  }

  private static int run(Command command, PrintStream out, PrintStream err, Terminal terminal) {
    var directory = command.directory().toAbsolutePath().normalize();
    noBaselineToFailOn(command, directory);
    var tool = BuildArgs.on(BuildTools.of(directory), command, directory, terminal.env());
    tool.checkModule(directory, command.module(), typed(directory));
    var nothingToDo = nothingToDo(command, directory);
    if (nothingToDo.isPresent()) {
      err.print(nothingToDo.get());
      return FAILED;
    }
    if (command.subcommand() == Subcommand.GATE_CHECK
        && Gate.State.read(workPath(tool, directory, command.module(), command.suite()))
            .isEmpty()) {
      return noGateOpen(command, err);
    }
    var lock = WorkLock.hold(tool.workDirectory(directory, command.module()), err);
    try (var output = output(command, out, err, terminal)) {
      return held(command, output, tool, terminal);
    } catch (Engine.BaselineFailed e) {
      throw wayPast(rerun(e, command, tool, directory), agent(command, terminal));
    } finally {
      lock.close();
    }
  }

  /// A command with nothing to do, refused before the build is read: `baseline` with one there
  /// already, or `--prune` with none; `ignore --accept` of a mutant that isn't proposed, or
  /// `--remove` of one neither ignored nor proposed. Said on stderr, as stdout holds only results.
  private static Optional<String> nothingToDo(Command command, Path directory) {
    boolean prune = command.ignore().map(Ignoring::prune).orElse(false);
    if (command.subcommand() == Subcommand.BASELINE && prune && !Baseline.exists(directory)) {
      return Optional.of(
          "mutastic: there's no baseline to prune: `mutastic baseline` writes one\n");
    }
    if (command.subcommand() == Subcommand.BASELINE
        && !prune
        && Baseline.modules(directory).contains(command.module())) {
      return Optional.of(baselineAlready(command.module()));
    }
    if (command.subcommand() != Subcommand.IGNORE || prune) {
      return Optional.empty();
    }
    var where =
        new IgnoreCommand.Where(
            directory,
            new SourceView(directory, List.of()).withInvocation(invocation(command, directory)),
            shown(directory.resolve(Ignores.FILE)));
    return IgnoreCommand.nothingToDo(command.ignore().get(), command.only().getFirst(), where);
  }

  /// `baseline` of a module the baseline holds already: it's never taken again, as taking in new
  /// misses would hide them.
  private static String baselineAlready(String module) {
    var which =
        module.equals(Baseline.ROOT)
            ? "there's a baseline already, in %s.".formatted(Baseline.FILE)
            : "the baseline in %s has %s's mutants already.".formatted(Baseline.FILE, module);
    var prune =
        module.equals(Baseline.ROOT) ? "mutastic baseline --prune" : "mutastic baseline %s --prune";
    return ("mutastic: %s `%s` drops its mutants the tests catch now; it's never rewritten to"
            + " take in new misses, which would hide them\n")
        .formatted(which, prune.formatted(module));
  }

  /// `gate check` with no task open: a hooked agent may stop, and says nothing; a person is told
  /// how to open one.
  private static int noGateOpen(Command command, PrintStream err) {
    if (!command.gating().hook().isEmpty()) {
      return PASSED;
    }
    err.print("mutastic gate: none open here: `mutastic gate open` starts one\n");
    return USAGE;
  }

  /// The tests failing with no mutant in, ending in the build's command that runs the first alone:
  /// the first a build can name, a test or a class. An engine's own unique id it can't.
  private static Engine.BaselineFailed rerun(
      Engine.BaselineFailed failed, Command command, BuildTool tool, Path directory) {
    var named = failed.failing().stream().filter(test -> !test.startsWith("[")).findFirst();
    if (named.isEmpty()) {
      return failed;
    }
    var request =
        new BuildTool.Request(
            directory,
            command.module(),
            tool.workDirectory(directory, command.module()),
            typed(directory),
            command.suite());
    return tool.testCommand(request, named.get()).map(failed::endingIn).orElse(failed);
  }

  /// What an agent is told of tests failing with no mutant in, in place of the way past them.
  static final String AGENT_WAY_PAST =
      "Find out whether the change or the test is wrong. Don't leave the test out yourself: tell"
          + " the person, or propose leaving it out under exclude-tests: in mutastic.yaml with its"
          + " reason, for them to decide.";

  /// Whether the run's output is the agent format.
  private static boolean agent(Command command, Terminal terminal) {
    return command.format().orElse(terminal.defaultFormat()).equals("agent");
  }

  /// The red baseline `red`, with a line for each name the run was told to leave out that named
  /// none of its tests: they ran, so it's said (decision 28).
  private static Engine.BaselineFailed withLeftOutNothing(Engine.BaselineFailed red) {
    var failed = red;
    for (var none : red.unmatched()) {
      failed =
          failed.then(
              "left out nothing: " + io.mutastic.report.AgentText.unmatched(none, red.project()));
    }
    return failed;
  }

  /// The tests failing with no mutant in, ending in the way past them: for a person, leaving each
  /// out with a reason, or for this run; never on its own, as stopping is the default. An agent is
  /// never offered it, as a test left out may be a broken one hidden: it's told to find out which
  /// is wrong, and leave that call to the person.
  static Engine.BaselineFailed wayPast(Engine.BaselineFailed red, boolean agent) {
    var failed = withLeftOutNothing(red);
    var names =
        failed.failing().stream()
            .filter(test -> !test.startsWith("["))
            .map(Main::asLeftOut)
            .distinct()
            .toList();
    if (!failed.code().equals("red-baseline") || names.isEmpty()) {
      return failed;
    }
    if (agent) {
      return failed.then(AGENT_WAY_PAST);
    }
    boolean one = names.size() == 1;
    return failed.then(
        ("To run without %s until %s fixed, list %s under exclude-tests: in mutastic.yaml with a"
                + " reason, or for this run add --exclude-tests=%s")
            .formatted(
                one ? "it" : "them",
                one ? "it's" : "they're",
                one ? "it" : "them",
                String.join(",", names)));
  }

  /// `PricingTest#bigOrders`, as `--exclude-tests` takes the test `com.example.PricingTest
  /// #bigOrders(int)`: its class by name, and its method with every overload; a class as a whole by
  /// its name.
  static String asLeftOut(String test) {
    int hash = test.indexOf('#');
    var className = hash < 0 ? test : test.substring(0, hash);
    var method = hash < 0 ? "" : test.substring(hash).replaceFirst("\\(.*$", "");
    return className.substring(className.lastIndexOf('.') + 1) + method;
  }

  /// `--fail-on-new` with no baseline to tell new misses from: every miss would be new, or none,
  /// and either would be a guess. Said before the build is read.
  private static void noBaselineToFailOn(Command command, Path directory) {
    if (command.failOnNew() && !Baseline.exists(directory)) {
      throw new UsageException(
          "no-baseline",
          ("--fail-on-new needs a baseline to tell new misses from, and %s has no %s:"
                  + " `mutastic baseline` writes one, to commit")
              .formatted(directory, Baseline.FILE));
    }
  }

  /// A run, holding its module's work directory: see [WorkLock].
  private static int held(Command command, Output output, BuildTool tool, Terminal terminal) {
    // Shares that can't be put together are refused before the build is read.
    var shares = command.fromShards().map(directory -> Shares.read(directory, version()));
    var progress = output.progress();
    sendEvents(command, output, terminal.env());
    progress.started(version(), tool.name());
    if (!command.failOnNew()) {
      progress.redBelow(command.threshold());
    }
    var prepared = prepare(command, tool, progress);
    if (command.subcommand() == Subcommand.MUTANTS) {
      return listed(command, prepared, output, terminal);
    }
    var human = humanText(command, output, prepared.sources());
    showFileLines(command, output, human, prepared);
    progress.nameMutants(human::running);
    var engine = engineFor(command, prepared);
    var options = onTheLines(prepared, engine, options(command, terminal, prepared));
    var passes = new Passes(engine, options, progress, tool, shares);
    int exit = ran(new Gated(command, prepared, passes, output, terminal));
    propertyNote(command, prepared, output.err());
    return exit;
  }

  /// The command run: a gate's, one of some mutants', or `run`'s.
  private static int ran(Gated run) {
    var command = run.command();
    if (command.subcommand() != Subcommand.RUN) {
      return command.subcommand().gate()
          ? gated(run)
          : single(command, run.prepared(), run.passes(), run.output());
    }
    return fullRun(command, run.prepared(), run.passes(), run.output());
  }

  /// The note a run ends with when the project's property tests use a framework mutastic can't
  /// seed, on stderr in every format: a mutant only some of their inputs catch can flip from run to
  /// run. Not for shares put back together, which run no test.
  private static void propertyNote(Command command, Prepared prepared, PrintStream err) {
    if (command.fromShards().isEmpty()) {
      PropertyLibraries.of(prepared.project())
          .flatMap(PropertyTests::note)
          .ifPresent(note -> err.print(note + "\n"));
    }
  }

  /// With `--at`, the options for only the mutants on its lines, of those the run would have: under
  /// its operators, and with `--since` on the change. Lines with none on them are refused.
  private static Engine.Options onTheLines(
      Prepared prepared, Engine engine, Engine.Options options) {
    if (prepared.at().isEmpty()) {
      return options;
    }
    var found = engine.find(prepared.project(), options).all();
    var on = AtMutants.on(prepared.at(), found, prepared.sources());
    return options.among(
        on.stream().map(io.mutastic.api.Mutant::id).collect(java.util.stream.Collectors.toSet()));
  }

  /// The engine a run runs on, logging to the module's work directory and keeping its tests' times
  /// there when it's `run`.
  private static Engine engineFor(Command command, Prepared prepared) {
    var log = prepared.work().resolve("worker.log");
    return new Engine(workerJar(), log, timesOf(command, prepared));
  }

  /// Where a run keeps what its coverage pass measured, for `mutants` to estimate by: `run`'s only.
  /// The engine keeps it only from a whole run, as a part measures only its part.
  private static Optional<Path> timesOf(Command command, Prepared prepared) {
    return command.subcommand() == Subcommand.RUN
        ? Optional.of(TestTimes.file(prepared.work()))
        : Optional.empty();
  }

  /// A run that mutates nothing and runs every test, quietly.
  private static final List<String> COUNTING =
      List.of(
          "--since=HEAD", "--force-coverage", "--report=none", "--progress=none", "--format=jsonl");

  /// The command line of [#countCases].
  private static List<String> countingArgs(
      Path project, String module, String suite, Optional<List<String>> buildArguments) {
    var args = new ArrayList<>(List.of("run", project.toString()));
    if (!module.equals(":")) {
      args.add(module);
    }
    args.addAll(COUNTING);
    var words = new ArrayList<>(withSuite(args, suite));
    buildArguments.ifPresent(given -> {
      words.add(BuildArgs.START);
      words.addAll(given);
    });
    return words;
  }

  /// The test cases a run of `project` runs and skips, with no mutant: what [GateCount] counts at a
  /// gated task's start, in a process of its own.
  static int[] countCases(
      Path project, String module, String suite, Optional<List<String>> buildArguments) {
    var words = countingArgs(project, module, suite, buildArguments);
    var command = enclosing(Command.parse(words.toArray(String[]::new)));
    var terminal = Terminal.current();
    var tool = BuildArgs.on(BuildTools.of(project), command, project, terminal.env());
    var nowhere =
        new PrintStream(java.io.OutputStream.nullOutputStream(), true, StandardCharsets.UTF_8);
    try (var output = output(command, nowhere, nowhere, terminal)) {
      var progress = output.progress();
      var prepared = prepare(command, tool, progress);
      var engine = new Engine(workerJar(), prepared.work().resolve("worker.log"));
      var heard = new HeardCoverage(progress);
      new Passes(engine, options(command, terminal, prepared), progress, tool, Optional.empty())
          .run(command, prepared, heard);
      var pass = heard.pass.orElseThrow(() -> new IllegalStateException("no test ran"));
      return new int[] {pass.cases(), pass.skippedCases()};
    }
  }

  /// `mutants`: every mutant a run would have, a line each, found in the built classes with no test
  /// run.
  private static int listed(Command command, Prepared prepared, Output output, Terminal terminal) {
    var engine = new Engine(workerJar(), prepared.work().resolve("worker.log"));
    var listing = new Listing(command, prepared, engine, terminal);
    var notes =
        command.estimate()
            ? measuredEstimates(listing, output.progress())
            : recordedEstimate(listing);
    var every = listing.find(command);
    var found =
        prepared.at().isEmpty() ? every : AtMutants.on(prepared.at(), every, prepared.sources());
    var folded = prepared.at().isEmpty() ? listing.folded() : List.<FoldedConstant>of();
    output.progress().finished();
    output.out().print(new MutantList(prepared.sources()).of(found, notes));
    // What wasn't mutated is counted over the module, not the lines `--at` asked for.
    NotMutated.constants(folded).ifPresent(line -> output.out().print(line + "\n"));
    return PASSED;
  }

  /// Progress of the coverage pass of `mutants --estimate`: its line, and nothing of mutants run,
  /// as it runs none.
  private static final class Measuring extends ForwardingListener {
    private final Progress progress;

    Measuring(Progress progress) {
      super(progress);
      this.progress = progress;
    }

    @Override
    public void coverageFinished(io.mutastic.api.CoveragePass pass) {
      progress.measured(pass);
    }
  }

  /// What `mutants` lists with, and finds the mutants of a set by.
  private record Listing(Command command, Prepared prepared, Engine engine, Terminal terminal) {
    /// The mutants `under` finds: its operators, or the project's.
    List<io.mutastic.api.Mutant> find(Command under) {
      return engine.find(prepared.project(), options(under, terminal, prepared)).all();
    }

    /// What javac and kotlinc work out in the module's code, by the command's operators (decision
    /// 82).
    List<FoldedConstant> folded() {
      return FoldedConstants.in(prepared.project(), options(command, terminal, prepared).policy());
    }

    /// The command under the project's own operators, as a run without `--operators` has them.
    Command configured() {
      return command.withOperators(List.of());
    }

    Estimates estimates() {
      return new Estimates(ids -> setNamed(ids, command, prepared));
    }

    /// The code and operators the project has now, to judge a record by.
    Estimates.Now now() {
      return new Estimates.Now(
          RunRecord.classesOf(prepared.project()), operatorIds(policy(configured(), prepared)));
    }
  }

  /// With `--operators`, what the set adds to the tests' time by the record a run kept; without,
  /// nothing, so a plain listing is as it always was. Never runs anything.
  private static List<String> recordedEstimate(Listing listing) {
    if (listing.command().operators().isEmpty()) {
      return List.of();
    }
    var recorded = TestTimes.read(TestTimes.file(listing.prepared().work()));
    var listed = listing.find(listing.command());
    return List.of(listing.estimates().of(recorded, listing.now(), listed));
  }

  /// `--estimate`: a coverage pass over every class with a mutant, kept as the project's record,
  /// then what each named set's mutants would take by it.
  private static List<String> measuredEstimates(Listing listing, Progress progress) {
    var times = measuredTimes(listing, progress);
    times.write(TestTimes.file(listing.prepared().work()));
    var estimates = listing.estimates();
    var command = listing.command();
    return Stream.of("defaults", "stronger", "all")
        .map(set -> estimates.ofSet(times, set, listing.find(command.withOperators(List.of(set)))))
        .toList();
  }

  /// The coverage pass of `--estimate`, over every class with a mutant under any operator, as a
  /// record of the project's own operators and their mutants.
  private static TestTimes measuredTimes(Listing listing, Progress progress) {
    var prepared = listing.prepared();
    var everyOperator = listing.command().withOperators(List.of("all"));
    var measured =
        listing
            .engine()
            .measure(
                prepared.project(),
                options(everyOperator, listing.terminal(), prepared),
                new Measuring(progress));
    var now = listing.now();
    var base =
        listing.find(listing.configured()).stream()
            .map(io.mutastic.api.Mutant::id)
            .collect(Collectors.toSet());
    var at = java.time.Instant.now();
    return new TestTimes(TestTimes.COVERAGE_PASS, at, now.operators(), now.code(), base, measured);
  }

  /// Where `run`'s live events go as it runs: stdout with `--format=jsonl`, a `progress` event on
  /// the heartbeat's cadence; and the file `MUTASTIC_EVENTS` names, one every second, which the
  /// Gradle plugin reads to show the run in its own progress line. A file that can't be written to
  /// is left out, as the plugin falls back to the heartbeat's lines.
  private static void sendEvents(Command command, Output output, Map<String, String> env) {
    if (command.subcommand() != Subcommand.RUN) {
      return;
    }
    if (output.format().equals("jsonl")) {
      output.progress().sendEvents(new LiveEvents(output.out()));
    }
    var file = env.getOrDefault("MUTASTIC_EVENTS", "");
    if (file.isBlank()) {
      return;
    }
    try {
      var appending =
          Files.newOutputStream(
              Path.of(file), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
      output
          .progress()
          .sendEvents(
              new LiveEvents(new PrintStream(appending, true, StandardCharsets.UTF_8)),
              Duration.ofSeconds(1));
    } catch (IOException e) {
      // no file to write to: the plugin shows the heartbeat's lines instead
    }
  }

  /// The run, saying what became of each test watched since an earlier run named it likely flaky
  /// (decision 27). A full run of the module, or the `--from-shards` merge, keeps the watch it
  /// leaves; a share or a run of some mutants confirms against it and leaves it as it was.
  private static Tested watched(Command command, Prepared prepared, Tested tested) {
    var watch = new FlakyWatch(prepared.work());
    var before = watch.read();
    var leftOut = LeftOut.names(prepared.leftOut());
    var report = tested.report();
    boolean keeps =
        command.shard().isEmpty()
            && !command.partial()
            && report.scope().isEmpty()
            && (report.testsRan() || command.fromShards().isPresent());
    if (!keeps) {
      return new Tested(
          report.withWatched(FlakyWatch.unchanged(before, report, leftOut)), tested.otherTests());
    }
    var after = FlakyWatch.after(before, report, leftOut);
    if (!after.watch().equals(before)) {
      watch.write(after.watch());
    }
    return new Tested(report.withWatched(after.watched()), tested.otherTests());
  }

  /// `run`: every mutant, or with `--shard` a share of them, or with `--from-shards` the shares'
  /// results put together; then the result, its record and its reports.
  private static int fullRun(Command command, Prepared prepared, Passes passes, Output output) {
    var judged = judgedOnNew(command, prepared);
    var display = display(command, prepared, output, judged);
    command.shard().ifPresent(shard -> Shares.forget(shareEvents(prepared, shard)));
    var listener = planning(command, prepared, output, display.listener());
    var tested = watched(command, prepared, passes.run(command, prepared, listener));
    passes.progress().checking(RECORDING, 0, 0);
    var kept = kept(command, prepared, tested, judged);
    passes.progress().finished();
    display.printer().print(tested.report(), kept.comparison(), kept.written(), kept.writing());
    toGitHub(command, prepared, output.github(), tested.report());
    baselineNote(command, prepared, tested.report(), output);
    reportsLeftOut(command, output.err());
    return exitCode(command, tested.report(), judged);
  }

  /// With `--only` or `--at`, the reports `--report` named aren't written, and a note on stderr
  /// says why, so one asked for isn't missed in silence. A note, not a failure: the run's exit code
  /// is its own.
  private static void reportsLeftOut(Command command, PrintStream err) {
    if (command.partial() && command.extras().reportsNamed()) {
      err.print(reportsLeftOutWith(command.only().isEmpty() ? "--at" : "--only") + "\n");
    }
  }

  /// What a run with `--only` says of the reports `--report` named, as the Rust edition says it.
  static final String REPORTS_LEFT_OUT = reportsLeftOutWith("--only");

  /// What a run of some mutants, chosen by `option`, says of the reports `--report` named.
  static String reportsLeftOutWith(String option) {
    return ("note: --report is left out with %s: a run of some mutants writes no reports, as it says"
            + " nothing about the rest; run without %s to write them")
        .formatted(option, option);
  }

  /// What progress calls writing the run's record and reports.
  private static final String RECORDING = "writing the record and reports";

  /// With `--fail-on-new`, the run judged on the misses the project's baseline doesn't hold. A
  /// share's are judged against it as the whole run's are, and a run made of shares judges the
  /// whole.
  private static Optional<FailOnNew> judgedOnNew(Command command, Prepared prepared) {
    return command.failOnNew()
        ? Optional.of(
            new FailOnNew(
                Baseline.ids(prepared.directory()),
                Baseline.timeouts(prepared.directory()),
                command.floor()))
        : Optional.empty();
  }

  /// On GitHub Actions, an annotation on each of the first misses and the job's summary: see
  /// [GitHubActions].
  private static void toGitHub(Command command, Prepared prepared, GitHubRun run, Report report) {
    if (!run.on()) {
      return;
    }
    var actions = new GitHubActions(prepared.directory(), prepared.sources());
    actions.annotations(report).forEach(run.err()::println);
    var judged = judgedOnNew(command, prepared);
    run.summary()
        .ifPresent(
            file -> appendSummary(file, actions.summary(report, command.threshold(), judged)));
  }

  /// Adds to the job summary's file, which other steps write to as well.
  private static void appendSummary(java.nio.file.Path file, String markdown) {
    try {
      Files.writeString(
          file,
          markdown + "\n",
          java.nio.file.StandardOpenOption.CREATE,
          java.nio.file.StandardOpenOption.APPEND);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /// `baseline`: every mutant no test catches, written for the project to commit; or with
  /// `--prune`, the baseline's mutants the tests catch now dropped. Never rewritten whole once
  /// there, as taking in new misses would hide them.
  private static int baseline(Command command, Prepared prepared, Passes passes, Output output) {
    var directory = prepared.directory();
    boolean prune = command.ignore().map(Ignoring::prune).orElse(false);
    var operators = String.join(",", chosenOperators(command, prepared));
    if (prune) {
      underTheBaselinesOperators(directory, operators);
    } else if (Baseline.exists(directory)) {
      alikeWithTheBaselinesModules(directory, operators, command.module());
    }
    var report = passes.run(command, prepared, passes.progress()).report();
    passes.progress().finished();
    if (!prune && heldAlready(directory, report)) {
      output.err().print(baselineAlready(command.module()));
      return FAILED;
    }
    output
        .out()
        .print(
            (prune
                    ? pruned(directory, command.module(), report)
                    : baselined(prepared, operators, command.module(), report))
                + "\n");
    return PASSED;
  }

  /// A module is added to a baseline only under the operators its other modules were taken under:
  /// pruned under those, a mutant only this run's operators make would look gone.
  private static void alikeWithTheBaselinesModules(
      Path directory, String operators, String module) {
    var taken = Baseline.operators(directory);
    if (taken.isPresent() && !taken.get().equals(operators)) {
      throw new ConfigException(
          ("the baseline was taken under operators: %s, and this run chooses %s: take %s's"
                  + " under %s too, so the baseline's modules are taken alike")
              .formatted(taken.get(), operators, module, taken.get()));
    }
  }

  /// Whether the baseline holds a mutant of the run's already: one of its modules taken before they
  /// were listed, under another name.
  private static boolean heldAlready(Path directory, Report report) {
    var held = Baseline.ids(directory);
    held.addAll(Baseline.timeouts(directory));
    return report.results().stream().anyMatch(result -> held.contains(result.mutant().id()));
  }

  /// A baseline is pruned only under the operators it was taken under: a mutant only those make
  /// would look gone under others, and be dropped.
  private static void underTheBaselinesOperators(Path directory, String operators) {
    var taken = Baseline.operators(directory);
    if (taken.isPresent() && !taken.get().equals(operators)) {
      throw new ConfigException(
          ("the baseline was taken under operators: %s, and this run chooses %s, so a mutant"
                  + " only the baseline's operators make would look gone: prune it under %s, or"
                  + " take it again")
              .formatted(taken.get(), operators, taken.get()));
    }
  }

  /// The operators a run chooses, as it chose them: the command's `--operators`, else
  /// `mutastic.yaml`'s `operators:`, else the defaults.
  private static List<String> chosenOperators(Command command, Prepared prepared) {
    if (!command.operators().isEmpty()) {
      return command.operators();
    }
    var configured =
        Configuration.read(
            Configuration.nearest(prepared.project().workingDirectory(), prepared.directory()));
    return configured.operators().isEmpty() ? List.of("defaults") : configured.operators();
  }

  private static String pruned(Path directory, String module, Report report) {
    int dropped = Baseline.prune(directory, caughtNow(report, prunable(directory, module, report)));
    return "mutastic: %s, and %s dropped from %s"
        .formatted(caughtNow(dropped), dropped == 1 ? "is" : "are", Baseline.FILE);
  }

  /// `1 of the baseline's mutants is caught now`, `2 of the baseline's mutants are caught now`.
  static String caughtNow(int count) {
    return "%d of the baseline's mutants %s caught now".formatted(count, count == 1 ? "is" : "are");
  }

  private static String baselined(
      Prepared prepared, String operators, String module, Report report) {
    boolean adding = Baseline.exists(prepared.directory());
    // The mutants that timed out too, which a faster machine may finish uncaught (decision 85).
    var taken = Baseline.Taken.of(report.results(), prepared.sources());
    var entries = taken.missed();
    Baseline.write(prepared.directory(), operators, module, taken);
    int size = entries.size();
    var mutants = size == 1 ? "mutant" : "mutants";
    var verb = size == 1 ? "is" : "are";
    var said =
        adding
            ? "%d %s of %s no test catches %s added to %s"
                .formatted(size, mutants, module, verb, Baseline.FILE)
            : "%d %s no test catches %s in %s".formatted(size, mutants, verb, Baseline.FILE);
    return ("mutastic: %s: commit it. A miss that isn't in it is new: the gate holds only new"
            + " misses, and next offers them first")
        .formatted(said);
  }

  /// The baseline's mutants a run of `module` can tell are caught or gone: the run's own, and those
  /// the baseline says are `module`'s. Another module's are none of its business.
  private static java.util.Set<String> prunable(Path directory, String module, Report report) {
    var held = Baseline.ids(directory);
    var prunable = new java.util.HashSet<>(Baseline.idsOf(directory, module));
    report.results().stream()
        .map(result -> result.mutant().id())
        .filter(held::contains)
        .forEach(prunable::add);
    return prunable;
  }

  /// The baseline's mutants a run doesn't find uncaught: caught now, ignored, or gone with their
  /// code.
  private static java.util.Set<String> caughtNow(Report report, java.util.Set<String> baseline) {
    var uncaught = Passes.uncaught(report);
    return baseline.stream()
        .filter(id -> !uncaught.contains(id))
        .collect(java.util.stream.Collectors.toSet());
  }

  /// After a full run, how many of the baseline's mutants it found caught: they can be pruned.
  private static void baselineNote(
      Command command, Prepared prepared, Report report, Output output) {
    var baseline = prunable(prepared.directory(), command.module(), report);
    var taken = Baseline.operators(prepared.directory());
    if (baseline.isEmpty()
        // Under other operators, a mutant only the baseline's make would look caught: not counted.
        || taken
            .filter(set -> !set.equals(String.join(",", chosenOperators(command, prepared))))
            .isPresent()
        || report.scope().isPresent()
        || command.partial()
        || output.format().equals("jsonl")) {
      return;
    }
    int caught = caughtNow(report, baseline).size();
    if (caught > 0) {
      output
          .out()
          .printf(
              "note: %s: `mutastic baseline --prune` drops %s\n",
              caughtNow(caught), caught == 1 ? "it" : "them");
    }
  }

  /// `next`: the head of the queue, or with `--top` the first few, as the format has them. Exits 1
  /// while something is queued, so a loop can run it until it's done. A mutant proposed for
  /// ignoring waits on a person, not a test: it's counted, not queued.
  private static int next(Command command, Prepared prepared, Passes passes, Output output) {
    var human = humanText(command, output, prepared.sources());
    var legacy = Baseline.ids(prepared.directory());
    var proposed = proposedIds(prepared.directory());
    var queue = queued(command, prepared, passes).map(report -> Queue.of(report, legacy, proposed));
    passes.progress().finished();
    var shown = queue.orElseGet(() -> Queue.empty(legacy));
    var project = prepared.project().name();
    var text = new NextText(prepared.sources(), human, output.style(), output.words());
    switch (output.format()) {
      case "jsonl" ->
          new JsonEvents(
                  output.out(),
                  prepared.sources(),
                  command.threshold(),
                  Optional.empty(),
                  operatorDocs())
              .next(shown, command.top());
      case "agent" -> output.out().print(text.agent(shown, project));
      default -> output.out().print(text.human(shown, project, command.top()));
    }
    return shown.isEmpty() ? PASSED : FAILED;
  }

  /// The run `next` ranks: while the code under test, the operators, the scope and mutastic are as
  /// they were, only the mutants the last `next` left uncaught, since a test written since can only
  /// catch some of them; every mutant otherwise. Empty when the last left none, as nothing can have
  /// made a new one. A pass over every mutant is kept as the last run, as `run`'s is: `explain`
  /// reads it.
  private static Optional<Report> queued(Command command, Prepared prepared, Passes passes) {
    var key = nextKey(command, prepared);
    var last = NextRun.read(prepared.work(), key);
    if (last.isPresent() && last.get().queued().isEmpty()) {
      return Optional.empty();
    }
    var run =
        last.map(found ->
                new Passes(
                    passes.engine(),
                    passes.options().among(found.queued()),
                    passes.progress(),
                    passes.tool(),
                    Optional.empty()))
            .orElse(passes);
    var tested = run.run(command, prepared, passes.progress());
    var report = tested.report();
    if (last.isEmpty() && report.testsRan()) {
      recorded(command, prepared, report, tested.otherTests());
    }
    new NextRun(key, Passes.uncaught(report)).write(prepared.work());
    return Optional.of(report);
  }

  /// What a queue was found under: the code under test, the operators, the scope and mutastic.
  private static String nextKey(Command command, Prepared prepared) {
    return NextRun.keyOf(
        RunRecord.classesOf(prepared.project()),
        operatorIds(policy(command, prepared)),
        command.since().orElse("-") + prepared.built(),
        RunRecord.toolOf(List.of(codeSource(Engine.class), workerJar())));
  }

  /// A command but `run` and `gate`: `next` and `baseline` over the module, or one mutant's.
  private static int single(Command command, Prepared prepared, Passes passes, Output output) {
    return switch (command.subcommand()) {
      case NEXT -> next(command, prepared, passes, output);
      case BASELINE -> baseline(command, prepared, passes, output);
      default -> oneMutant(command, prepared, passes, output);
    };
  }

  /// `verify`, which runs one mutant's tests and says whether it's caught; or `ignore`, which runs
  /// none and records a decision.
  private static int oneMutant(Command command, Prepared prepared, Passes passes, Output output) {
    var out = output.out();
    if (command.explain()) {
      return explained(command, prepared, passes, output);
    }
    if (command.ignore().isPresent()) {
      return ignored(command, prepared, passes, out);
    }
    var report = passes.run(command, prepared, passes.progress()).report();
    passes.progress().finished();
    int exit = verified(report, command.only(), out);
    report
        .unmatched()
        .forEach(none ->
            out.printf("mutastic: left out nothing: %s\n", AgentText.unmatched(none, report)));
    if (report.failingAlone().isEmpty()) {
      return exit;
    }
    out.print(AgentText.failingAlone(report));
    return TESTS_FAIL;
  }

  /// `ignore`: records, proposes, accepts or removes a decision; runs no tests.
  private static int ignored(Command command, Prepared prepared, Passes passes, PrintStream out) {
    var where =
        new IgnoreCommand.Where(
            prepared.directory(),
            prepared.sources(),
            shown(prepared.directory().resolve(Ignores.FILE)));
    // Removing or accepting needs no mutant: its code may be gone, and a proposal says the rest.
    var how = command.ignore().get();
    if (how.accept()) {
      return IgnoreCommand.accept(command.only().getFirst(), where, out);
    }
    return how.remove()
        ? IgnoreCommand.remove(command.only().getFirst(), where, out)
        : IgnoreCommand.run(
            command.ignore().get(),
            where,
            new IgnoreCommand.Named(
                command.only().stream().findFirst().orElse(""), // none for --prune
                passes.engine().find(prepared.project(), passes.options())),
            out);
  }

  /// Only full runs compare, are kept and write reports: some mutants say nothing about the rest.
  private static Kept kept(
      Command command, Prepared prepared, Tested tested, Optional<FailOnNew> judged) {
    return command.partial() ? Kept.NOTHING : keep(command, prepared, tested, judged);
  }

  /// A `gate` command, with what running it needs.
  private record Gated(
      Command command, Prepared prepared, Passes passes, Output output, Terminal terminal) {
    boolean hooked() {
      return !command.gating().hook().isEmpty();
    }

    Path work() {
      return prepared.work();
    }

    /// How long the command has run, from when it started reading the build: a hooked check's
    /// budget counts from there.
    Duration elapsed() {
      return Duration.between(prepared.startedAt().toInstant(), java.time.Instant.now());
    }

    GateBudget budget() {
      return GateBudget.of(terminal.env(), work());
    }
  }

  /// `gate open`, `gate check` or `gate close` (see [Gate]).
  private static int gated(Gated gated) {
    var session = gated.hooked() ? Gate.session(stdin()) : "";
    return switch (gated.command().subcommand()) {
      case GATE_OPEN -> gateOpen(gated, session);
      case GATE_CLOSE -> {
        GateCount.stop(gated.work());
        boolean closed = Gate.State.close(gated.work());
        if (!gated.hooked()) {
          gated
              .output()
              .out()
              .print(closed ? "mutastic gate: closed\n" : "mutastic gate: none open here\n");
        }
        yield PASSED;
      }
      default -> gateCheck(gated);
    };
  }

  /// Keeps where the task starts; with a hook, once for each session, and at each later prompt
  /// takes in the ignores the person made between turns. A hook's output is the agent's to read:
  /// it's told the task is gated, and how to check its work as it goes.
  private static int gateOpen(Gated gated, String session) {
    var directory = gated.prepared().directory();
    var open = gated.hooked() ? openFor(gated, session) : Optional.<Gate.State>empty();
    if (open.isPresent()) {
      // A later prompt: what the person ignored between turns is the task's to start from.
      if (open.get().stopped().isPresent()) {
        open.get().prompted(ignored(directory)).write(gated.work());
      }
      return PASSED;
    }
    var base = new Git(directory).head();
    var operators = gateOperators(gated.command(), gated.prepared());
    started(gated, session, base, operators);
    gated.output().out().print(gatedFrom(gated, base, operators));
    return PASSED;
  }

  /// What the agent is told when its task is gated: where from, under which operators, and how to
  /// check its work as it goes.
  private static String gatedFrom(Gated gated, String base, List<String> operators) {
    var set = String.join(",", operators);
    return ("mutastic gate: this task is gated from %s (operators: %s): before you finish, check"
            + " the lines it changes with `mutastic run --since=%s%s --format=agent%s`; %s. %s\n")
        .formatted(
            base.substring(0, Math.min(7, base.length())),
            set,
            base,
            asRunWouldChoose(gated, operators) ? "" : " --operators=" + set,
            gated.command().buildArguments().map(io.mutastic.api.BuildArguments::ending).orElse(""),
            whenItsDone(gated),
            MutantCommand.NO_REWRITE);
  }

  /// The operators a gated task runs, chosen when it opens: `--operators`, else `mutastic.yaml`'s
  /// `gate:` `operators:`, else its `operators:`, else the defaults. Checked here, so a set the
  /// project doesn't have is said at the open, where it was chosen, not at each check.
  private static List<String> gateOperators(Command command, Prepared prepared) {
    if (!command.operators().isEmpty()) {
      policy(command, prepared);
      return command.operators();
    }
    var configuration = configuration(prepared);
    if (configuration.gateOperators().isEmpty()) {
      return configuration.operators().isEmpty() ? List.of("defaults") : configuration.operators();
    }
    var policy = policy(command, prepared);
    try {
      OperatorSet.active(policy.withOperators(configuration.gateOperators(), policy.mutators()));
    } catch (OperatorSet.Unknown e) {
      throw new ConfigException(
          "%s: %s"
              .formatted(
                  configuration.place(Configuration.GATE_OPERATORS, e.name()), e.getMessage()));
    }
    return configuration.gateOperators();
  }

  /// The module's `mutastic.yaml`, the nearest at or above it.
  private static Configuration configuration(Prepared prepared) {
    return Configuration.read(
        Configuration.nearest(prepared.project().workingDirectory(), prepared.directory()));
  }

  /// Whether `operators` are those a `mutastic run` would choose: then the run the agent is told to
  /// check its work with needs no `--operators`.
  private static boolean asRunWouldChoose(Gated gated, List<String> operators) {
    var run = gated.command().withOperators(List.of());
    return operatorIds(policy(run, gated.prepared()))
        .equals(operatorIds(policy(run.withOperators(operators), gated.prepared())));
  }

  /// Where the task starts: its commit, the ignores, and the tests from their annotations, kept;
  /// what only a run counts, counted in the background, so the agent needn't wait for it.
  private static void started(Gated gated, String session, String base, List<String> operators) {
    var directory = gated.prepared().directory();
    var shape = Gate.Shape.of(gated.prepared().project().testSources());
    var baselined = Optional.<java.util.Set<String>>of(Baseline.ids(directory));
    new Gate.State(
            session,
            base,
            ignored(directory),
            baselined,
            shape,
            0,
            "",
            Map.of(),
            Optional.empty(),
            operators,
            Optional.of(excludedTests(gated.prepared())))
        .write(gated.work());
    var module =
        new GateCount.Module(
            gated.command().module(), gated.command().suite(), gated.command().buildArguments());
    GateCount.start(gated.work(), directory, new Git(directory).tree(), module);
  }

  /// A hook checks the task when the agent finishes, so the agent isn't asked to check it too: a
  /// check of its own would run the same mutants twice.
  private static String whenItsDone(Gated gated) {
    return gated.hooked()
        ? "the gate checks them when you finish, so you needn't run `mutastic gate check` yourself"
        : "`mutastic gate check` says when it's done";
  }

  /// The task open already for this session, if there is one.
  private static Optional<Gate.State> openFor(Gated gated, String session) {
    return session.isEmpty()
        ? Optional.empty()
        : Gate.State.read(gated.work()).filter(state -> state.session().equals(session));
  }

  /// Whether the task is done: as a hook's answer, or as the exit status, with what's left.
  private static int gateCheck(Gated gated) {
    var open = Gate.State.read(gated.work());
    if (open.isEmpty()) {
      // Closed by another process while the build was read: as a gate check finds nothing open.
      return gated.hooked() ? PASSED : USAGE;
    }
    gated = underTheOpensOperators(gated, open.get());
    var verdict = gateVerdict(gated, open.get());
    var state = open.get().remembering(verdict.red());
    if (verdict.passes()) {
      stopped(gated, state.passed()).write(gated.work());
      return answer(gated, forThePerson(gated, state, verdict));
    }
    return notDone(gated, state, verdict);
  }

  /// The check, running the operators its open chose, so a check can't run fewer than the task
  /// opened with. Given `--operators` that come to another set, it's refused rather than run.
  private static Gated underTheOpensOperators(Gated gated, Gate.State open) {
    var command = gated.command();
    var prepared = gated.prepared();
    // A task an older gate opened kept no operators: its checks choose as an open would.
    var chosen = open.operators().isEmpty() ? gateOperators(command, prepared) : open.operators();
    var under = command.withOperators(chosen);
    if (!command.operators().isEmpty()
        && !operatorIds(policy(command, prepared)).equals(operatorIds(policy(under, prepared)))) {
      throw new UsageException(
          ("the gate opened with operators: %s, and a check runs what the open chose: `mutastic"
                  + " gate close`, then `mutastic gate open --operators=%s`, to choose again")
              .formatted(String.join(",", chosen), String.join(",", command.operators())));
    }
    return new Gated(under, prepared, gated.passes(), gated.output(), gated.terminal());
  }

  /// The operators a check runs, as its open chose them: what its verdict names.
  private static String operatorsOf(Gated gated) {
    return String.join(",", gated.command().operators());
  }

  /// The agent is sent back, unless, as a hook, it changed nothing since it last was, or it has had
  /// its tries: then it's let stop, and the person told what's left.
  private static int notDone(Gated gated, Gate.State open, Gate.Verdict verdict) {
    var tree = new Git(gated.prepared().directory()).tree();
    var state = open.blockedOnce(tree);
    int tries = gated.command().gating().tries();
    var answer = verdict;
    if (gated.hooked() && open.unchangedSinceBlocked(tree)) {
      answer = new Gate.Verdict(true, true, declined(verdict.text()));
    } else if (gated.hooked() && state.blocks() > tries) {
      answer = new Gate.Verdict(true, true, gaveUp(tries, verdict.text()));
    }
    (answer.passes() ? stopped(gated, state.passed()) : state).write(gated.work());
    return answer(gated, answer.passes() ? forThePerson(gated, open, answer) : answer);
  }

  /// As a hook, a check that lets the agent stop notes what's ignored: what's ignored after it, and
  /// before the next prompt, is the person's.
  private static Gate.State stopped(Gated gated, Gate.State state) {
    return gated.hooked() ? state.stoppedWith(ignored(gated.prepared().directory())) : state;
  }

  /// A pass or a hand-over, with the tests there when the task started that it changed what they
  /// expect: the person's to check, since the score can't.
  private static Gate.Verdict forThePerson(Gated gated, Gate.State state, Gate.Verdict verdict) {
    var changed = Gate.changedExpectations(gated.prepared().project().testSources(), state.base());
    if (changed.isEmpty()) {
      return verdict;
    }
    return new Gate.Verdict(
        true,
        verdict.gaveUp(),
        ("%s\n\nThe task changed what tests that were there when it started expect, in the files"
                + " below: check that's what you asked for\n\n%s")
            .formatted(
                verdict.text(),
                Untrusted.fence(
                    changed.stream().map(Untrusted::value).collect(Collectors.joining("\n")))));
  }

  /// Sent back, the agent changed nothing: it's declined, as it may when told to, so sending it
  /// back again only spends its turns.
  private static String declined(String left) {
    return "mutastic gate: nothing changed since the agent was sent back, so it's over to you. %s"
        .formatted(left);
  }

  private static String gaveUp(int tries, String left) {
    return "mutastic gate: the agent was sent back %d times, so it's over to you. %s"
        .formatted(tries, left);
  }

  /// The verdict, as the hook's answer, or printed, with the exit status.
  private static int answer(Gated gated, Gate.Verdict verdict) {
    var out = gated.output().out();
    if (gated.hooked()) {
      out.print(Gate.claudeHook(verdict) + "\n");
      return PASSED;
    }
    out.print(verdict.text() + "\n");
    return verdict.passes() ? PASSED : FAILED;
  }

  /// What the gate says of the task: done, or what's left.
  private static Gate.Verdict gateVerdict(Gated gated, Gate.State state) {
    var directory = gated.prepared().directory();
    var gone = goneRed(gated, state);
    if (gone.isPresent()) {
      return gone.get(); // first: taking the test away may leave no line changed
    }
    // Whatever lines it changed: a task that only ignores a mutant itself changes none mutastic
    // mutates, and mustn't pass for it. Checked even on a tree git sees as untouched, which it is
    // when the project's git ignores `.mutastic/`.
    var own =
        selfIgnored(directory, state)
            .or(() -> selfExcluded(gated, state))
            .or(() -> selfBaselined(directory, state));
    if (own.isPresent()) {
      return own.get();
    }
    if (new Git(directory).untouchedSince(state.base())) {
      // a task that changed nothing else can't have taken a test away or broken one
      return Gate.Verdict.pass("mutastic gate: passed: the task changed no lines mutastic mutates");
    }
    // Only lines in the code it mutates count, as in the Rust edition: a task that changed only
    // tests, or files outside the module's sources, has no mutant to gate, but its tests run.
    var sources = gated.prepared().project().sources();
    return fewerTests(gated, state)
        .or(() -> takenAway(gated, state))
        .or(() -> overrun(gated))
        .orElseGet(() ->
            new Git(directory).changedSince(state.base()).within(sources).lines().isEmpty()
                ? testsVerdict(gated, state)
                : mutantsVerdict(gated, state));
  }

  /// As a hook, a check whose last run took longer than the hook allows hands over before it runs:
  /// stopped by the hook, it would say nothing, and gate nothing.
  private static Optional<Gate.Verdict> overrun(Gated gated) {
    var budget = gated.budget();
    return gated.hooked() && budget.overruns()
        ? Optional.of(new Gate.Verdict(true, true, budget.overrun()))
        : Optional.empty();
  }

  /// A task that changed no line mutastic mutates, but changed something: passed, once the tests
  /// pass. A change to a test, a build file or a test's data may have broken one, so they run.
  private static Gate.Verdict testsVerdict(Gated gated, Gate.State state) {
    var heard = new HeardCoverage(gated.passes().progress());
    try {
      gateRun(gated, state.base(), heard);
    } catch (Engine.BaselineFailed e) {
      var testSources = gated.prepared().project().testSources();
      return Gate.Verdict.red(red(gated, state, e), RedTests.remember(e.failing(), testSources));
    }
    return counted(
        gated,
        heard,
        Gate.Verdict.pass(
            "mutastic gate: passed: the tests pass, and the task changed no lines mutastic"
                + " mutates"));
  }

  /// The coverage pass of a run, as it's heard.
  private static final class HeardCoverage extends ForwardingListener {
    private Optional<io.mutastic.api.CoveragePass> pass = Optional.empty();

    HeardCoverage(io.mutastic.api.Listener to) {
      super(to);
    }

    @Override
    public void coverageFinished(io.mutastic.api.CoveragePass heard) {
      pass = Optional.of(heard);
      super.coverageFinished(heard);
    }
  }

  /// The verdict, unless fewer test cases ran in the check's run than at the task's start, or more
  /// were skipped: rows a `@MethodSource` makes taken away, a test a condition turned off, a case
  /// an assumption aborts. Then it's held. When the start couldn't be counted, a pass says it
  /// compared what the annotations say alone.
  private static Gate.Verdict counted(Gated gated, HeardCoverage heard, Gate.Verdict verdict) {
    var budget = gated.budget();
    // The check's own run is done: as a hook, it waits only for what the budget has left.
    var wait = gated.hooked() ? budget.countWaitAfter(gated.elapsed()) : budget.countWait();
    var before = GateCount.waitFor(gated.work(), wait);
    var now = heard.pass.filter(pass -> pass.cases() >= 0);
    if (!before.counted() || now.isEmpty()) {
      return uncounted(verdict, before.counted() ? "this run didn't count them" : before.why());
    }
    var pass = now.get();
    if (pass.cases() >= before.cases() && pass.skippedCases() <= before.skipped()) {
      return verdict;
    }
    return Gate.Verdict.block(
        ("mutastic gate: fewer test cases run than when the task started (%d run, %d skipped; now"
                + " %d run, %d skipped): rows taken away, or tests turned off or aborted by an"
                + " assumption. Put them back: the gate doesn't pass a change by taking tests away")
            .formatted(before.cases(), before.skipped(), pass.cases(), pass.skippedCases()));
  }

  /// A pass, saying the test cases at the task's start couldn't be counted, and why.
  private static Gate.Verdict uncounted(Gate.Verdict verdict, String why) {
    if (!verdict.passes()) {
      return verdict;
    }
    return new Gate.Verdict(
        true,
        verdict.gaveUp(),
        ("%s\n\nThe test cases running when the task started couldn't be counted (%s), so the"
                + " gate compared the tests' annotations only: rows a method makes, and tests a"
                + " condition or an assumption turns off, weren't compared")
            .formatted(verdict.text(), why),
        verdict.red());
  }

  /// An ignore the task made itself: a person's call, so it's proposed instead.
  private static Optional<Gate.Verdict> selfIgnored(Path directory, Gate.State state) {
    var added = new java.util.TreeSet<>(ignored(directory));
    added.removeAll(state.ignored());
    return added.isEmpty()
        ? Optional.empty()
        : Optional.of(
            Gate.Verdict.block(
                ("mutastic gate: the task ignored %s itself, and whether a mutant is worth a test"
                        + " is a person's call. Take it back with `mutastic ignore --remove ID`, and"
                        + " propose it instead: `mutastic ignore ID --propose --as=KIND"
                        + " --reason=\"…\"`")
                    .formatted(Untrusted.values(List.copyOf(added)))));
  }

  /// A test that failed at an earlier check and is gone now, by name and by body: a task isn't done
  /// by taking away the test that says it's wrong.
  private static Optional<Gate.Verdict> goneRed(Gated gated, Gate.State state) {
    if (state.red().isEmpty()) {
      return Optional.empty();
    }
    var found = RedTests.Found.in(gated.prepared().project().testSources());
    var gone = RedTests.gone(state.red(), found);
    return gone.isEmpty()
        ? Optional.empty()
        : Optional.of(
            Gate.Verdict.block(
                ("mutastic gate: %s failed at an earlier check, and %s gone now. Put %s back: the"
                        + " gate doesn't pass a task by taking a failing test away. Leave a failing"
                        + " test in place and make the code pass it, unless the spec or plan is"
                        + " what's wrong, in which case say so and stop\n\n%s")
                    .formatted(
                        gone.size() == 1
                            ? "the test named below"
                            : "the %d tests named below".formatted(gone.size()),
                        gone.size() == 1 ? "it's" : "they're",
                        gone.size() == 1 ? "it" : "them",
                        Untrusted.fence(
                            gone.stream()
                                .map(Untrusted::value)
                                .collect(Collectors.joining("\n"))))));
  }

  /// The tests under `exclude-tests:` in `mutastic.yaml`, by name: not those `--exclude-tests`
  /// adds, which last one run.
  private static java.util.Set<String> excludedTests(Prepared prepared) {
    var configured =
        Configuration.read(
            Configuration.nearest(prepared.project().workingDirectory(), prepared.directory()));
    return new java.util.TreeSet<>(LeftOut.names(configured.excludedTests()));
  }

  /// A test the task left out under `exclude-tests:` itself: a test taken away, which may be a
  /// broken one hidden, and leaving it out is a person's call.
  private static Optional<Gate.Verdict> selfExcluded(Gated gated, Gate.State state) {
    if (state.excluded().isEmpty()) {
      return Optional.empty(); // an older gate kept no list
    }
    var added = new java.util.TreeSet<>(excludedTests(gated.prepared()));
    added.removeAll(state.excluded().get());
    if (added.isEmpty()) {
      return Optional.empty();
    }
    boolean one = added.size() == 1;
    return Optional.of(
        Gate.Verdict.block(
            ("mutastic gate: the task left out %s under exclude-tests: in mutastic.yaml itself,"
                    + " which takes %s away, and leaving a test out is a person's call. Take %s"
                    + " back out of the list and leave the test in place: find out whether the"
                    + " change or the test is wrong, then tell the person, or propose leaving it"
                    + " out, for them to decide")
                .formatted(
                    Untrusted.values(List.copyOf(added)),
                    one ? "a test" : "tests",
                    one ? "it" : "them")));
  }

  /// A mutant the task added to the baseline itself: like an ignore, a person's call. Compared with
  /// the baseline when the gate opened, not the start commit's: where git ignores `.mutastic/`, the
  /// commit has none, and every older entry would look like the task's.
  private static Optional<Gate.Verdict> selfBaselined(Path directory, Gate.State state) {
    var added = new java.util.TreeSet<>(Baseline.ids(directory));
    added.removeAll(state.baselined().orElseGet(() -> Baseline.idsAt(directory, state.base())));
    return added.isEmpty()
        ? Optional.empty()
        : Optional.of(
            Gate.Verdict.block(
                ("mutastic gate: the task added %s to %s itself, and whether a miss is the"
                        + " project's backlog is a person's call. Take %s out, and write the test,"
                        + " or propose ignoring it: `mutastic ignore ID --propose --as=KIND"
                        + " --reason=\"…\"`")
                    .formatted(
                        Untrusted.values(List.copyOf(added)),
                        Baseline.FILE,
                        added.size() == 1 ? "it" : "them")));
  }

  /// Fewer tests running than when the task started: taken away, or disabled.
  private static Optional<Gate.Verdict> fewerTests(Gated gated, Gate.State state) {
    var before = state.shape();
    var now = Gate.Shape.of(gated.prepared().project().testSources());
    return !now.fewerThan(before)
        ? Optional.empty()
        : Optional.of(
            Gate.Verdict.block(
                ("mutastic gate: fewer tests run than when the task started (%d, %d disabled; now"
                        + " %d, %d disabled). Put them back: the gate doesn't pass a change by"
                        + " taking tests away")
                    .formatted(before.tests(), before.disabled(), now.tests(), now.disabled())));
  }

  /// A test that ran when the task started and doesn't now, though the task added as many.
  private static Optional<Gate.Verdict> takenAway(Gated gated, Gate.State state) {
    var now = Gate.Shape.of(gated.prepared().project().testSources());
    var taken = StartedTests.takenAway(state.shape().written(), now.written());
    if (taken.isEmpty()) {
      return Optional.empty();
    }
    boolean one = taken.size() == 1;
    var them = one ? "it" : "them";
    var named = taken.stream().map(Untrusted::value).collect(Collectors.joining("\n"));
    return Optional.of(
        Gate.Verdict.block(
            ("mutastic gate: %s there when the task started, and %s since taken away or turned off."
                    + " Put %s back: the gate doesn't pass a change by taking tests away, whatever"
                    + " tests it adds. A test you renamed and rewrote counts as taken away: give it"
                    + " back its old name. If the task asked for %s to go, say so and stop\n\n%s")
                .formatted(
                    one
                        ? "the test named below was"
                        : "the %d tests named below were".formatted(taken.size()),
                    one ? "was" : "were",
                    them,
                    them,
                    Untrusted.fence(named))));
  }

  /// The mutants on the lines the task changed: each caught, or proposed for a person to ignore.
  private static Gate.Verdict mutantsVerdict(Gated gated, Gate.State state) {
    Report report;
    var heard = new HeardCoverage(gated.passes().progress());
    try {
      report = gateRun(gated, state.base(), heard);
    } catch (Engine.BaselineFailed e) {
      var testSources = gated.prepared().project().testSources();
      return Gate.Verdict.red(red(gated, state, e), RedTests.remember(e.failing(), testSources));
    }
    return counted(
        gated,
        heard,
        report.failingAlone().isEmpty()
            ? missedVerdict(gated, report)
            : Gate.Verdict.block(falseCaught(report)));
  }

  /// Done when each mutant on the changed lines is caught, or proposed for a person to ignore.
  private static Gate.Verdict missedVerdict(Gated gated, Report report) {
    var directory = gated.prepared().directory();
    var proposed = proposedIds(directory);
    var older = Baseline.ids(directory);
    var missed = missedIds(report).stream().filter(id -> !older.contains(id)).toList();
    var open = missed.stream().filter(id -> !proposed.contains(id)).toList();
    if (open.isEmpty()) {
      return Gate.Verdict.pass(passed(gated, report, missed));
    }
    // The cards are for what holds the gate: a proposed mutant waits on a person, not the agent.
    var shown =
        report.results().stream()
            .filter(each -> !older.contains(each.mutant().id()))
            .filter(each -> !proposed.contains(each.mutant().id()) || !open(each))
            .toList();
    var waiting = missed.stream().filter(proposed::contains).toList();
    return Gate.Verdict.block(
        "%s\n\n%s"
            .formatted(
                heldBy(
                    withStatus(shown, Status.MISSED),
                    withStatus(shown, Status.NOT_COVERED),
                    waiting,
                    operatorsOf(gated)),
                cards(gated, report.withResults(shown))));
  }

  /// Whether a mutant no test catches: missed, or reached by none.
  private static boolean open(MutantResult result) {
    return result.status() == Status.MISSED || result.status() == Status.NOT_COVERED;
  }

  private static List<String> withStatus(List<MutantResult> results, Status status) {
    return results.stream()
        .filter(each -> each.status() == status)
        .map(each -> each.mutant().id())
        .toList();
  }

  /// What holds the gate, every mutant by id: those missed, those no test reaches, and apart from
  /// them those proposed, which wait on a person, not the agent; and the operators that made them.
  static String heldBy(
      List<String> missed, List<String> uncovered, List<String> waiting, String operators) {
    int count = missed.size() + uncovered.size();
    var parts = new ArrayList<String>();
    if (!missed.isEmpty()) {
      parts.add("missed: " + String.join(", ", missed));
    }
    if (!uncovered.isEmpty()) {
      parts.add("no test reaches: " + String.join(", ", uncovered));
    }
    parts.add("operators: " + operators);
    return ("mutastic gate: %d mutant%s on the lines the task changed %s it, so it isn't done (%s).%s"
            + " For each card: write the test, and run its `done when` before you move on; for a"
            + " line no test reaches, write a test that reaches it; if a case can't happen,"
            + " propose ignoring it, for a person to accept. "
            + MutantCommand.NO_REWRITE)
        .formatted(
            count,
            count == 1 ? "" : "s",
            count == 1 ? "holds" : "hold",
            String.join("; ", parts),
            waiting.isEmpty()
                ? ""
                : " Proposed, waiting on a person, and not holding it: %s."
                    .formatted(String.join(", ", waiting)));
  }

  /// Tests that caught mutants and then failed on their own with no mutant in: their catches don't
  /// count, and the task isn't done while they do.
  private static String falseCaught(Report report) {
    return "mutastic gate: a test that caught mutants on the lines the task changed fails on its"
        + " own, with no mutant in, so its catches don't count and the task isn't done.\n\n%s"
            .formatted(AgentText.failingAlone(report).strip());
  }

  /// Tests that fail before any mutant. One that was there when the task started is most likely
  /// broken by the change, and rewriting what it expects would pass a wrong change: the agent is
  /// told to find out which is wrong, and to ask. One the task added usually needs its code
  /// written, but it may be what shows the spec is wrong, and making it pass would bury that.
  private static String red(Gated gated, Gate.State state, Engine.BaselineFailed failed) {
    var said = String.valueOf(failed.getMessage());
    var before =
        failed.failing().stream().filter(test -> wasThere(gated, state.base(), test)).toList();
    var fenced = redFence(said, before);
    var where = outputIn(said);
    if (before.isEmpty()) {
      return ("mutastic gate: the tests named below fail without any mutant%s. Make them pass"
              + " first, unless the spec or plan is what's wrong, in which case say so and stop."
              + " Either way, leave a failing test in place: the gate doesn't pass a task by taking"
              + " it away\n\n%s")
          .formatted(where, fenced);
    }
    return ("mutastic gate: the tests named below fail without any mutant%s.\n\n%s there when the"
            + " task started, marked so below: if %s passed then, the task's change broke %s. Find"
            + " out whether the change or the test is wrong. Don't change what a test expects, or"
            + " take it away, to make it pass unless the task asked for that behaviour, and if"
            + " you're not sure, ask\n\n%s")
        .formatted(
            where,
            before.size() == 1 ? "One was" : "%d were".formatted(before.size()),
            before.size() == 1 ? "it" : "they",
            before.size() == 1 ? "it" : "them",
            fenced);
  }

  /// `; their output is in build/….log`, as a red suite's message says, or nothing.
  private static String outputIn(String said) {
    var log = OUTPUT_IN.matcher(said);
    return log.find() ? "; their output is in " + Untrusted.value(log.group("log")) : "";
  }

  /// What failed and how, the project's text, fenced, with the tests there when the task started
  /// marked: what the gate names after it says what to do.
  private static String redFence(String said, List<String> before) {
    var lines = new ArrayList<>(said.lines().map(Untrusted::value).toList());
    before.forEach(test -> lines.add(Untrusted.value(test) + " (there when the task started)"));
    return Untrusted.fence(String.join("\n", lines));
  }

  /// Where a red suite's output is, as its message says: `Their output is in build/….log.`
  private static final java.util.regex.Pattern OUTPUT_IN =
      java.util.regex.Pattern.compile("(?:Its|Their) output is in (?<log>\\S+?)\\.(?:\\s|$)");

  /// Whether a test, `com.example.ATest#name`, was in its class's source at `base`.
  private static boolean wasThere(Gated gated, String base, String test) {
    var type = test.replaceFirst("[#$].*", "");
    var method = test.replaceFirst("^[^#]*#?", "").replaceFirst("[(\\[].*", "");
    for (var sources : gated.prepared().project().testSources()) {
      for (var extension : List.of(".java", ".kt")) {
        var source = new Git(sources).at(base, Path.of(type.replace('.', '/') + extension));
        if (source.isPresent() && source.get().contains(method)) {
          return true;
        }
      }
    }
    return false;
  }

  /// The run on the lines changed since `base`, which always runs the tests, as `--force-coverage`
  /// does.
  private static Report gateRun(Gated gated, String base, Listener listener) {
    var run = gated.command().runSince(base);
    var passes = gated.passes();
    var options = options(run, gated.terminal(), gated.prepared());
    try {
      var report =
          new Passes(passes.engine(), options, passes.progress(), passes.tool(), Optional.empty())
              .run(run, gated.prepared(), listener)
              .report();
      passes.progress().finished();
      return report;
    } finally {
      // Red or not, it ran: how long it took is the next check's estimate of its own.
      GateBudget.ran(gated.work(), gated.elapsed());
    }
  }

  /// A pass: `waiting` are the missed mutants proposed for a person; the rest missed, in the
  /// baseline.
  private static String passed(Gated gated, Report report, List<String> waiting) {
    int older = missedIds(report).size() - waiting.size();
    return passed(report, waiting, older, operatorsOf(gated));
  }

  /// What a pass says: how many the tests catch, and any proposals waiting for a person.
  private static String passed(Report report, List<String> waiting, int older, String operators) {
    if (report.results().size() == report.count(Status.SKIPPED)) {
      return ("mutastic gate: passed: the tests pass, and the lines the task changed hold no mutant"
              + " to run (operators: %s)")
          .formatted(operators);
    }
    return "mutastic gate: passed: the tests %s on the lines the task changed (operators: %s)%s%s"
        .formatted(
            caught(
                report.count(Status.CAUGHT) + report.count(Status.TIMED_OUT),
                report.results().size() - report.count(Status.SKIPPED)),
            operators,
            waiting.isEmpty()
                ? ""
                : "; the rest wait for a person, proposed in .mutastic/proposals.yaml: "
                    + String.join(", ", waiting),
            older == 0
                ? ""
                : "; %d, missed before the task and in %s, %s the project's backlog, not the task's"
                    .formatted(older, Baseline.FILE, older == 1 ? "is" : "are"));
  }

  /// How many of the mutants the tests catch, as people say it: `catch the only mutant`, `catch all
  /// 6 mutants`, `catch 4 of the 6 mutants`.
  static String caught(long caught, long scored) {
    if (scored == 1) {
      return caught == 1 ? "catch the only mutant" : "don't catch the only mutant";
    }
    return caught == scored
        ? "catch all %d mutants".formatted(scored)
        : "catch %d of the %d mutants".formatted(caught, scored);
  }

  /// The missed mutants' cards, as the agent format has them, without its verdict line.
  private static String cards(Gated gated, Report report) {
    return new AgentText(gated.prepared().sources(), 0, gated.output().words())
        .render(report, Optional.empty(), false)
        .lines()
        .dropWhile(line -> line.startsWith("mutastic: "))
        .collect(java.util.stream.Collectors.joining("\n"));
  }

  /// The mutants no test catches: missed, or reached by none.
  private static List<String> missedIds(Report report) {
    return report.results().stream()
        .filter(each -> each.status() == Status.MISSED || each.status() == Status.NOT_COVERED)
        .map(each -> each.mutant().id())
        .toList();
  }

  private static java.util.Set<String> proposedIds(Path directory) {
    return Ignores.proposed(directory).stream()
        .map(entry -> entry.ignore().id())
        .collect(java.util.stream.Collectors.toSet());
  }

  /// The ids the project ignores.
  private static java.util.Set<String> ignored(Path directory) {
    return Ignores.read(directory).stream()
        .map(entry -> entry.ignore().id())
        .collect(java.util.stream.Collectors.toSet());
  }

  /// A hook's input: what the agent says of the event, as JSON.
  private static String stdin() {
    try {
      return new String(System.in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
    } catch (java.io.IOException e) {
      return "";
    }
  }

  /// `explain`: everything known of one mutant, with how the last full run went.
  private static int explained(Command command, Prepared prepared, Passes passes, Output output) {
    var report = passes.run(command, prepared, passes.progress()).report();
    passes.progress().finished();
    var named = resultOf(report, command.only().getFirst());
    // A twin didn't run: the one it's the same as ran for it, and is what there is to explain.
    var result = named.mutant().sameAs().map(id -> resultOf(report, id)).orElse(named);
    var twin = Optional.of(named).filter(it -> !it.mutant().id().equals(result.mutant().id()));
    var lastRun = lastRun(prepared, result.mutant().id());
    if (output.format().equals("jsonl")) {
      var events =
          new JsonEvents(output.out(), prepared.sources(), command.threshold())
              .leavingOut(prepared.leftOut());
      events.runStarted(prepared.project().name(), PropertyLibraries.of(prepared.project()));
      explainedEvents(events, report, twin, result);
      events.mutantExplained(result.mutant(), lastRun);
      return PASSED;
    }
    twin.ifPresent(it -> output.out().print(sameAs(it, result)));
    output.out().print(humanText(command, output, prepared.sources()).explained(result));
    output
        .out()
        .print(
            new Explanation(prepared.sources(), output.style(), operatorDocs())
                .render(result.mutant(), lastRun));
    return PASSED;
  }

  /// `explain`'s run as events, before the explanation: the mutant, and its twin's first if it has
  /// one.
  private static void explainedEvents(
      JsonEvents events, Report report, Optional<MutantResult> twin, MutantResult result) {
    twin.ifPresent(events::mutantFinished);
    events.mutantFinished(result);
    events.runFinished(report, Optional.empty(), List.of(), true);
  }

  /// What `explain` says first of a twin: which mutant ran for it, and is explained.
  private static String sameAs(MutantResult twin, MutantResult ran) {
    return "mutastic: %s is the same as %s, which runs for it: what follows is that one's\n"
        .formatted(twin.mutant().id(), ran.mutant().id());
  }

  /// The result of the mutant `id`, which the run had: the first one's if not.
  private static MutantResult resultOf(Report report, String id) {
    return report.results().stream()
        .filter(result -> result.mutant().id().equals(id))
        .findFirst()
        .orElse(report.results().getFirst());
  }

  /// How the last full run of this project with the mutant `id` went for it, if there was one.
  private static Optional<Explanation.LastRun> lastRun(Prepared prepared, String id) {
    return new RunRecords(prepared.work())
        .newestFirst().stream()
            .filter(record -> record.isOf(prepared.project()))
            .flatMap(record -> Optional.ofNullable(record.results().get(id)).stream())
            .findFirst()
            .map(entry ->
                new Explanation.LastRun(
                    entry.status(), entry.caughtBy(), entry.caughtByDisplayName()));
  }

  /// `ignore`'s own: `--prune` what no longer holds, `--remove` one by id, or else ignore one, for
  /// `reason`, as the sort of decision `kind` says (`--as`, empty when not given).
  ///
  /// `--propose` records it as waiting for a person, `--accept` makes a proposal an ignore.
  /// `gate`'s own: `--hook=claude` to answer as that agent's hook, empty for a person; and how many
  /// times `check` sends a hooked agent back before it lets it stop.
  record Gating(String hook, int tries) {}

  /// How a caught mutant's tests run: each catch run once more to confirm it (`--confirm-catches`),
  /// and every covering test run, not only up to the first catch (`--kill-matrix`).
  record Catches(boolean confirm, boolean every) {}

  /// What a run does besides running its mutants: look for a test to suggest for each missed one,
  /// and with `forceCoverage` (`--force-coverage`) run the coverage pass even with none to run.
  /// With `estimate` (`mutants --estimate`), the coverage pass runs to time the tests for the
  /// estimates `mutants` gives. With `reportsNamed`, `--report` named a file to write, which a run
  /// of some mutants leaves out, and says so.
  record Extras(
      boolean suggestions, boolean forceCoverage, boolean estimate, boolean reportsNamed) {}

  /// What a run must clear to pass: its score reaching `threshold`, or with `failOnNew`
  /// (`--fail-on-new`), no miss that the project's baseline doesn't hold, and the score reaching
  /// `threshold` too when it was given (`thresholdGiven`, decision 72).
  record Bar(int threshold, boolean failOnNew, boolean thresholdGiven) {
    /// Any score passes: the gate's run, which judges its mutants itself.
    static final Bar ANY_SCORE = new Bar(0, false, false);

    /// The floor a `--fail-on-new` run's score must reach too: the threshold, when it was given.
    java.util.OptionalInt floor() {
      return failOnNew && thresholdGiven
          ? java.util.OptionalInt.of(threshold)
          : java.util.OptionalInt.empty();
    }
  }

  /// Which of the module's mutants a command is of: those with the ids `only` (`--only`, or the one
  /// `verify` or `explain` names), or those on the lines `at` (`--at`); every one when neither.
  record Chosen(List<String> only, List<At> at) {
    static final Chosen EVERY = new Chosen(List.of(), List.of());

    Chosen {
      only = List.copyOf(only);
      at = List.copyOf(at);
    }
  }

  /// A run split across machines: the share this one runs (`--shard`), or the directory of the
  /// shares it's made of (`--from-shards`).
  record Sharing(Optional<Shard> shard, Optional<Path> from) {
    static final Sharing NONE = new Sharing(Optional.empty(), Optional.empty());
  }

  record Ignoring(
      boolean prune, boolean remove, String reason, String kind, boolean propose, boolean accept) {}

  /// A file as the person would type it from where mutastic ran: relative if it's below, else
  /// absolute.
  private static String shown(Path file) {
    return Here.shown(file);
  }

  /// A relative path with `/` between its parts, as every platform's shells take it, so what
  /// mutastic prints reads the same on Windows as elsewhere.
  static String slashed(Path relative) {
    return relative.toString().replace(java.io.File.separatorChar, '/');
  }

  /// Each source file's line as it finishes, for people. With other modules' tests, a mutant's
  /// result is known only once they've run too, so not then.
  private static void showFileLines(
      Command command, Output output, HumanText human, Prepared prepared) {
    if (PEOPLE.contains(output.format()) && command.testsFrom().isEmpty()) {
      output
          .progress()
          .showFiles(
              (results, took) -> human.fileFinished(prepared.project().name(), results, took));
    }
  }

  /// The merged result, and the other modules' test directories that ran.
  private record Tested(Report report, List<Path> otherTests) {}

  /// The run: the module's own tests, then each `--tests-from` module's over the mutants still
  /// uncaught, as that module's own build runs them (its classpath, with this module's mutated
  /// classes in place of its jar), merged.
  ///
  /// @param shares with `--from-shards`, the shares whose results are the run's, run by no test
  ///   here
  private record Passes(
      Engine engine,
      Engine.Options options,
      Progress progress,
      BuildTool tool,
      Optional<Shares> shares) {
    /// The module's own tests, then each `--tests-from` module's over what they missed: for a full
    /// run, and for one mutant (`verify`, `explain`) alike, so a mutant only another module's tests
    /// catch is caught either way. With `--from-shards`, the shares' results.
    Tested run(Command command, Prepared prepared, Listener listener) {
      if (shares.isPresent()) {
        return new Tested(fromShards(shares.get(), prepared, listener), List.of());
      }
      var merged = ownTests(prepared.project(), listener);
      var otherTests = new ArrayList<Path>();
      for (String module : modules(command, prepared)) {
        var uncaught = uncaught(merged);
        if (uncaught.isEmpty()) {
          break;
        }
        progress.testsFrom(module);
        var runner = runner(prepared, module);
        progress.findingMutants();
        otherTests.addAll(runner.testClasses());
        var pass =
            engine.run(
                prepared.project().runningTestsOf(runner, prepared.directory()),
                options.among(uncaught),
                progress);
        merged = merged.merge(pass);
      }
      return new Tested(merged, otherTests);
    }

    /// The run of the module's own tests, saying what javac and kotlinc worked out (decision 82).
    private Report ownTests(Project project, Listener listener) {
      return engine
          .run(project, options, listener)
          .withFolded(FoldedConstants.in(project, options.policy()));
    }

    /// The whole run, of the shares' results: the mutants found as a run finds them, none run.
    private Report fromShards(Shares from, Prepared prepared, Listener listener) {
      progress.note(from.summary());
      var project = prepared.project();
      return from.whole(project, RunRecord.codeOf(project), engine.find(project, options), listener)
          .withFolded(FoldedConstants.in(project, options.policy()));
    }

    /// The `--tests-from` modules, with `dependents` as the modules that depend on this one.
    private List<String> modules(Command command, Prepared prepared) {
      var modules = new java.util.LinkedHashSet<String>();
      for (String named : command.testsFrom()) {
        if (!named.equals(DEPENDENTS)) {
          modules.add(named);
          continue;
        }
        var found =
            tool.dependents(
                prepared.directory(), command.module(), prepared.work().resolve("dependents"));
        if (found.isEmpty()) {
          progress.note(
              "no module depends on %s: only its own tests ran".formatted(command.module()));
        }
        modules.addAll(found);
      }
      return List.copyOf(modules);
    }

    /// The other module, read into a directory of its own below this module's.
    private Project runner(Prepared prepared, String module) {
      var work =
          prepared.work().resolve("tests-from").resolve(module.substring(1).replace(':', '/'));
      return read(
          tool,
          new BuildTool.Request(
              prepared.directory(),
              module,
              work,
              prepared.directory().toString(),
              BuildTool.DEFAULT_SUITE),
          progress);
    }

    private static java.util.Set<String> uncaught(Report report) {
      return report.results().stream()
          .filter(result -> !result.status().detected() && result.status() != Status.SKIPPED)
          .map(result -> result.mutant().id())
          .collect(java.util.stream.Collectors.toSet());
    }
  }

  /// Help and the version, answered before any command reads a build; and, with no command at all,
  /// where to start, as the error (decision 77). Empty when there's a command to run.
  private static java.util.OptionalInt answeredWithoutRunning(
      List<String> args, PrintStream out, PrintStream err) {
    var asked = helpAsked(BuildArgs.own(args));
    if (asked.isPresent()) {
      out.print(asked.get());
      return java.util.OptionalInt.of(PASSED);
    }
    if (args.isEmpty()) {
      err.print(Help.startHere(version()));
      return java.util.OptionalInt.of(USAGE);
    }
    return java.util.OptionalInt.empty();
  }

  /// What help was asked for, if any: `--version`; `--help`, `-h` or `help` for every command;
  /// `<command> --help` or `help <command>` for one; `gate --help` without its action, each
  /// action's.
  private static Optional<String> helpAsked(List<String> words) {
    if (words.isEmpty()) {
      return Optional.empty();
    }
    if (words.getFirst().equals("--version")) {
      return Optional.of("mutastic " + version() + "\n");
    }
    boolean help = words.getFirst().equals("help");
    if (!help && !words.contains("--help") && !words.contains("-h")) {
      return Optional.empty();
    }
    var asked = help ? words.subList(1, words.size()) : words;
    var command = Subcommand.at(asked);
    if (command.isEmpty() && !asked.isEmpty() && asked.getFirst().equals("gate")) {
      return Optional.of(
          Stream.of(Subcommand.GATE_OPEN, Subcommand.GATE_CHECK, Subcommand.GATE_CLOSE)
              .map(action -> Help.of(action, version()))
              .collect(Collectors.joining("\n")));
    }
    return Optional.of(
        command.map(each -> Help.of(each, version())).orElseGet(() -> Help.general(version())));
  }

  /// Where and how the result is shown: stdout and progress, the format, the words for results and
  /// the terminal's style.
  ///
  /// @param hints whether a run says what to run next (decision 74): unless `MUTASTIC_HINTS=0`
  private record Output(
      PrintStream out,
      PrintStream err,
      Progress progress,
      String format,
      Vocabulary words,
      Style style,
      GitHubRun github,
      boolean hints)
      implements AutoCloseable {
    /// Progress stops, and its live line goes, before whatever is said next.
    @Override
    public void close() {
      progress.close();
    }
  }

  /// A run on GitHub Actions (`GITHUB_ACTIONS=true`, unless `MUTASTIC_GITHUB=off`): where its
  /// annotations go, stderr, so a format's own output stays as it is; and the job summary's file.
  private record GitHubRun(
      boolean on, PrintStream err, java.util.Optional<java.nio.file.Path> summary) {
    static GitHubRun of(Terminal terminal, PrintStream err) {
      var env = terminal.env();
      boolean on =
          "true".equals(env.get("GITHUB_ACTIONS")) && !"off".equals(env.get("MUTASTIC_GITHUB"));
      var summary =
          java.util.Optional.ofNullable(env.get("GITHUB_STEP_SUMMARY"))
              .filter(file -> !file.isBlank())
              .map(java.nio.file.Path::of);
      return new GitHubRun(on, err, summary);
    }
  }

  private static Output output(
      Command command, PrintStream out, PrintStream err, Terminal terminal) {
    var format = command.format().orElse(terminal.defaultFormat());
    if (!FORMATS.contains(format)) {
      throw new ConfigException(
          "environment",
          "unknown format %s in MUTASTIC_FORMAT (one of %s)"
              .formatted(format, String.join(", ", FORMATS)));
    }
    return new Output(
        out,
        err,
        progress(command, err, format, terminal),
        format,
        words(command, terminal),
        style(command, terminal),
        GitHubRun.of(terminal, err),
        NextHints.on(terminal.env()));
  }

  /// The words for results: `--vocabulary`, else `MUTASTIC_VOCABULARY`, else plain.
  private static Vocabulary words(Command command, Terminal terminal) {
    var vocabulary = command.vocabulary().orElse(terminal.defaultVocabulary());
    if (!VOCABULARIES.contains(vocabulary)) {
      throw new ConfigException(
          "environment",
          "unknown vocabulary %s in MUTASTIC_VOCABULARY (one of plain, classic)"
              .formatted(vocabulary));
    }
    return Vocabulary.valueOf(vocabulary.toUpperCase(java.util.Locale.ROOT));
  }

  /// Progress on `err`, saying how many tests it found to suggest only when it looks for them.
  private static Progress progress(
      Command command, PrintStream err, String format, Terminal terminal) {
    var progress =
        new Progress(
            err,
            ProgressChoice.mode(command.progress(), format, terminal),
            Progress.Settings.of(terminal.env(), progressColour(command, terminal)));
    if (!command.suggestions() || command.verify()) {
      progress.notSuggesting();
    }
    return progress;
  }

  private static Style style(Command command, Terminal terminal) {
    var style = terminal.colour(command.colour()) ? Style.COLOUR : Style.PLAIN;
    style = terminal.links(command.links()) ? style.withLinks() : style;
    return style.withLabels(labels(terminal.defaultLabels()));
  }

  private static Style.Labels labels(String chosen) {
    return switch (chosen) {
      case "square" -> Style.Labels.SQUARE;
      case "rounded" -> Style.Labels.ROUNDED;
      case "off" -> Style.Labels.OFF;
      default ->
          throw new ConfigException(
              "environment",
              "unknown labels %s in MUTASTIC_PILLS (one of square, rounded, off)"
                  .formatted(chosen));
    };
  }

  /// A project read through its Gradle build: where it is, where mutastic keeps its files, its code
  /// as the output shows it, and when and how long reading it took.
  ///
  /// @param clocks both clocks when the run started: when, and how long the machine slept since
  /// @param leftOut the tests the run leaves out: `mutastic.yaml`'s, then `--exclude-tests`'s
  /// @param at the lines of the module's sources whose mutants the run is of (`--at`)
  /// @param built what stands for the arguments its build got; empty for none
  private record Prepared(
      Path directory,
      Path work,
      Project project,
      SourceView sources,
      Duration setup,
      Duration build,
      Slept clocks,
      List<LeftOut> leftOut,
      List<AtFiles.Lines> at,
      String built) {
    /// When the run started, on the reader's clock.
    ZonedDateTime startedAt() {
      return clocks.clock().atZone(java.time.ZoneId.systemDefault());
    }
  }

  private static Prepared prepare(Command command, BuildTool tool, Progress progress) {
    var clocks = Slept.now();
    var directory = command.directory().toAbsolutePath().normalize();
    var work = workDirectory(tool, directory, command.module(), command.suite());
    var request =
        new BuildTool.Request(directory, command.module(), work, typed(directory), command.suite());
    var built = built(command, tool, request, progress);
    progress.findingMutants();
    var leftOut = leftOut(command, built.project(), directory);
    var project = built.project();
    var setup = Duration.ofNanos(System.nanoTime() - clocks.awake());
    var sources =
        new SourceView(directory, project.sources(), project.testSources())
            .withClassSources(new ClassSources(project.classes()))
            .withInvocation(invocation(command, directory));
    var at = AtFiles.of(command.at(), directory, project);
    // A build plugin's own build got its own arguments, and mutastic ran none.
    var with = command.setup().isPresent() ? "" : BuildArgsKey.of(work, tool.arguments().words());
    return new Prepared(
        directory, work, project, sources, setup, built.took(), clocks, leftOut, at, with);
  }

  /// The tests a run leaves out: those under `exclude-tests:` in the module's nearest
  /// `mutastic.yaml`, each with its reason, then those `--exclude-tests` adds.
  private static List<LeftOut> leftOut(Command command, Project project, Path directory) {
    var configured =
        Configuration.read(Configuration.nearest(project.workingDirectory(), directory));
    return LeftOut.of(configured.excludedTests(), command.excludeTests());
  }

  /// A module read, and how long its build tool took building what the run needs.
  private record Read(Project project, Duration took) {}

  /// The module read through its build, which progress shows as it builds; or from what `--setup`
  /// says the build would, with nothing built.
  private static Read built(
      Command command, BuildTool tool, BuildTool.Request request, Progress progress) {
    if (command.setup().isPresent()) {
      var read = tool.read(request.directory(), command.module(), command.setup().get());
      return new Read(read, Duration.ZERO);
    }
    long start = System.nanoTime();
    var project = read(tool, request, progress);
    return new Read(project, Duration.ofNanos(System.nanoTime() - start));
  }

  /// The module read through its build, which progress shows as it builds.
  private static Project read(BuildTool tool, BuildTool.Request request, Progress progress) {
    progress.building(tool.building(request));
    return tool.read(request);
  }

  /// The project as typed, and its suite when it isn't the default: its tests are the suite's, so
  /// it's part of the project every command offered names.
  private static List<String> withSuite(List<String> target, String suite) {
    if (suite.equals(BuildTool.DEFAULT_SUITE)) {
      return target;
    }
    var named = new ArrayList<>(target);
    named.add("--suite=" + suite);
    return named;
  }

  /// How the commands mutastic offers run the module, from where mutastic was run.
  private static Invocation invocation(Command command, Path directory) {
    var here = Path.of("").toAbsolutePath().normalize();
    var target = withSuite(target(here, directory, command.module()), command.suite());
    return Invocation.of(command.commands(), target).building(command.buildArguments());
  }

  /// Where mutastic keeps the module's files, made or not.
  private static Path workPath(BuildTool tool, Path directory, String module, String suite) {
    var moduleWork = tool.workDirectory(directory, module);
    return suite.equals(BuildTool.DEFAULT_SUITE)
        ? moduleWork
        : moduleWork.resolve("suites").resolve(suite);
  }

  /// Where mutastic keeps the module's run record, logs and reports, made if it isn't there yet:
  /// with a setup a build plugin wrote, no build has run to make it. A suite but the default keeps
  /// its own, under `suites/`: its run never compares with another suite's.
  private static Path workDirectory(BuildTool tool, Path directory, String module, String suite) {
    var work = workPath(tool, directory, module, suite);
    try {
      Files.createDirectories(work);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return work;
  }

  private static HumanText humanText(Command command, Output output, SourceView sources) {
    return new HumanText(
            sources, command.threshold(), output.style(), detail(output.format()), output.words())
        .eachMutant(command.eachMutant())
        .withDocs(operatorDocs());
  }

  /// What `--experimental` and `MUTASTIC_EXPERIMENTAL` take to turn on ghosts.
  static final String GHOSTS = "ghosts";

  /// What the engine runs with: the command's choices, and the project's `mutastic.yaml`.
  private static Engine.Options options(Command command, Terminal terminal, Prepared prepared) {
    var directory = prepared.directory();
    return new Engine.Options(
            command.only(),
            command.confirmCatches(),
            command.workers().orElse(Engine.defaultWorkers()),
            command.suggestions() && !command.verify(),
            terminal.auditArid(),
            java.util.Set.of(),
            policy(command, prepared),
            command.since().map(since -> new Git(directory).changedSince(since)),
            command.experimental().contains(GHOSTS) || terminal.experimental().contains(GHOSTS))
        .withKillMatrix(command.killMatrix())
        .withShard(command.shard().orElse(Shard.WHOLE))
        .withTestsLeftOut(LeftOut.names(prepared.leftOut()))
        .withForceCoverage(command.forceCoverage())
        .withHistory(history(command, prepared))
        .withTimeoutCeiling(configuration(prepared).timeoutCeiling());
  }

  /// What earlier runs say of the tests' catches (decision 27): the module's watch, and, for a run
  /// of every mutant (or a share), the last comparable run's results when nothing it ran has
  /// changed since. A run of some mutants, of a change, or with another module's tests is compared
  /// with no run, as its record isn't kept or its code is never the same.
  private static FlakyHistory history(Command command, Prepared prepared) {
    var watched = new FlakyWatch(prepared.work()).read().keySet();
    if (command.subcommand() != Subcommand.RUN
        || command.partial()
        || command.since().isPresent()
        || !command.testsFrom().isEmpty()) {
      return new FlakyHistory(Map.of(), watched);
    }
    var now =
        RunRecord.before(
                prepared.project(),
                RunRecord.toolOf(List.of(codeSource(Engine.class), workerJar())))
            .under(OperatorSet.active(policy(command, prepared)))
            .leavingOut(LeftOut.names(prepared.leftOut()))
            .builtWith(prepared.built());
    var last =
        new RunRecords(recordsOf(prepared, command.shard()))
            .comparableTo(now)
            .filter(now::sameCodeAndToolAs);
    return new FlakyHistory(last.map(RunRecord::results).orElse(Map.of()), watched);
  }

  /// The project's say, from the module's nearest `mutastic.yaml` and the run's ignores, with the
  /// operators to run: the command's `--operators`, else `operators:`, else the defaults. One
  /// mutant, asked for by id, is looked for among every operator (`all`), so a stronger or extended
  /// one's id is found as any other's.
  private static Policy policy(Command command, Prepared prepared) {
    var directory = prepared.directory();
    var configured = Configuration.nearest(prepared.project().workingDirectory(), directory);
    var configuration = Configuration.read(configured);
    var chosen =
        !command.only().isEmpty()
            ? List.of("all")
            : command.operators().isEmpty() ? configuration.operators() : command.operators();
    var policy =
        configuration
            .policy(configured)
            .withIgnores(Ignores.read(directory).stream().map(Ignores.Entry::ignore).toList());
    policy = policy.withOperators(chosen, policy.mutators());
    try {
      OperatorSet.active(policy);
    } catch (OperatorSet.Unknown e) {
      throw unknownOperator(e, command, configuration);
    }
    return policy;
  }

  /// An operator nothing has: in `mutastic.yaml`, at its line; else in `--operators`, with the
  /// command corrected when one is close, in place of the list of what it takes.
  private static RuntimeException unknownOperator(
      OperatorSet.Unknown unknown, Command command, Configuration configuration) {
    if (command.operators().isEmpty()) {
      var place = configuration.place("operators:", unknown.name());
      return new ConfigException(
          "%s: %s"
              .formatted(
                  place.equals(Configuration.FILE)
                      ? configuration.place("operators:", "-" + unknown.name())
                      : place,
                  unknown.getMessage()));
    }
    var close = unknown.closest();
    return new UsageException(
        "option-value",
        "--operators: " + (close.isPresent() ? unknown.headline() : unknown.getMessage()),
        close.map(name -> Correction.of(unknown.name(), name)).orElse(null));
  }

  /// What `verify` says of each of its mutants, and whether every one passed. A twin is said with
  /// the result of the one it's the same as, which ran for it and decides; that one's own line
  /// comes only when it was named too.
  private static int verified(Report report, List<String> named, PrintStream out) {
    var results = report.results();
    var byId = new HashMap<String, MutantResult>();
    results.forEach(result -> byId.put(result.mutant().id(), result));
    int exit = PASSED;
    for (MutantResult result : results) {
      var mutant = result.mutant();
      var partner = mutant.sameAs().map(byId::get);
      if (partner.isPresent()) {
        out.printf(
            "mutastic: %s is the same as %s, which %s\n",
            mutant.id(), partner.get().mutant().id(), fate(report, partner.get()));
        exit = Math.max(exit, settled(partner.get()) ? PASSED : FAILED);
      } else if (named.contains(mutant.id())) {
        out.printf("mutastic: %s %s\n", mutant.id(), fate(report, result));
        exit = Math.max(exit, settled(result) ? PASSED : FAILED);
      }
    }
    return exit;
  }

  /// What `verify` says of one of its mutants after its id: caught, or skipped, which leaves
  /// nothing to catch, passes. A skipped mutant once read "isn't reached by any test", and an agent
  /// went looking for the test that should reach it.
  private static String fate(Report report, MutantResult result) {
    return switch (result.status()) {
      case CAUGHT ->
          "is caught by "
              + AgentText.catcher(Untrusted.value(result.caughtBy().orElse("a timeout")), result)
              + AgentText.evidence(result);
      case TIMED_OUT ->
          "is caught by a timeout"
              + result.ceiling().map(ceiling -> ": " + AgentText.timedOut(result)).orElse("")
              + AgentText.evidence(result);
      case MISSED -> "is still missed";
      case NOT_REACHED -> "isn't reached: " + AgentText.NOT_REACHED;
      case NOT_COVERED ->
          AgentText.onlyLeftOut(report, result)
              .map(only -> "isn't covered: " + only)
              .orElse("isn't reached by any test");
      case SKIPPED ->
          "is skipped (%s), so it isn't run and needs no test"
              .formatted(Untrusted.value(result.mutant().skipped().orElse("skipped")));
    };
  }

  /// Whether a mutant asked for by id passes: caught, or skipped, with nothing to catch.
  private static boolean settled(MutantResult result) {
    return result.status().detected() || result.status() == Status.SKIPPED;
  }

  /// Prints a finished run's result, with the reports written and how long writing them took.
  @FunctionalInterface
  private interface Printer {
    void print(
        Report report, Optional<Comparison> comparison, List<Path> written, Duration writing);
  }

  /// For one format: what hears about mutants as they finish, and what prints the result.
  private record Display(Listener listener, Printer printer) {}

  private static Display display(
      Command command, Prepared prepared, Output output, Optional<FailOnNew> judged) {
    var oneMutant = command.partial();
    return switch (output.format()) {
      case "jsonl" -> jsonl(command, prepared, output, judged);
      case "agent" -> {
        var agent = agentText(command, prepared, output, judged);
        var next = saying(command, prepared, output);
        var invocation = prepared.sources().invocation();
        yield new Display(
            output.progress(),
            (report, comparison, written, writing) ->
                output
                    .out()
                    .print(
                        agent.render(report, comparison, oneMutant, written)
                            + Hint.agentLines(next.after(report, writing), invocation)));
      }
      default -> human(command, prepared, output, judged);
    };
  }

  /// A person's formats: the summary, its Duration counting the reports' writing.
  private static Display human(
      Command command, Prepared prepared, Output output, Optional<FailOnNew> judged) {
    var plain = onTheLines(humanText(command, output, prepared.sources()), prepared);
    var human = judged.map(plain::failingOnNew).orElse(plain);
    var next = saying(command, prepared, output);
    return new Display(
        output.progress(),
        (report, comparison, written, writing) ->
            output
                .out()
                .print(
                    human.render(
                        report,
                        comparison,
                        run(command, prepared, written)
                            .writtenIn(writing)
                            .saying(next.after(report, writing)))));
  }

  /// What a run says to run next (decision 74), from its report and how long writing its reports
  /// took, which its Duration counts: nothing with `MUTASTIC_HINTS=0`.
  private static NextHints.Saying saying(Command command, Prepared prepared, Output output) {
    if (!output.hints()) {
      return NextHints.Saying.NOTHING;
    }
    var asked = asked(command, prepared, output);
    return (report, writing) ->
        NextHints.after(asked, report, prepared.setup().plus(report.took()).plus(writing));
  }

  private static NextHints.Asked asked(Command command, Prepared prepared, Output output) {
    var configured =
        Configuration.nearest(prepared.project().workingDirectory(), prepared.directory());
    return new NextHints.Asked(
        command,
        prepared.directory(),
        prepared.sources(),
        output.words(),
        Configuration.read(configured).skippedChecks());
  }

  /// What the engine tells of a run of every mutant: with hints on, a note naming the cheaper scope
  /// before a long wait.
  private static Listener planning(
      Command command, Prepared prepared, Output output, Listener listener) {
    return output.hints() && NextHints.everyMutant(command)
        ? NextHints.planning(asked(command, prepared, output), output.progress(), listener)
        : listener;
  }

  /// With `--at`, the human formats with a line counting the mutants on its lines, and their fates:
  /// `lines 17–20 of Pricing.java: 4 mutants, 3 caught, 1 missed`.
  private static HumanText onTheLines(HumanText human, Prepared prepared) {
    if (prepared.at().isEmpty()) {
      return human;
    }
    var named = prepared.at().stream().map(AtFiles.Lines::named).map(Untrusted::value).toList();
    return human.at(Options.listed(named, "and"));
  }

  /// The agent format, judged on new misses with `--fail-on-new`.
  private static AgentText agentText(
      Command command, Prepared prepared, Output output, Optional<FailOnNew> judged) {
    var plain =
        new AgentText(prepared.sources(), command.threshold(), output.words())
            .eachMutant(command.eachMutant());
    return judged.map(plain::failingOnNew).orElse(plain);
  }

  /// What the summary says of the run beyond its result: when and how long, the reports it wrote,
  /// and the tests it was told to leave out.
  private static HumanText.Run run(Command command, Prepared prepared, List<Path> written) {
    return new HumanText.Run(
        prepared.startedAt().toLocalTime(),
        prepared.setup(),
        written,
        command.partial(),
        prepared.leftOut(),
        prepared.build(),
        command.shard().isEmpty()
            ? html(command, written).map(ReportFiles::pagesFolder)
            : Optional.empty(),
        prepared.clocks().untilNow());
  }

  /// The events of a run, as it was judged, with when it started and the tests it left out.
  private static JsonEvents events(
      Command command, Prepared prepared, Output output, Optional<FailOnNew> judged) {
    var shown =
        new JsonEvents(
            output.out(),
            prepared.sources(),
            command.threshold(),
            shareOf(command, prepared),
            operatorDocs());
    return judged
        .map(shown::failingOnNew)
        .orElse(shown)
        .sleptFrom(prepared.clocks())
        .leavingOut(prepared.leftOut())
        .at(prepared.at().stream().map(AtFiles.Lines::typed).toList());
  }

  /// JSON Lines: the run's start now, each mutant as it finishes, and the result at the end.
  private static Display jsonl(
      Command command, Prepared prepared, Output output, Optional<FailOnNew> judged) {
    var events = events(command, prepared, output, judged);
    events.runStarted(prepared.project().name(), PropertyLibraries.of(prepared.project()));
    var next = saying(command, prepared, output);
    if (!command.testsFrom().isEmpty()) {
      // Each mutant's result is known only once every module's tests have run: all at the end.
      return new Display(
          output.progress(),
          (report, comparison, written, writing) -> {
            report.results().forEach(events::mutantFinished);
            events
                .saying(next.after(report, writing))
                .runFinished(report, comparison, listed(prepared, written), command.partial());
          });
    }
    return new Display(
        progressAndEvents(output.progress(), events),
        (report, comparison, written, writing) ->
            events
                .saying(next.after(report, writing))
                .runFinished(report, comparison, listed(prepared, written), command.partial()));
  }

  /// The files written, as `run-finished` lists them: from the project where they're in it.
  private static List<String> listed(Prepared prepared, List<Path> written) {
    return written.stream().map(file -> shownFrom(prepared.directory(), file)).toList();
  }

  private static Listener progressAndEvents(Progress progress, JsonEvents events) {
    return new ForwardingListener(progress) {
      @Override
      public void mutantFinished(MutantResult result) {
        super.mutantFinished(result);
        events.mutantFinished(result);
      }

      @Override
      public void mutantRevised(MutantResult result) {
        super.mutantRevised(result);
        events.mutantRevised(result);
      }
    };
  }

  /// What a full run keeps: its comparison with the last run, and the report files it wrote.
  ///
  /// @param writing how long writing the reports took, which the summary's Duration counts
  private record Kept(Optional<Comparison> comparison, List<Path> written, Duration writing) {
    static final Kept NOTHING = new Kept(Optional.empty(), List.of(), Duration.ZERO);
  }

  /// Compares with the last run under the same operators before keeping this one, then writes the
  /// report files.
  private static Kept keep(
      Command command, Prepared prepared, Tested tested, Optional<FailOnNew> judged) {
    var report = tested.report();
    var share = command.shard().map(shard -> shareEvents(prepared, shard));
    // A run with no mutant to run measured nothing: the last run that did stays the one `explain`
    // and the next run read, unless a report was asked for by name. A share's folder is its own.
    boolean measured = report.testsRan() || share.isPresent();
    var comparison =
        measured
            ? recorded(command, prepared, report, tested.otherTests())
            : Optional.<Comparison>empty();
    long writing = System.nanoTime();
    var written =
        new ArrayList<>(
            measured || !command.reports().equals(DEFAULT_REPORTS)
                ? writeReports(command, prepared, report, judged)
                : List.of());
    share.ifPresent(file -> written.add(file.toAbsolutePath().normalize()));
    var kept =
        new Kept(comparison, List.copyOf(written), Duration.ofNanos(System.nanoTime() - writing));
    if (share.isPresent()) {
      keepShare(command, prepared, report, kept);
    }
    return kept;
  }

  /// A share's events, kept for `--from-shards`: as `--format=jsonl` writes them, whatever the
  /// format shown.
  private static void keepShare(Command command, Prepared prepared, Report report, Kept kept) {
    Shares.keep(
        shareEvents(prepared, command.shard().orElseThrow()),
        out -> {
          var events =
              new JsonEvents(
                      out,
                      prepared.sources(),
                      command.threshold(),
                      shareOf(command, prepared),
                      operatorDocs())
                  .leavingOut(prepared.leftOut());
          events.runStarted(prepared.project().name(), PropertyLibraries.of(prepared.project()));
          report.results().forEach(events::mutantFinished);
          events.runFinished(report, kept.comparison(), listed(prepared, kept.written()), false);
        });
  }

  /// Where a share keeps its events, beside its run record.
  private static Path shareEvents(Prepared prepared, Shard shard) {
    return Shares.folder(prepared.work(), shard).resolve(Shares.EVENTS);
  }

  /// Which share of a split run this is, and what it ran on, when it's one.
  private static Optional<JsonEvents.Share> shareOf(Command command, Prepared prepared) {
    return command
        .shard()
        .map(shard ->
            new JsonEvents.Share(
                shard.number(), shard.of(), version(), RunRecord.codeOf(prepared.project())));
  }

  /// A file as a report's is listed: relative to the project where it's in it.
  private static String shownFrom(Path directory, Path file) {
    return file.startsWith(directory) ? slashed(directory.relativize(file)) : file.toString();
  }

  /// Keeps a run of every mutant as the last run (what `explain` and the next run's comparison
  /// read), with its comparison with the one before.
  private static Optional<Comparison> recorded(
      Command command, Prepared prepared, Report report, List<Path> otherTests) {
    if (report.scope().isPresent()) {
      // A change's score says nothing about the whole module's: no comparison, no record.
      return Optional.empty();
    }
    var records = new RunRecords(recordsOf(prepared, command.shard()));
    var record =
        RunRecord.of(
                prepared.project(),
                otherTests,
                RunRecord.toolOf(List.of(codeSource(Engine.class), workerJar())),
                report)
            .under(OperatorSet.active(policy(command, prepared)))
            .leavingOut(LeftOut.names(prepared.leftOut()))
            .builtWith(prepared.built());
    // Only an earlier run of the same project, in the same place, under the same operators, says
    // anything about this one. When the last run used others, it's said so instead.
    var comparison =
        records
            .comparableTo(record)
            .map(record::against)
            .or(() -> underOtherOperators(records, record, command, prepared));
    records.keep(record);
    RunTimes.keep(
        recordsOf(prepared, command.shard()), record, report, prepared.setup().plus(report.took()));
    return comparison;
  }

  /// The last run of this project, when it used other operators than `record`'s: by the set's name,
  /// `defaults`, when it was one.
  private static Optional<Comparison> underOtherOperators(
      RunRecords records, RunRecord record, Command command, Prepared prepared) {
    return records.newestFirst().stream()
        .findFirst()
        .filter(record::sameProjectAs)
        .filter(last -> !last.operators().isEmpty() && !last.operators().equals(record.operators()))
        .map(last -> Comparison.underOtherOperators(setNamed(last.operators(), command, prepared)));
  }

  /// The named set whose operators are `ids`, `defaults`, or how many there are.
  private static String setNamed(String ids, Command command, Prepared prepared) {
    var policy = policy(command, prepared);
    for (var set : List.of("defaults", "stronger", "extended", "all")) {
      if (ids.equals(operatorIds(policy.withOperators(List.of(set), policy.mutators())))) {
        return set;
      }
    }
    return "%d operators".formatted(ids.split(",", -1).length);
  }

  /// The ids of the operators a policy runs, sorted, as a run record keeps them.
  private static String operatorIds(Policy policy) {
    return OperatorSet.active(policy).stream()
        .map(io.mutastic.api.Operator::id)
        .sorted()
        .collect(Collectors.joining(","));
  }

  /// Where a run's records are kept: a share's apart, compared only with the same share's, so a
  /// whole run is never compared with a part of one.
  private static Path recordsOf(Prepared prepared, Optional<Shard> shard) {
    return shard.map(share -> Shares.folder(prepared.work(), share)).orElse(prepared.work());
  }

  /// The report files asked for, each whole, as they're written.
  private static List<Path> writeReports(
      Command command, Prepared prepared, Report report, Optional<FailOnNew> judged) {
    var directory = prepared.directory();
    var passed =
        judged
            .map(onNew -> onNew.passes(report))
            .orElseGet(() -> report.passes(command.threshold()));
    var files =
        new ReportFiles(
                directory, prepared.sources(), command.threshold(), version(), operatorDocs())
            .withRun(new ReportFiles.Run(prepared.startedAt().toInstant(), passed));
    var written = new ArrayList<Path>();
    for (var requested : command.reports()) {
      var file =
          requested
              .path()
              .map(directory::resolve)
              .orElse(prepared.work().resolve(defaultName(requested.kind())));
      files.write(requested.kind(), report, file);
      written.add(file.toAbsolutePath().normalize());
    }
    // The ids the output shows open the HTML report on their mutant, but not from a share's own
    // folder: its report is only part of the run.
    if (command.shard().isEmpty()) {
      html(command, written).ifPresent(html -> ReportFiles.writePages(report, html));
    }
    return written;
  }

  /// The HTML report among the files written, the last asked for, when one was.
  private static Optional<Path> html(Command command, List<Path> written) {
    Optional<Path> found = Optional.empty();
    var asked = command.reports();
    for (int at = 0; at < Math.min(asked.size(), written.size()); at++) {
      if (asked.get(at).kind().equals("html")) {
        found = Optional.of(written.get(at));
      }
    }
    return found;
  }

  private static int exitCode(Command command, Report report, Optional<FailOnNew> judged) {
    if (!report.failingAlone().isEmpty()) {
      return TESTS_FAIL; // a test fails on the unmutated code, as before any mutant
    }
    // Mutants asked for by id, or by their lines, pass when each is caught or skipped, as `verify`
    // does; a whole run, on its score, or with `--fail-on-new` on its new misses.
    if (command.partial()) {
      return report.results().stream().allMatch(Main::settled) ? PASSED : FAILED;
    }
    var passed =
        judged.map(found -> found.passes(report)).orElse(report.passes(command.threshold()));
    return passed ? PASSED : FAILED;
  }

  /// Where a report goes unless told: beside the run record.
  private static String defaultName(String kind) {
    return switch (kind) {
      case "json" -> "mutation.json";
      case "html" -> "mutation.html";
      case "sarif" -> "mutation.sarif";
      default -> "mutations.xml";
    };
  }

  /// The build's directory as it would be typed from where mutastic runs, for the commands a
  /// failure suggests: nothing when it's there.
  static String typed(Path directory) {
    return String.join(" ", target(Path.of("").toAbsolutePath().normalize(), directory, ":"));
  }

  /// The project as it would be typed from `here`: `samples/pricing :api`, a path relative to
  /// `here` when it's inside it, else absolute; nothing for `here` and its root project.
  static List<String> target(Path here, Path directory, String module) {
    var words = new ArrayList<String>();
    if (!directory.equals(here)) {
      words.add(
          directory.startsWith(here) ? slashed(here.relativize(directory)) : directory.toString());
    }
    if (!module.equals(":")) {
      words.add(module);
    }
    return words;
  }

  /// The live line's bold and dim, unless `NO_COLOR` or `--color=never` says no colour.
  private static boolean progressColour(Command command, Terminal terminal) {
    return !terminal.env().containsKey("NO_COLOR") && !command.colour().equals("never");
  }

  /// Where each operator is described, in this mutastic's own docs.
  private static OperatorDocs operatorDocs() {
    return new OperatorDocs(Help.docs(version()));
  }

  static String version() {
    var version = Main.class.getPackage().getImplementationVersion();
    return version == null ? "dev" : version;
  }

  private static Path codeSource(Class<?> type) {
    try {
      return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI());
    } catch (URISyntaxException e) {
      throw new IllegalStateException(e);
    }
  }

  /// The worker jar ships on mutastic's own classpath; the engine starts it in its own process.
  private static Path workerJar() {
    try {
      var worker = Class.forName("io.mutastic.worker.Worker", false, Main.class.getClassLoader());
      return Path.of(worker.getProtectionDomain().getCodeSource().getLocation().toURI());
    } catch (ClassNotFoundException | URISyntaxException e) {
      throw new IllegalStateException("mutastic's test worker is missing from its installation", e);
    }
  }

  /// The commands, and whether each works on one mutant. Every one that does must be offered for
  /// each mutant in the output (`MutantCommand`), and its tests check that. Each says how it's
  /// written, what it does and how it's used, for help and the docs.
  enum Subcommand {
    RUN(
        false,
        "run [DIR] [:MODULE] [OPTIONS]",
        "Mutate the code and run its tests against each mutant",
        "DIR is the build, here unless given, and :MODULE one of its modules: as Gradle names it"
            + " (:app), or as Maven's -pl takes it (:services/api). The run passes when the score"
            + " reaches the threshold, or with --fail-on-new when every mutant no test catches is"
            + " in the baseline, and the score reaches --threshold too when it's given. A full run writes report files, keeps a record the next run"
            + " compares with, and offers the commands to work on each missed mutant. A build that"
            + " needs an argument, where its JDK is, say, gets what follows -- on the line.",
        "0 when the score reaches the threshold, 1 when it doesn't; with --fail-on-new, 0 when"
            + " every mutant no test catches is in the baseline, and the score reaches any"
            + " --threshold given, 1 when not.",
        List.of(
            "mutastic run",
            "mutastic run samples/pricing --threshold=70",
            "mutastic run --since=HEAD",
            "mutastic run --since=main",
            "mutastic run . :core --tests-from=dependents")),
    VERIFY(
        true,
        "verify ID... [DIR] [:MODULE]",
        "Run mutants' tests: it passes when they catch every one not skipped",
        "How a fix is proved: each missed mutant offers it as \"done when\", and a card with"
            + " several mutants names them all.",
        "0 when it catches each mutant named, or the mutant is skipped; 1 while one is still missed.",
        List.of(
            "mutastic verify m855c8e3c",
            "mutastic verify m855c8e3c samples/pricing",
            "mutastic verify m855c8e3c m2e491c40")),
    EXPLAIN(
        true,
        "explain ID [DIR] [:MODULE]",
        "Everything known of one mutant, with its tests run",
        "Its card, the change in its bytecode, what its operator does, and its result in the last"
            + " full run.",
        "0 whatever the mutant's result: it explains, it doesn't judge.",
        List.of("mutastic explain m855c8e3c")),
    IGNORE(
        true,
        "ignore ID [DIR] [:MODULE] --reason=WHY",
        "Record a decision not to test one mutant",
        "It goes in .mutastic/ignores.yaml with its line and the reason, to commit and review, and"
            + " lapses when that line changes. --remove takes one back; ignore --prune takes away"
            + " every one that has lapsed. --propose records it in .mutastic/proposals.yaml"
            + " instead, for a person to accept with --accept: how a coding agent says a mutant"
            + " isn't worth a test, since until then it still counts as missed. A proposal that a"
            + " mutant is equivalent or unreachable says the one case where it differs, and why"
            + " that can't happen.",
        "0 when the decision is recorded, proposed, accepted or removed; 1 when --accept names a"
            + " mutant that isn't proposed, or --remove one that isn't ignored or proposed.",
        List.of(
            "mutastic ignore m855c8e3c --reason=\"only logs\"",
            "mutastic ignore m855c8e3c --propose --as=unreachable --reason=\"Differs only when"
                + " total is 100. That can't happen because prices end in 9.\"",
            "mutastic ignore --accept m855c8e3c",
            "mutastic ignore --remove m855c8e3c",
            "mutastic ignore --prune")),
    NEXT(
        false,
        "next [DIR] [:MODULE] [OPTIONS]",
        "Show the missed mutant most worth a test first, and why",
        "The missed mutants as a queue, one line's at a time, in the order a run ranks them: its"
            + " card, why it's first, and the command that says when it's done. --top shows the"
            + " first few, spread over the code. With a baseline, new misses come before the"
            + " baseline's. While the code under test is the same, it runs only the mutants the"
            + " last next left uncaught, so any a new test catches drop out. For an agent, one"
            + " task, and to run next again after it.",
        "0 when nothing missed is left; 1 while something is queued.",
        List.of(
            "mutastic next",
            "mutastic next --since=origin/main",
            "mutastic next --top=5",
            "mutastic next --format=agent")),
    BASELINE(
        false,
        "baseline [DIR] [:MODULE]",
        "Record every mutant missed now, so later misses are told from them",
        "Runs the mutants and writes each one missed or not covered, by id, to"
            + " .mutastic/baseline.yaml, to commit. From then on a miss that isn't in it is new:"
            + " gate holds only new misses, and next offers them first. It's never rewritten to"
            + " take in new misses: --prune runs the mutants and drops the baseline's that are"
            + " caught now.",
        "0 when the baseline is written or pruned; 1 when there's one already and --prune isn't"
            + " given.",
        List.of("mutastic baseline", "mutastic baseline --prune")),
    GATE_OPEN(
        false,
        "gate open [DIR] [:MODULE]",
        "Start gating a coding agent's task: keep where it starts",
        "Keeps the commit the task starts from, its ignores, and how many tests run and are"
            + " disabled, in the module's work directory, so gate check can say whether the task is"
            + " done. With --hook, once for each of the agent's sessions; at a later prompt, it"
            + " takes in the ignores made since the agent stopped.",
        "0 once it has kept where the task starts; 2 outside a git repository with a commit.",
        List.of("mutastic gate open", "mutastic gate open --hook=claude")),
    GATE_CHECK(
        false,
        "gate check [DIR] [:MODULE]",
        "Say whether a gated task is done: its changed lines' mutants caught",
        "Runs the tests and the mutants on the lines changed since gate open: the tests run even"
            + " with no mutant on those lines, and only a task that changed nothing skips them."
            + " The task is done when the tests pass, each mutant is caught or proposed for a"
            + " person to ignore, no ignore was made by the task, and no test was taken away or"
            + " disabled; until then it says what's left, as the agent"
            + " format does. With --hook it answers as the agent's hook, and lets the agent stop,"
            + " saying what's left, when it changed nothing since it was sent back, or after"
            + " --tries.",
        "0 when the task is done, 1 when it isn't, 2 when no task is open. With --hook, 0 either way: the answer is what it prints, a block or a message, as the agent's hooks read it, and with nothing open the agent may stop.",
        List.of("mutastic gate check", "mutastic gate check --hook=claude")),
    GATE_CLOSE(
        false,
        "gate close [DIR] [:MODULE]",
        "Stop gating a task: forget where it started",
        "The next gate open starts a new task.",
        "0 whether a task was open or not: it says which, or with --hook says nothing.",
        List.of("mutastic gate close")),
    MUTANTS(
        false,
        "mutants [DIR] [:MODULE]",
        "List the mutants, without running a test",
        "One line each: its id, place, operator, the change, and the method it's in; the last"
            + " line counts them. The build compiles the code, as the mutants are in its classes,"
            + " and no test runs. With --operators, it shows what those would add before a run,"
            + " and the line before the count estimates what they add to the tests' time, by the"
            + " last run's record; --estimate runs every test once to measure them first.",
        "0 once they're listed.",
        List.of("mutastic mutants", "mutastic mutants samples/pricing --operators=stronger")),
    INIT(
        false,
        "init --agents [DIR]",
        "Print notes for a coding agent's AGENTS.md or CLAUDE.md, and write them with --write",
        "The notes say how to check only the lines changed, close a miss, look into one and set"
            + " up CI, for the instructions an agent always loads: AGENTS.md, which most agents"
            + " read, or CLAUDE.md, Claude Code's. They're printed on stdout and nothing else, so"
            + " >> AGENTS.md works. --write puts them in DIR's AGENTS.md, or --write=FILE in that"
            + " file, in place of an older version's where there is one, else at its end. Their"
            + " first line names the version that wrote them, so a later init tells a stale copy.",
        "0 once the notes are printed, written, or found there already.",
        List.of(
            "mutastic init --agents",
            "mutastic init --agents --write",
            "mutastic init --agents --write=CLAUDE.md")),
    DOCTOR(
        false,
        "doctor [DIR] [:MODULE]",
        "Say what's wrong with a project's setup and tests, and what fixes each",
        "Reads mutastic.yaml, what's in .mutastic, a coding agent's notes and the last full run on"
            + " record. It builds nothing, runs no test and changes nothing. What's broken stops"
            + " mutastic doing what the project asks; what's to improve works, and could work"
            + " better: tests that run code and don't check it, code no test reaches, a baseline"
            + " to prune. Each has a name, and doctor: in mutastic.yaml skips one by it, with a"
            + " reason.",
        "0 when nothing is broken, whatever there is to improve; 1 when something is.",
        List.of(
            "mutastic doctor",
            "mutastic doctor samples/pricing",
            "mutastic doctor --format=agent"));

    final boolean takesMutantId;
    final String synopsis;
    final String summary;
    final String detail;

    /// How it exits, beyond the statuses every command shares (a usage error, failing tests).
    final String exits;

    // Always a List.of, which can't change: the check goes by the declared type, which can.
    @SuppressWarnings("ImmutableEnumChecker")
    final List<String> examples;

    Subcommand(
        boolean takesMutantId,
        String synopsis,
        String summary,
        String detail,
        String exits,
        List<String> examples) {
      this.takesMutantId = takesMutantId;
      this.synopsis = synopsis;
      this.summary = summary;
      this.detail = detail;
      this.exits = exits;
      this.examples = examples;
    }

    /// The command a command line gives, `mutastic gate check --hook=claude` say: the longest that
    /// matches, so `gate check`, not some shorter one.
    static Optional<Subcommand> in(String commandLine) {
      return java.util.Arrays.stream(values())
          .filter(command -> {
            var start = "mutastic " + command.word();
            return commandLine.equals(start) || commandLine.startsWith(start + " ");
          })
          .max(java.util.Comparator.comparingInt(command -> command.word().length()));
    }

    /// As typed: `run`, `gate open`.
    String word() {
      return name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
    }

    /// Its page in the docs: `run`, `gate-open`.
    String page() {
      return word().replace(' ', '-');
    }

    boolean gate() {
      return word().startsWith("gate ");
    }

    /// How many of `words`, from the first, name a command: two for `gate open`, one otherwise.
    static int length(List<String> words) {
      return words.size() > 1 && words.getFirst().equals("gate") ? 2 : 1;
    }

    /// The command `words` start with, if any.
    static Optional<Subcommand> at(List<String> words) {
      return words.isEmpty()
          ? Optional.empty()
          : of(String.join(" ", words.subList(0, length(words))));
    }

    static Optional<Subcommand> of(String word) {
      return java.util.Arrays.stream(values())
          .filter(command -> command.word().equals(word))
          .findFirst();
    }
  }

  /// The command line asks for something mutastic can't do: said with the command's usage, or with
  /// the command corrected when a close name says what was meant.
  static final class UsageException extends RuntimeException {
    @java.io.Serial private static final long serialVersionUID = 1L;

    private final String code;
    private final transient @Nullable Correction correction;

    UsageException(String message) {
      this(Failure.USAGE, message, null);
    }

    /// @param code what went wrong, set here where it's raised (decision 13): `needs-id`
    UsageException(String code, String message) {
      this(code, message, null);
    }

    /// @param code what went wrong, as the `run-failed` event names it: `unknown-option`
    UsageException(String code, String message, @Nullable Correction correction) {
      super(message);
      this.code = code;
      this.correction = correction;
    }

    String code() {
      return code;
    }

    Optional<Correction> correction() {
      return Optional.ofNullable(correction);
    }
  }

  /// A file mutastic reads (`mutastic.yaml`, a rules file, `.mutastic/ignores.yaml`), an
  /// environment variable or the git repository says something mutastic can't use. The fault isn't
  /// in the command line, so no usage follows: the message says where it is, the file and line.
  static class ConfigException extends RuntimeException {
    @java.io.Serial private static final long serialVersionUID = 1L;

    private final String code;

    ConfigException(String message) {
      this("config", message);
    }

    /// @param code what went wrong, as the `run-failed` event names it: `config`, `git` or
    ///   `environment`
    ConfigException(String code, String message) {
      super(message);
      this.code = code;
    }

    String code() {
      return code;
    }
  }

  /// A report file to write: `json`, `html` or `xml`, where the default isn't wanted.
  record RequestedReport(String kind, Optional<Path> path) {}

  /// `json` and `html`, unless `--report` says otherwise.
  static final List<RequestedReport> DEFAULT_REPORTS =
      List.of(
          new RequestedReport("json", Optional.empty()),
          new RequestedReport("html", Optional.empty()));

  /// How the result is shown, as the command line chose.
  ///
  /// @param format empty for the default, which depends on where output goes
  /// @param colour `auto`, `always` or `never`, as is `links`
  /// @param progress `auto`, `bar`, `counter` or `none`; empty when not given
  /// @param eachMutant a card for every missed mutant, not one for the mutants of each line
  record Shown(
      Optional<String> format,
      String colour,
      String links,
      Optional<String> progress,
      Optional<String> vocabulary,
      boolean eachMutant) {}

  /// How the project is built, and mutastic run on it.
  ///
  /// @param setup what a build plugin wrote of the project, so no build runs
  /// @param commands how the commands offered run mutastic
  /// @param arguments what was typed after `--` for the build tool: empty when nothing was
  record Built(Optional<Path> setup, String commands, Optional<List<String>> arguments) {}

  /// A command line, read.
  ///
  /// @param workers empty for the default, which depends on the machine
  /// @param extras what the run does besides running its mutants
  /// @param reports the report files to write after a full run
  /// @param experimental what's experimental that the run turns on: `ghosts`
  /// @param chosen which of the module's mutants it's of: those asked for by id or by their lines
  /// @param built how the project is built, and mutastic run on it
  record Command(
      Subcommand subcommand,
      Path directory,
      String module,
      Shown shown,
      Bar bar,
      Chosen chosen,
      Catches catches,
      Optional<Integer> workers,
      Extras extras,
      List<RequestedReport> reports,
      List<String> testsFrom,
      List<String> operators,
      List<String> excludeTests,
      String suite,
      Optional<String> since,
      Optional<Ignoring> ignore,
      Built built,
      Gating gating,
      java.util.Set<String> experimental,
      int top,
      Sharing sharing) {
    /// What a build plugin wrote of the project, with `--setup`.
    Optional<Path> setup() {
      return built.setup();
    }

    /// How the commands offered run mutastic.
    String commands() {
      return built.commands();
    }

    /// What was typed after `--` for the build tool: empty when nothing was.
    Optional<List<String>> buildArguments() {
      return built.arguments();
    }

    Optional<String> format() {
      return shown.format();
    }

    /// The score a run must reach, unless `--fail-on-new` judges it.
    int threshold() {
      return bar.threshold();
    }

    /// `--fail-on-new`: the run passes on the misses the baseline doesn't hold, not its score.
    boolean failOnNew() {
      return bar.failOnNew();
    }

    /// With `--fail-on-new`, the threshold given too, which the score must also reach.
    java.util.OptionalInt floor() {
      return bar.floor();
    }

    /// With `--shard`, the share of the mutants this run runs.
    Optional<Shard> shard() {
      return sharing.shard();
    }

    /// With `--from-shards`, the directory of the shares this run is made of.
    Optional<Path> fromShards() {
      return sharing.from();
    }

    boolean confirmCatches() {
      return catches.confirm();
    }

    /// The mutants asked for by id: `--only`'s, or the one a command such as `verify` is of.
    List<String> only() {
      return chosen.only();
    }

    /// The lines of source files whose mutants run, or are listed (`--at`).
    List<At> at() {
      return chosen.at();
    }

    /// Whether the run is of some mutants, asked for by id (`--only`) or by their lines (`--at`):
    /// each one's fate is its result, not a score, and it keeps no record and writes no report.
    boolean partial() {
      return !chosen.only().isEmpty() || !chosen.at().isEmpty();
    }

    /// Look for a test to suggest for each missed mutant.
    boolean suggestions() {
      return extras.suggestions();
    }

    /// `--force-coverage`: the coverage pass runs even with no mutant to run.
    boolean forceCoverage() {
      return extras.forceCoverage();
    }

    /// `mutants --estimate`: a coverage pass, to estimate each named set of operators by.
    boolean estimate() {
      return extras.estimate();
    }

    boolean killMatrix() {
      return catches.every();
    }

    Optional<String> vocabulary() {
      return shown.vocabulary();
    }

    String colour() {
      return shown.colour();
    }

    String links() {
      return shown.links();
    }

    Optional<String> progress() {
      return shown.progress();
    }

    boolean eachMutant() {
      return shown.eachMutant();
    }

    boolean verify() {
      return subcommand == Subcommand.VERIFY;
    }

    boolean explain() {
      return subcommand == Subcommand.EXPLAIN;
    }

    /// The same command, for `ignore`.
    Command ignoring(Ignoring how) {
      return new Command(
          subcommand,
          directory,
          module,
          shown,
          bar,
          chosen,
          catches,
          workers,
          extras,
          reports,
          testsFrom,
          operators,
          excludeTests,
          suite,
          since,
          Optional.of(how),
          built,
          gating,
          experimental,
          top,
          sharing);
    }

    /// The same command, on another build's directory and module.
    Command on(Path otherDirectory, String otherModule) {
      return new Command(
          subcommand,
          otherDirectory,
          otherModule,
          shown,
          bar,
          chosen,
          catches,
          workers,
          extras,
          reports,
          testsFrom,
          operators,
          excludeTests,
          suite,
          since,
          ignore,
          built,
          gating,
          experimental,
          top,
          sharing);
    }

    /// The same command, running the operators `named`: a gate check's, those its open chose.
    Command withOperators(List<String> named) {
      return new Command(
          subcommand,
          directory,
          module,
          shown,
          bar,
          chosen,
          catches,
          workers,
          extras,
          reports,
          testsFrom,
          List.copyOf(named),
          excludeTests,
          suite,
          since,
          ignore,
          built,
          gating,
          experimental,
          top,
          sharing);
    }

    /// The run `gate check` makes: this command's project and operators, on the lines changed since
    /// `base`, every mutant reported, no report files, and the tests run even with no mutant to
    /// run.
    Command runSince(String base) {
      return new Command(
          Subcommand.RUN,
          directory,
          module,
          shown,
          Bar.ANY_SCORE,
          Chosen.EVERY,
          catches,
          workers,
          // The tests always run: a change with no mutant on its lines (a constant, an import, a
          // log line) can still break one, and the gate mustn't pass it.
          new Extras(extras.suggestions(), true, false, false),
          List.of(),
          testsFrom,
          operators,
          excludeTests,
          suite,
          Optional.of(base),
          Optional.empty(),
          built,
          gating,
          experimental,
          top,
          Sharing.NONE);
    }

    static Command parse(String[] args) {
      var words = List.of(args);
      if (words.isEmpty()) {
        throw new UsageException("no command");
      }
      if (Subcommand.at(words).isEmpty()) {
        throw unknownCommand(words);
      }
      var subcommand = Subcommand.at(words).orElseThrow();
      var parser = new Parser(subcommand);
      var rest = new java.util.ArrayDeque<>(words.subList(Subcommand.length(words), args.length));
      while (!rest.isEmpty()) {
        parser.read(rest.removeFirst(), rest);
      }
      return parser.command(subcommand);
    }

    /// A first word that isn't a command, or `gate` without what to do: with the one close to it,
    /// if there's one.
    private static UsageException unknownCommand(List<String> words) {
      boolean gate = words.getFirst().equals("gate");
      if (gate && words.size() == 1) {
        return new UsageException(
            "unknown-command",
            "gate needs what to do: open, check or close. To see what each does:\n"
                + "  mutastic --help",
            null);
      }
      var typed = words.get(gate ? 1 : 0);
      if (!gate && typed.startsWith("-")) {
        return optionsFirst(words);
      }
      return noCommand(gate ? "gate" : "mutastic", typed, commandWords(gate));
    }

    /// `owner` has no command `typed`: with the one of `commands` close to it, if there's one.
    private static UsageException noCommand(String owner, String typed, List<String> commands) {
      var close = io.mutastic.api.Nearest.name(typed, commands);
      if (close.isPresent()) {
        return new UsageException(
            "unknown-command",
            "%s has no command %s. There's one called %s.".formatted(owner, typed, close.get()),
            Correction.of(typed, close.get()));
      }
      return new UsageException(
          "unknown-command",
          "%s has no command %s. To see its commands:\n  mutastic --help".formatted(owner, typed),
          null);
    }

    /// An option before the command, as the Rust edition answers it: the line with its command
    /// first, when there's one in it; else that a command goes first.
    private static UsageException optionsFirst(List<String> words) {
      for (int at = 1; at < words.size(); at++) {
        var from = words.subList(at, words.size());
        if (Subcommand.at(from).isPresent()) {
          var reordered = new ArrayList<>(from.subList(0, Subcommand.length(from)));
          reordered.addAll(words.subList(0, at));
          reordered.addAll(from.subList(Subcommand.length(from), from.size()));
          return new UsageException(
              "unknown-command",
              "mutastic takes its command first, then the command's options.\n  mutastic "
                  + String.join(" ", reordered.stream().map(Correction::quoted).toList()),
              null);
        }
      }
      return new UsageException(
          "unknown-command",
          "mutastic takes a command before its options, and %s isn't one. To see its commands:\n"
                  .formatted(words.getFirst())
              + "  mutastic --help",
          null);
    }

    /// The words that name a command: `run`, `gate`; after `gate`, `open`, `check` and `close`.
    private static List<String> commandWords(boolean gate) {
      return java.util.Arrays.stream(Subcommand.values())
          .filter(command -> !gate || command.gate())
          .map(command -> command.word().split(" ", -1)[gate ? 1 : 0])
          .distinct()
          .toList();
    }

    /// The arguments after the subcommand, read one at a time.
    private static final class Parser {
      private static final java.util.regex.Pattern MUTANT_ID =
          java.util.regex.Pattern.compile("m[0-9a-f]{8}");

      private final List<String> positional = new ArrayList<>();
      private Optional<String> format = Optional.empty();
      private int threshold = DEFAULT_THRESHOLD;

      /// Whether `--threshold` was given, which a `--fail-on-new` run holds too (decision 72).
      private boolean thresholdGiven;

      /// `--threshold`'s value, given on the command.
      private void threshold(int given) {
        threshold = given;
        thresholdGiven = true;
      }

      private boolean failOnNew = false;
      private List<String> only = List.of();
      private final List<At> at = new ArrayList<>();
      private boolean confirmCatches = false;
      private boolean eachMutant = false;
      private Optional<Integer> workers = Optional.empty();
      private String colour = "auto";
      private String links = "auto";
      private Optional<String> progress = Optional.empty();
      private boolean suggestions = true;
      private boolean forceCoverage = false;
      private boolean estimate = false;
      private @Nullable List<RequestedReport> reports = null;
      private Optional<String> vocabulary = Optional.empty();
      private final List<String> testsFrom = new ArrayList<>();
      private final List<String> operators = new ArrayList<>();
      private final java.util.Set<String> experimental = new java.util.LinkedHashSet<>();
      private final List<String> excludeTests = new ArrayList<>();
      private String suite = BuildTool.DEFAULT_SUITE;
      private Optional<String> since = Optional.empty();
      private String reason = "";
      private String kind = "";
      private boolean prune = false;
      private boolean remove = false;
      private boolean propose = false;
      private String hook = "";
      private int tries = 3;
      private int top = 1;
      private boolean killMatrix = false;
      private Optional<Shard> shard = Optional.empty();
      private Optional<Path> fromShards = Optional.empty();
      private boolean accept = false;
      private Optional<Path> setup = Optional.empty();
      private String commands = "mutastic";
      private Optional<List<String>> buildArguments = Optional.empty();

      private final Subcommand subcommand;

      /// The arguments the option being read was given in: itself, or itself and its value.
      private List<String> typed = List.of();

      Parser(Subcommand subcommand) {
        this.subcommand = subcommand;
      }

      /// Whether the argument before was `--since` without a value, which it may go without: the
      /// word after it is then the directory, so one that isn't a directory was its value.
      private boolean afterBareSince = false;

      void read(String arg, java.util.Deque<String> rest) {
        if (arg.equals(BuildArgs.START)) {
          buildArguments = Optional.of(List.copyOf(rest));
          rest.clear();
          return;
        }
        boolean sinceBefore = afterBareSince;
        afterBareSince = false;
        // The build plugins' form of an option, `-Dmutastic.only=ID`: how they pass their settings,
        // and how the commands they offer write them, so each parses back to the command it
        // stands for.
        var properties = Options.fromProperty(arg);
        if (properties.isPresent()) {
          byProperty = true;
          properties.get().forEach(each -> read(each, new java.util.ArrayDeque<>()));
          byProperty = false;
        } else if (arg.startsWith("--")) {
          int equals = arg.indexOf('=');
          var option = option(arg, equals);
          taken(option);
          var rested = rest.size();
          var value = value(option, arg, equals, rest);
          typed = rest.size() < rested ? List.of(arg, String.valueOf(value)) : List.of(arg);
          set(option, value);
        } else {
          positional(arg, sinceBefore);
        }
      }

      /// Whether the option being read came from a build plugin's `mutastic.` property: a plugin
      /// passes its settings to each of its goals, so one a command doesn't take is no mistake.
      private boolean byProperty = false;

      /// An option typed for a command that doesn't take it: doing the command without it would
      /// hide that it was meant for something.
      private void taken(Option option) {
        if (!byProperty
            && option.group() != Option.Group.BUILD_PLUGINS
            && !option.commands().contains(subcommand)) {
          throw new UsageException(
              "option-not-taken",
              "%s doesn't take %s".formatted(subcommand.word(), option.name()),
              null);
        }
      }

      /// `value`, if it's one of the option's choices.
      private String choice(Option option, String value) {
        if (!option.choices().contains(value)) {
          throw notOneOf(option.name(), value, option.choices(), "");
        }
        return value;
      }

      /// `option` doesn't take `value`: with the close one, as the option is written with `=`,
      /// whether it was given so or after a space; else what it takes.
      ///
      /// @param after what follows the value in the argument, `:build/report.json` for a report
      private UsageException notOneOf(
          String option, String value, List<String> choices, String after) {
        var close = io.mutastic.api.Nearest.name(value, choices);
        if (close.isEmpty()) {
          return new UsageException(
              "option-value",
              "%s takes %s, not %s".formatted(option, Options.listed(choices, "or"), value),
              null);
        }
        return new UsageException(
            "option-value",
            "%s has no value %s. There's one called %s.".formatted(option, value, close.get()),
            new Correction(typed, option + "=" + close.get() + after));
      }

      /// The option `arg` names, before any `=`.
      private Option option(String arg, int equals) {
        var name = equals < 0 ? arg : arg.substring(0, equals);
        return Options.find(name).orElseThrow(() -> unknownOption(arg, name));
      }

      /// An option no command has: with the one of this command's that's close to it, if any.
      private UsageException unknownOption(String arg, String name) {
        var names = Options.shownFor(subcommand).stream().map(Option::name).toList();
        var close = io.mutastic.api.Nearest.name(name, names, io.mutastic.api.Nearest::bare);
        var unknown = "%s has no option %s".formatted(subcommand.word(), name);
        if (close.isEmpty()) {
          return new UsageException(
              "unknown-option",
              (name.startsWith("--")
                      ? "%s. To see its options:\n  mutastic %s --help"
                      : "%s.\nmutastic's options are long ones, such as --format=full. To see them"
                          + " all:\n  mutastic %s --help")
                  .formatted(unknown, subcommand.word()),
              null);
        }
        return new UsageException(
            "unknown-option",
            "%s. There's one called %s.".formatted(unknown, close.get()),
            Correction.of(arg, close.get() + arg.substring(name.length())));
      }

      /// The value after `=`, or the next argument for an option that always takes one; null for a
      /// flag, and for `--since` without one.
      private static @Nullable String value(
          Option option, String arg, int equals, java.util.Deque<String> rest) {
        if (equals >= 0) {
          if (option.kind() == Option.Kind.FLAG) {
            throw new UsageException(option.name() + " takes no value");
          }
          return arg.substring(equals + 1);
        }
        return switch (option.kind()) {
          case FLAG, OPTIONAL_VALUE -> null;
          case VALUE, REPEATED -> {
            if (rest.isEmpty()) {
              // An ignore's reason, missing, is said as an ignore without one.
              if (option.name().equals("--reason")) {
                yield "";
              }
              throw missing(option, arg);
            }
            yield rest.removeFirst();
          }
        };
      }

      /// `option`, typed as `arg`, has no value: the values it takes, if only some, and the line
      /// with one to fill in.
      private static UsageException missing(Option option, String arg) {
        return new UsageException(
            "option-value",
            "%s needs a value%s."
                .formatted(
                    option.name(),
                    option.choices().isEmpty()
                        ? ""
                        : ", one of " + Options.listed(option.choices(), "or")),
            Correction.of(arg, option.placeholder()));
      }

      private void set(Option option, @Nullable String value) {
        if (flag(option.name())) {
          return;
        }
        var given = value == null ? "" : value;
        switch (option.name()) {
          case "--threshold" -> threshold(number(option, given, 0, 100));
          case "--since" -> since(value);
          case "--only" -> only = onlyIds(given);
          case "--at" -> at.addAll(At.parse(given));
          case "--tests-from" -> testsFrom.add(module(given));
          case "--operators" -> operators(given);
          case "--experimental" -> experimental.add(choice(option, given));
          case "--exclude-tests" -> excludeTests(given);
          case "--suite" -> suite = suite(given);
          case "--workers" -> workers = Optional.of(number(option, given, 1, Integer.MAX_VALUE));
          case "--report" -> report(given);
          case "--format" -> format = Optional.of(choice(option, given));
          case "--vocabulary" -> vocabulary = Optional.of(choice(option, given));
          case "--color" -> colour = choice(option, given);
          case "--hyperlinks" -> links = choice(option, given);
          case "--progress" -> progress = Optional.of(choice(option, given));
          default -> setIgnoringOrForAPlugin(option, given);
        }
      }

      /// A run's flag, given: on, or for `--no-suggestions`, suggestions off. False for any other
      /// option, which is set otherwise.
      private boolean flag(String name) {
        switch (name) {
          case "--fail-on-new" -> failOnNew = true;
          case "--confirm-catches" -> confirmCatches = true;
          case "--each-mutant" -> eachMutant = true;
          case "--no-suggestions" -> suggestions = false;
          case "--force-coverage" -> forceCoverage = true;
          case "--estimate" -> estimate = true;
          default -> {
            return false;
          }
        }
        return true;
      }

      /// `--only=ID[,ID…]`'s ids: an empty one, from `--only=` or a comma too many, is no id.
      private static List<String> onlyIds(String given) {
        var ids = List.of(given.split(",", -1));
        if (given.isBlank()) {
          throw new UsageException("--only needs a mutant's id: --only=ID, as a card shows it");
        }
        if (ids.stream().anyMatch(String::isBlank)) {
          throw new UsageException(
              "--only=%s has an empty id between its commas: --only=ID,ID".formatted(given));
        }
        return ids;
      }

      /// `--since=REF`, or a bare `--since`, whose ref may be the word after it.
      private void since(@Nullable String value) {
        since = Optional.of(value == null ? "" : value);
        afterBareSince = value == null;
      }

      /// `ignore`'s own options, and those the build plugins pass.
      private void setIgnoringOrForAPlugin(Option option, String given) {
        switch (option.name()) {
          case "--reason" -> reason = given.strip();
          case "--as" -> kind = choice(option, given);
          case "--remove" -> remove = true;
          case "--propose" -> propose = true;
          case "--accept" -> accept = true;
          case "--prune" -> prune = true;
          case "--hook" -> {
            hook = choice(option, given);
            progress = Optional.of("none"); // a hook's stderr is the agent's to read, not progress
          }
          case "--tries" -> tries = number(option, given, 1, 100);
          case "--top" -> top = number(option, given, 1, io.mutastic.report.Queue.MOST);
          case "--kill-matrix" -> killMatrix = true;
          case "--shard" -> shard = Optional.of(shard(option, given));
          case "--from-shards" -> fromShards = Optional.of(Path.of(given));
          case "--setup" -> setup = Optional.of(Path.of(given));
          case "--commands" -> commands = commands(given);
          case "--agents", "--write" -> {
            // init's own, which it reads itself: no other command takes them
          }
          default -> throw new IllegalStateException("no reader for " + option.name());
        }
      }

      /// `--suite=integrationTest`: a name the build tool checks.
      private static String suite(String value) {
        if (value.isBlank() || value.contains("/") || value.startsWith("-")) {
          throw new UsageException(
              "--suite takes a test suite's name, as integrationTest; not " + value);
        }
        return value.strip();
      }

      /// `--exclude-tests=RacyTest,com.example.PortTest,PricingTest#bigOrders(Cart, int)`: test
      /// classes by name or full name, or one method of one, split as [TestNames#split] splits
      /// them, since an overload's parameter types have commas of their own.
      private void excludeTests(String value) {
        excludeTests.addAll(TestNames.split(value));
      }

      /// `--operators=stronger,-stream`: each word, checked when the project's operators are known.
      private void operators(String value) {
        for (String word : value.split(",", -1)) {
          if (!word.isBlank()) {
            operators.add(word.strip());
          }
        }
      }

      /// `--report=kind[:path]`.
      private void report(String value) {
        int colon = value.indexOf(':');
        var kind = colon < 0 ? value : value.substring(0, colon);
        if (!Options.REPORT_KINDS.contains(kind)) {
          throw notOneOf("--report", kind, Options.REPORT_KINDS, value.substring(kind.length()));
        }
        if (reports == null) {
          reports = new ArrayList<>(); // the first --report replaces the defaults
        }
        if (!kind.equals("none")) {
          reports.add(
              new RequestedReport(
                  kind,
                  colon < 0 ? Optional.empty() : Optional.of(Path.of(value.substring(colon + 1)))));
        }
      }

      /// `2/4`: the second of four shares, each from 1 to how many there are.
      private static Shard shard(Option option, String value) {
        var parts = value.split("/", -1);
        if (parts.length != 2) {
          throw new UsageException(
              "%s needs a share and how many, as 2/4, not %s".formatted(option.name(), value));
        }
        int of = number(option, parts[1], 1, Shard.MOST);
        int number = number(option, parts[0], 1, of);
        return new Shard(number, of);
      }

      private static String commands(String value) {
        try {
          Invocation.of(value, List.of());
          return value;
        } catch (IllegalArgumentException e) {
          throw new UsageException(String.valueOf(e.getMessage()));
        }
      }

      /// A directory or `:module`. After `--since` without a value, a word that isn't a directory
      /// was meant as its value, which needs `=`: `--since main` reads as the default branch and a
      /// directory called main.
      private void positional(String arg, boolean sinceBefore) {
        if (arg.startsWith("-") && arg.length() > 1) {
          int equals = arg.indexOf('=');
          throw unknownOption(arg, equals < 0 ? arg : arg.substring(0, equals));
        }
        if (sinceBefore && !arg.startsWith(":") && !Files.isDirectory(Path.of(arg))) {
          throw new UsageException(
              "there's no directory %s: for the changes since %s, write --since=%s"
                  .formatted(arg, arg, arg));
        }
        positional.add(arg);
      }

      Command command(Subcommand subcommand) {
        if (subcommand == Subcommand.IGNORE) {
          return ignoring();
        }
        if (subcommand == Subcommand.BASELINE) {
          // `baseline --prune`: an ignore's prune, of the baseline's mutants the tests catch now.
          return built(subcommand).ignoring(new Ignoring(prune, false, "", "", false, false));
        }
        if (subcommand == Subcommand.VERIFY) {
          only = mutantIds();
        } else if (subcommand.takesMutantId) {
          only = List.of(mutantId(subcommand.word()));
        }
        return built(subcommand);
      }

      /// `ignore ID --reason=…`, or `ignore --prune`.
      private Command ignoring() {
        if (!prune) {
          only = List.of(mutantId("ignore"));
          if (!remove && !accept && reason.isBlank()) {
            throw new UsageException(
                "needs-id",
                "ignore needs a reason, for whoever reviews it:\n  mutastic ignore %s%s"
                    .formatted(only.getFirst(), withReason()));
          }
        }
        if (propose && (accept || remove || prune)) {
          throw new UsageException(
              "--propose records a proposal: not with --accept, --remove or --prune");
        }
        if (propose) {
          checkArgued();
        }
        return built(Subcommand.IGNORE)
            .ignoring(new Ignoring(prune, remove, reason, kind, propose, accept));
      }

      /// A proposal's reason, which a person checks in place of a test: filled in, and for a mutant
      /// said to be equivalent or unreachable, saying why its case can't happen.
      private void checkArgued() {
        if (MutantCommand.Reason.unfilled(this.reason)) {
          throw new UsageException(
              "the reason still has the template's <case> or <why>: fill them in, as"
                  + " --reason=\"Differs only when count is negative. That can't happen because"
                  + " count is a size.\"");
        }
        if (MutantCommand.Reason.ARGUED.contains(kind)
            && !MutantCommand.Reason.argued(this.reason)) {
          throw new UsageException(
              ("a proposal that a mutant is %s needs a reason a person can check: the one case"
                      + " where it differs, and why that can't happen, with a because:"
                      + " --reason=\"%s\"")
                  .formatted(kind, MutantCommand.Reason.TEMPLATE));
        }
      }

      /// `verify`'s ids: every word before the directory that is one, `m` and eight hex digits, or
      /// several split by commas, as a card's `done when` writes them.
      private List<String> mutantIds() {
        var ids = new ArrayList<>(List.of(mutantId("verify").split(",", -1)));
        while (!positional.isEmpty() && MUTANT_ID.matcher(positional.getFirst()).matches()) {
          ids.add(positional.removeFirst());
        }
        return ids;
      }

      /// The id first, or several split by commas: taking a directory for one would read the
      /// current directory as the project, and say it isn't a build.
      private String mutantId(String subcommand) {
        if (positional.isEmpty()) {
          throw new UsageException("needs-id", needsAnId(subcommand, ""));
        }
        var given = positional.getFirst();
        for (String id : given.split(",", -1)) {
          if (!MUTANT_ID.matcher(id).matches()) {
            throw new UsageException("needs-id", notAnId(subcommand, given));
          }
        }
        return positional.removeFirst();
      }

      /// `given` where the id goes: a directory, a module or something else.
      private static String notAnId(String subcommand, String given) {
        if (given.startsWith(":")) {
          return "%s is a module, not a mutant id. %s"
              .formatted(given, needsAnId(subcommand, given));
        }
        if (Files.isDirectory(Path.of(given))) {
          return "%s is a directory, not a mutant id. %s"
              .formatted(given, needsAnId(subcommand, given));
        }
        return "%s isn't a mutant id. %s".formatted(given, needsAnId(subcommand, ""));
      }

      /// What `subcommand` needs first, as a run names a mutant, with `after`, the directory or
      /// module given, after it, and for `ignore` its reason.
      private static String needsAnId(String subcommand, String after) {
        return ("%s needs a mutant id first, an m and eight hex digits as a run prints them:\n"
                + "  mutastic %s <id>%s%s")
            .formatted(
                subcommand,
                subcommand,
                after.isEmpty() ? "" : " " + Correction.quoted(after),
                subcommand.equals("ignore") ? " --reason=\"<why>\"" : "");
      }

      /// The rest of an ignore's command line, its directory and module as given, and its options,
      /// with a reason to fill in.
      private String withReason() {
        var words = new ArrayList<String>();
        positional.forEach(word -> words.add(" " + Correction.quoted(word)));
        words.add(" --reason=\"<why>\"");
        if (!kind.isEmpty()) {
          words.add(" --as=" + kind);
        }
        if (propose) {
          words.add(" --propose");
        }
        return String.join("", words);
      }

      /// What's left once the ids are taken is a directory and a `:module`, each at most once: any
      /// other word was meant for something, and doing the command without it would hide that.
      private void noStrayWords(Subcommand subcommand) {
        var stray = new ArrayList<>(positional);
        stray.stream().filter(arg -> !arg.startsWith(":")).findFirst().ifPresent(stray::remove);
        stray.stream().filter(arg -> arg.startsWith(":")).findFirst().ifPresent(stray::remove);
        if (!stray.isEmpty()) {
          throw new UsageException(
              "extra-words",
              "%s doesn't take %s: mutastic %s"
                  .formatted(subcommand.word(), String.join(" ", stray), subcommand.synopsis));
        }
      }

      /// The command, once nothing is left over.
      private Command built(Subcommand subcommand) {
        noStrayWords(subcommand);
        explainsIn(subcommand);
        return assembled(subcommand, directory(), module());
      }

      /// `explain` shows its text, or the events a run's JSON Lines has for the mutant and then
      /// what the text says of it: no other format has an explanation to give. Nor has `doctor` a
      /// card to shorten or group.
      private void explainsIn(Subcommand subcommand) {
        if (subcommand == Subcommand.EXPLAIN
            && format.filter(chosen -> !EXPLAIN_FORMATS.contains(chosen)).isPresent()) {
          throw new UsageException(
              "explain takes --format=full or --format=jsonl, not --format=" + format.get());
        }
        if (subcommand == Subcommand.DOCTOR
            && format.filter(chosen -> !DoctorCommand.FORMATS.contains(chosen)).isPresent()) {
          throw new UsageException(
              "doctor takes --format=full, --format=agent or --format=jsonl, not --format="
                  + format.get());
        }
      }

      private Command assembled(Subcommand subcommand, Path directory, String module) {
        return new Command(
            subcommand,
            directory,
            module,
            new Shown(format, colour, links, progress, vocabulary, eachMutant),
            bar(subcommand),
            new Chosen(only, at),
            new Catches(confirmCatches, killMatrix),
            workers,
            new Extras(suggestions, forceCoverage, estimate, reports != null && !reports.isEmpty()),
            reports == null ? DEFAULT_REPORTS : List.copyOf(reports),
            List.copyOf(testsFrom),
            List.copyOf(operators),
            List.copyOf(excludeTests),
            suite,
            since,
            Optional.empty(),
            new Built(setup, commands, buildArguments),
            new Gating(hook, tries),
            java.util.Set.copyOf(experimental),
            top,
            sharing(subcommand));
      }

      /// What the run must clear. `--fail-on-new` judges a run of the module, not mutants asked for
      /// by id, each of which passes when it's caught; another command takes no notice of it, as a
      /// build plugin may pass it to each.
      private Bar bar(Subcommand subcommand) {
        if (!only.isEmpty() && !at.isEmpty()) {
          throw new UsageException(
              "--only and --at both choose the mutants that run: give one, the ids or the lines");
        }
        var some = choosing();
        if (subcommand == Subcommand.RUN && failOnNew && !some.isEmpty()) {
          throw new UsageException(
              ("--fail-on-new judges a run of the module on its new misses: not with %s, whose"
                      + " mutants each pass when they're caught")
                  .formatted(some));
        }
        return new Bar(threshold, failOnNew && subcommand == Subcommand.RUN, thresholdGiven);
      }

      /// The option that chose some of the mutants, `--only` or `--at`; empty when none did.
      private String choosing() {
        if (!only.isEmpty()) {
          return "--only";
        }
        return at.isEmpty() ? "" : "--at";
      }

      /// A run is a share or made of them, not both; made of them, it runs no mutants itself, so
      /// the options for what runs are the shares'.
      private Sharing sharing(Subcommand subcommand) {
        if (fromShards.isPresent()
            && subcommand != Subcommand.RUN
            && subcommand != Subcommand.BASELINE) {
          throw new UsageException(
              "shards", "--from-shards is run's and baseline's: mutastic run --from-shards=DIR");
        }
        var clash = fromShards.isPresent() ? clashWithShares() : Optional.<String>empty();
        if (clash.isPresent()) {
          throw new UsageException(
              "shards",
              ("--from-shards puts the shares' results together as the whole run, and runs no"
                      + " mutant itself: not with %s, which the shares run with")
                  .formatted(clash.get()));
        }
        return new Sharing(shard, fromShards);
      }

      /// The first thing given that's for running mutants, which a run made of shares doesn't do.
      private Optional<String> clashWithShares() {
        var given = new java.util.LinkedHashMap<String, Boolean>();
        given.put("--shard", shard.isPresent());
        given.put("a mutant asked for by id", !only.isEmpty());
        given.put("--at", !at.isEmpty());
        given.put("--since", since.isPresent());
        given.put("--tests-from", !testsFrom.isEmpty());
        given.put("--force-coverage", forceCoverage);
        return given.entrySet().stream()
            .filter(java.util.Map.Entry::getValue)
            .map(java.util.Map.Entry::getKey)
            .findFirst();
      }

      /// `:app`: another module, named as the module run is; or `dependents`, every module that
      /// depends on this one.
      private static String module(String value) {
        if (!value.equals(DEPENDENTS) && (!value.startsWith(":") || value.length() < 2)) {
          throw new UsageException(
              "--tests-from takes a module, as :app, or dependents; not " + value);
        }
        return value;
      }

      private String module() {
        return positional.stream().filter(arg -> arg.startsWith(":")).findFirst().orElse(":");
      }

      private Path directory() {
        return positional.stream()
            .filter(arg -> !arg.startsWith(":"))
            .findFirst()
            .map(Path::of)
            .orElse(Path.of("."));
      }
    }

    /// `value` as a whole number from `min` to `max`.
    private static int number(Option option, String value, int min, int max) {
      int number;
      try {
        number = Integer.parseInt(value);
      } catch (NumberFormatException e) {
        throw new UsageException("%s needs a whole number, not %s".formatted(option.name(), value));
      }
      if (number < min || number > max) {
        throw new UsageException(
            max == Integer.MAX_VALUE
                ? "%s is at least %d, not %d".formatted(option.name(), min, number)
                : "%s is from %d to %d, not %d".formatted(option.name(), min, max, number));
      }
      return number;
    }
  }
}
