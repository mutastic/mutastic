package io.mutastic.cli;

import io.mutastic.cli.Option.Group;
import io.mutastic.output.HelpLayout;
import java.util.ArrayList;
import java.util.List;

/// What `mutastic --help`, `mutastic <command> --help` and a usage error print, written from
/// [Options] and the commands' own descriptions, so help can't offer an option the parser doesn't
/// take, nor leave out one it does.
final class Help {
  private Help() {}

  /// Where the latest release's documentation is.
  static final String DOCS = "https://docs.mutastic.io/";

  /// `0.3.1`: a release, whose docs are its line's, `0.3`.
  private static final java.util.regex.Pattern RELEASE =
      java.util.regex.Pattern.compile("(?<major>\\d+)\\.(?<minor>\\d+)\\.\\d+");

  /// The docs for `version`: a release's own line, `https://docs.mutastic.io/v0.3/`, so an older
  /// install reads what it does; the latest release's for a build from source.
  static String docs(String version) {
    var release = RELEASE.matcher(version);
    return release.matches()
        ? DOCS + "v" + release.group("major") + "." + release.group("minor") + "/"
        : DOCS;
  }

  private static final int WIDTH = HelpLayout.WIDTH;

  /// A name and what it means: an exit status, an environment variable.
  ///
  /// @param meaning one line, for `--help`
  /// @param detail more, for the docs' reference; empty when the meaning says it all
  record Entry(String name, String meaning, String detail) {
    Entry(String name, String meaning) {
      this(name, meaning, "");
    }
  }

  /// What each exit status means.
  static final List<Entry> EXIT_CODES =
      List.of(
          new Entry(
              "0",
              "The score reaches the threshold, or with --fail-on-new no miss is new; for verify,"
                  + " the mutant is caught or skipped; for gate check, the task is done"),
          new Entry(
              "1",
              "The score is below the threshold, or with --fail-on-new a miss is new; for verify,"
                  + " the mutant is still missed; for gate check, the task isn't done; for next,"
                  + " something is queued; for ignore --accept or --remove, the mutant isn't"
                  + " proposed or ignored; for baseline, there's one already, or none to prune;"
                  + " for doctor, something is broken"),
          new Entry("2", "A usage error, or a build mutastic couldn't read"),
          new Entry(
              "3",
              "The tests fail without any mutant: before the mutants run, or, for a test that"
                  + " caught one, when run again on its own after them"),
          new Entry("4", "mutastic itself went wrong"));

