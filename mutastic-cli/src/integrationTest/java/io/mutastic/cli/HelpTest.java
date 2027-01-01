package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;

/// Help is written from the options' one declaration ([Options]): it names every option people use,
/// none the build plugins pass, and each command's help only that command's.
class HelpTest {
  @Test
  void helpNamesEveryOptionPeopleUseAndNoneThePluginsPass() {
    var help = Help.general("dev");

    for (Option option : Options.ALL) {
      if (option.group() == Option.Group.BUILD_PLUGINS) {
        assertThat(help).doesNotContain(option.name());
      } else {
        assertThat(help).contains("  " + option.synopsis() + " ");
      }
    }
    for (Main.Subcommand command : Main.Subcommand.values()) {
      assertThat(help).contains("mutastic " + command.synopsis);
    }
    assertThat(help).contains("Exit codes:").contains(Help.DOCS);
  }

  @Test
  void eachCommandsHelpHasOnlyItsOwnOptions() {
    assertThat(Help.of(Main.Subcommand.RUN, "dev"))
        .contains("--threshold=N")
        .doesNotContain("--reason");
    assertThat(Help.of(Main.Subcommand.IGNORE, "dev"))
        .contains("--reason=WHY")
        .doesNotContain("--threshold");
  }

  /// Help fits 100 columns: the exit codes and commands wrap under their first line, and a long
  /// example breaks before an option, as a shell takes it.
  @Test
  void helpFitsOneHundredColumns() {
    for (Main.Subcommand command : Main.Subcommand.values()) {
      assertThat(Help.of(command, "dev").lines()).allMatch(line -> line.length() <= 100);
    }
    assertThat(Help.general("dev")).contains("\n     is still missed; for gate check");

    assertThat(Help.example("mutastic run --since=main"))
        .containsExactly("  mutastic run --since=main");
    assertThat(
            Help.example(
                "mutastic ignore m855c8e3c --propose --as=unreachable --reason=\"Differs only when"
                    + " total is 100. That can't happen because prices end in 9.\""))
        .containsExactly(
            "  mutastic ignore m855c8e3c --propose --as=unreachable \\",
            "      --reason=\"Differs only when total is 100. That can't happen because prices end"
                + " in 9.\"");
  }

  /// A release's help links to its own release line's docs, so an older install reads what it does;
  /// a build from source, to the latest release's.
  @Test
  void helpLinksToTheDocsForItsOwnRelease() {
    assertThat(Help.docs("0.3.1")).isEqualTo("https://docs.mutastic.io/v0.3/");
    assertThat(Help.docs("0.4.0-SNAPSHOT")).isEqualTo("https://docs.mutastic.io/");
    assertThat(Help.docs("dev")).isEqualTo("https://docs.mutastic.io/");
    assertThat(Help.of(Main.Subcommand.VERIFY, "0.3.1"))
        .contains("Docs: https://docs.mutastic.io/v0.3/reference/verify/");
  }

  /// The examples help gives are commands that parse.
  @Test
  void everyExampleParses() {
    for (Main.Subcommand command : Main.Subcommand.values()) {
      for (String example : command.examples) {
        // Split as the shell would: a reason in quotes is one word.
        var args =
            DocsCommandsTest.words(example.replaceFirst("^mutastic ", "")).toArray(String[]::new);

        assertThat(Main.Command.parse(args).subcommand()).as(example).isEqualTo(command);
      }
    }
  }

  @Test
  void helpAndTheVersionAreAnsweredBeforeAnyCommandRuns() {
    assertThat(run("--help")).startsWith("0 mutastic dev: finds the changes");
    assertThat(run("-h")).startsWith("0 mutastic dev: finds the changes");
    assertThat(run("run", "--help")).startsWith("0 Usage: mutastic run [DIR]");
    assertThat(run("help", "ignore")).startsWith("0 Usage: mutastic ignore ID");
    assertThat(run("--version")).isEqualTo("0 mutastic dev\n");
    assertThat(run()).startsWith("2 ");
  }

  /// `mutastic` alone says where to start, on stderr, and exits 2 (decision 77): the tagline, the
  /// recipes, and where the rest is. `--help` starts with the same recipes.
  @Test
  void noArgumentsIsTheStartHereScreen() {
    var out = new ByteArrayOutputStream();
    var err = new ByteArrayOutputStream();

    int exit =
        Main.run(
            new String[0],
            new PrintStream(out, true, StandardCharsets.UTF_8),
            new PrintStream(err, true, StandardCharsets.UTF_8),
            new Terminal(false, Map.of()));

    assertThat(exit).isEqualTo(Main.USAGE);
    assertThat(out.toString(StandardCharsets.UTF_8)).isEmpty();
    assertThat(err.toString(StandardCharsets.UTF_8))
        .isEqualTo(
            """
            mutastic dev: finds the changes your tests don't notice.

            Start here:
              mutastic run                        Every mutant in the project, and which ones no test catches
              mutastic run --since=HEAD           While you change code: only what changed since the last commit
              mutastic run --since=origin/main    On a branch or pull request: only the lines it changes
              mutastic next                       The missed mutants one at a time, the one most worth a test
                                                  first
              mutastic explain ID                 Why no test catches a mutant, and a test that would
              mutastic verify ID                  Whether a test catches it now
              mutastic baseline                   Today's misses, so run --fail-on-new fails only on new ones
              mutastic init --agents              Notes for a coding agent's AGENTS.md; agents read
                                                  --format=agent
              mutastic doctor                     What to fix in the setup and the tests, and how

            mutastic --help shows every command and option. Docs: https://docs.mutastic.io/
            """);
    assertThat(Help.general("dev"))
        .startsWith(
            """
            mutastic dev: finds the changes your tests don't notice.

            Start here:
              mutastic run                        Every mutant\
            """)
        .contains("What to fix in the setup and the tests, and how\n\nUsage:\n");
  }

  /// `gate --help` without its action is each action's help, as in the Rust edition.
  @Test
  void gateHelpIsEachActionsHelp() {
    var help = run("gate", "--help");

    assertThat(help).startsWith("0 Usage: mutastic gate open [DIR]");
    assertThat(help)
        .contains("\n\nUsage: mutastic gate check [DIR]")
        .contains("\n\nUsage: mutastic gate close [DIR]");
    assertThat(run("help", "gate")).isEqualTo(help);
  }

  /// The exit status, then what went to stdout.
  private static String run(String... args) {
    var out = new ByteArrayOutputStream();
    var err = new ByteArrayOutputStream();
    int exit =
        Main.run(
            args,
            new PrintStream(out, true, StandardCharsets.UTF_8),
            new PrintStream(err, true, StandardCharsets.UTF_8),
            new Terminal(false, Map.of()));
    return exit + " " + out.toString(StandardCharsets.UTF_8);
  }
}