  static final List<Entry> ENVIRONMENT =
      List.of(
          new Entry(
              "MUTASTIC_FORMAT",
              "The format when --format isn't given",
              "For a machine or a CI job that always wants the same format, `concise` say."),
          new Entry(
              "MUTASTIC_AGENT=1",
              "The agent format, for coding agents; 0 for neither it nor an agent's progress",
              "A coding agent's harness is seen by its own variable (`CLAUDECODE` and the rest),"
                  + " so mutastic answers in the format agents read best; 1 says so anywhere else."
                  + " 0 says no agent runs it, where a harness's variable is set but a person"
                  + " reads the output. `--format` and `MUTASTIC_FORMAT` still win."),
          new Entry(
              "MUTASTIC_VOCABULARY",
              "plain or classic, when --vocabulary isn't given",
              "`classic` says killed and survived instead of caught and missed. The JSON report"
                  + " and the event stream always use the standard names."),
          new Entry(
              "MUTASTIC_PILLS",
              "Labels: square (the default), rounded (for a Nerd Font) or off",
              "How labels such as MISSED and PASS are drawn. `rounded` needs a terminal font with"
                  + " Nerd Font glyphs; `off` leaves out the coloured blocks and keeps the words."),
          new Entry(
              "MUTASTIC_ARID=audit",
              "Run the mutants the arid filters skip, and say what happened",
              "Adds an Arid audit row to the summary: how many of those mutants ran, and how many"
                  + " the tests caught."),
          new Entry(
              "MUTASTIC_EXPERIMENTAL=ghosts",
              "Turn on something experimental in every run, as --experimental does",
              "By comma, beside any `--experimental` given. `ghosts` inserts the call most sites"
                  + " like a write make and one doesn't, and says whether any test notices; a ghost"
                  + " is never in the score, the counts or the gate."),
          new Entry(
              "MUTASTIC_GITHUB=off",
              "No GitHub Actions annotations or job summary",
              "On GitHub Actions (`GITHUB_ACTIONS=true`), a full run annotates the line of each of"
                  + " its first ten misses and adds a summary to the job's page. `off` leaves them"
                  + " out."),
          new Entry(
              "MUTASTIC_GATE_BUDGET",
              "Seconds a hooked gate check may take",
              "600 unless set: what the agents' plugins' Stop hook allows. The check waits for the"
                  + " count of the task's start only as long as this leaves, and hands over before"
                  + " it runs when its last run took longer."),
          new Entry(
              "MUTASTIC_GATE_COUNT_WAIT",
              "Seconds gate check waits for the count of the task's start",
              "240 unless set. A count not done by then is left, and a pass says the check"
                  + " compared the tests' annotations only."),
          new Entry(
              "MUTASTIC_JAVA_HOME",
              "The JDK mutastic runs on, 25 or later",
              "Unless set, the newest JDK 25 or later of `JAVA_HOME` and those installed where"
                  + " SDKMAN, asdf, mise, Gradle, IntelliJ, Homebrew, macOS and Linux keep them."
                  + " Your build and its tests keep the `JAVA_HOME` and `PATH` you gave them."),
          new Entry(
              "MUTASTIC_BUILD_ARGS",
              "Arguments for the build tool, unless the command line gives some",
              "Split at spaces, with quotes around an argument that has some: `--offline -Pci`. The"
                  + " tests don't get them, and no command mutastic offers repeats them, so a secret"
                  + " goes here rather than after `--`. It replaces `build:`'s `args:` in"
                  + " `mutastic.yaml`."),
          new Entry(
              "MUTASTIC_PROGRESS",
              "auto, bar, counter or none, when --progress isn't given",
              "For a Gradle or Maven build, or a CI job, that always wants the same. Any other"
                  + " value is refused."),
          new Entry(
              "MUTASTIC_TERM_PROGRESS",
              "true or false: whether the terminal's tab shows the run's progress",
              "Unset, it does in Windows Terminal, ConEmu, Ghostty and WezTerm, which say they"
                  + " draw it. Cargo's `CARGO_TERM_PROGRESS_TERM_INTEGRATION` is read too."),
          new Entry(
              "MUTASTIC_HEARTBEAT",
              "Seconds a log may go without a progress line",
              "30 unless set. Off a terminal, a line with the phase, its counts and its clock is"
                  + " printed whenever this long has passed since the last. A value that isn't a"
                  + " number above 0 is refused."),
          new Entry(
              "MUTASTIC_HINTS=0",
              "No hints of what to run next",
              "After a run, the `hint:` lines of the summary and the agent format, and"
                  + " `run-finished`'s `hints`, say what to run next, with every value filled in,"
                  + " only where it"
                  + " applies: `explain` for one miss, `next` for several, and after a run of every"
                  + " mutant that took two minutes or more, the `--since` that checks only your"
                  + " branch's or your uncommitted changes, which a progress note names before a"
                  + " long run too. 0 leaves them all out."),
          new Entry(
              "NO_COLOR",
              "No colour",
              "Set to anything, it turns colour off, as it does for many tools."),
          new Entry(
              "FORCE_COLOR",
              "Colour even off a terminal",
              "Set to anything, it turns colour on where mutastic can't tell a person is reading,"
                  + " such as a CI log that shows colour. It wins over `NO_COLOR`."),
          new Entry("TERM=dumb", "No colour, unless `FORCE_COLOR` is set, and progress as lines"),
          new Entry(
              "CI",
              "Progress as lines, not redrawn in place",
              "Set to anything but `false` or `0`; as are `TF_BUILD`, `GITHUB_ACTIONS`,"
                  + " `GITLAB_CI`, `BUILDKITE`, `JENKINS_URL`, `TEAMCITY_VERSION` and `CIRCLECI`,"
                  + " since some CI services pretend to be a terminal."),
          new Entry(
              "CLAUDECODE",
              "The agent format and progress as lines, for a coding agent",
              "As are `CLAUDE_CODE`, `AI_AGENT`, `GEMINI_CLI`, `CODEX_SANDBOX`,"
                  + " `CODEX_THREAD_ID`, `OPENCODE`, `CURSOR_AGENT`, `COPILOT_AGENT`,"
                  + " `COPILOT_CLI`, `AUGMENT_AGENT` and `JUNIE_DATA`, which coding agents' harnesses"
                  + " set, unless `MUTASTIC_AGENT=0`; `--format` and `MUTASTIC_FORMAT` still win."
                  + " `REPL_ID` and `GOOSE_PROVIDER`, which can be set where a person types, change"
                  + " only progress."));

  /// What to run first, each with what it's for: the start-here screen, and the top of `--help`
  /// (decision 77), as examples come first in a command line's help.
  static final List<Entry> START_HERE =
      List.of(
          new Entry("mutastic run", "Every mutant in the project, and which ones no test catches"),
          new Entry(
              "mutastic run --since=HEAD",
              "While you change code: only what changed since the last commit"),
          new Entry(
              "mutastic run --since=origin/main",
              "On a branch or pull request: only the lines it changes"),
          new Entry(
              "mutastic next", "The missed mutants one at a time, the one most worth a test first"),
          new Entry("mutastic explain ID", "Why no test catches a mutant, and a test that would"),
          new Entry("mutastic verify ID", "Whether a test catches it now"),
          new Entry(
              "mutastic baseline", "Today's misses, so run --fail-on-new fails only on new ones"),
          new Entry(
              "mutastic init --agents",
              "Notes for a coding agent's AGENTS.md; agents read --format=agent"),
          new Entry("mutastic doctor", "What to fix in the setup and the tests, and how"));

  /// `mutastic` with no arguments: the tagline, what to run first and where the rest is, not the
  /// whole reference, which buried the few commands a newcomer needs.
  static String startHere(String version) {
    var out = new ArrayList<String>();
    out.add(tagline(version));
    out.addAll(startHereSection());
    out.add("");
    out.add("mutastic --help shows every command and option. Docs: " + docs(version));
    return String.join("\n", out) + "\n";
  }

  private static String tagline(String version) {
    return "mutastic %s: finds the changes your tests don't notice.".formatted(version);
  }

  /// `Start here:` and its recipes, laid out as `Usage:`'s entries: the commands in a column as
  /// wide as the longest and four spaces, what each is for wrapped beside it.
  private static List<String> startHereSection() {
    var out = new ArrayList<String>();
    out.add("");
    out.add("Start here:");
    int column = START_HERE.stream().mapToInt(entry -> entry.name().length()).max().orElse(0) + 4;
    START_HERE.forEach(entry -> out.addAll(entry(entry.name(), column, entry.meaning())));
    return out;
  }

  /// ` name meaning`, the meaning wrapped under its first line.
  private static List<String> entry(String name, int column, String meaning) {
    var out = new ArrayList<String>();
    var first = "  " + HelpLayout.padded(name, column);
    var lines = HelpLayout.wrapped(meaning, WIDTH - first.length());
    out.add(first + lines.getFirst());
    lines.stream().skip(1).forEach(line -> out.add(" ".repeat(first.length()) + line));
    return out;
  }

  /// `mutastic --help`: every command, examples, every option, the environment and exit codes.
  static String general(String version) {
    var out = new ArrayList<String>();
    out.add(tagline(version));
    out.addAll(startHereSection());
    out.addAll(commandsAndExamples());
    for (Group group : Group.values()) {
      var options = Options.ALL.stream().filter(option -> option.group() == group).toList();
      if (group != Group.BUILD_PLUGINS) {
        out.add("");
        out.add(group.heading + ":");
        options.forEach(option -> out.addAll(described(option)));
      }
    }
    out.addAll(section("Environment:", ENVIRONMENT));
    out.addAll(section("Exit codes:", EXIT_CODES));
    out.add("");
    out.add("mutastic <command> --help says more about each. Docs: " + docs(version));
    return String.join("\n", out) + "\n";
  }

  /// Each command with what it does, then a few commands to start from.
  private static List<String> commandsAndExamples() {
    var out = new ArrayList<String>();
    out.add("");
    out.add("Usage:");
    for (Main.Subcommand command : Main.Subcommand.values()) {
      out.addAll(entry("mutastic " + command.synopsis, 49, command.summary));
    }
    out.add("");
    out.add("Examples:");
    out.add("  mutastic run");
    out.add("  mutastic run samples/pricing --threshold=70");
    out.add("  mutastic run --since=main");
    out.add("  mutastic verify m855c8e3c");
    return out;
  }

  /// `mutastic run --help`: its usage, what it does, examples and its options.
  static String of(Main.Subcommand command, String version) {
    var out = new ArrayList<String>();
    out.add("Usage: mutastic " + command.synopsis);
    out.add("");
    out.addAll(HelpLayout.wrapped(command.summary + ". " + command.detail, WIDTH));
    out.add("");
    out.addAll(HelpLayout.wrapped("Exits " + command.exits, WIDTH));
    out.add("");
    out.add("Examples:");
    command.examples.forEach(example -> out.addAll(example(example)));
    var options = Options.shownFor(command);
    if (!options.isEmpty()) {
      out.add("");
      out.add("Options:");
      options.forEach(option -> out.addAll(described(option)));
    }
    out.addAll(section("Exit codes:", EXIT_CODES));
    out.add("");
    out.add("Docs: " + docs(version) + "reference/" + command.page() + "/");
    return String.join("\n", out) + "\n";
  }

  /// ` --threshold=N The score…`, wrapped under its description, with the values it takes and the
  /// environment variables that set it.
  private static List<String> described(Option option) {
    var text = new StringBuilder(option.help());
    if (!option.choices().isEmpty()) {
      text.append(" (").append(String.join(", ", option.choices())).append(')');
    }
    if (!option.environment().isEmpty()) {
      text.append(". Also: ").append(option.environment());
    }
    return HelpLayout.option(option.synopsis(), text.toString());
  }

  /// An example, broken before an option where it's wider than help: [HelpLayout#example].
  static List<String> example(String example) {
    return HelpLayout.example(example);
  }

  /// A heading and its entries, each meaning wrapped under its first line.
  private static List<String> section(String heading, List<Entry> entries) {
    return HelpLayout.section(
        heading,
        entries.stream().map(entry -> new HelpLayout.Term(entry.name(), entry.meaning())).toList());
  }
}
