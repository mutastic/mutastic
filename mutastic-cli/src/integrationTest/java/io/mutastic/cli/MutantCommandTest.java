package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.report.Hint;
import io.mutastic.report.Invocation;
import io.mutastic.report.MutantCommand;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/// The commands the output offers for each mutant and the commands the CLI has stay in step: a
/// command offered that doesn't exist, or one added without being offered, fails here.
class MutantCommandTest {
  private static final String ID = "m855c8e3c";

  @Test
  void everyCommandTheOutputOffersParsesForTheSameProject() {
    var target = List.of("samples/pricing", ":api");
    var invocation = Invocation.of("mutastic", target);
    for (MutantCommand command : MutantCommand.values()) {
      var arguments = new ArrayList<>(filled(command.arguments(ID)));
      arguments.addAll(target);

      var parsed = Main.Command.parse(arguments.toArray(String[]::new));

      assertThat(parsed.only()).as(command.command(ID, invocation)).isEqualTo(List.of(ID));
      assertThat(parsed.directory())
          .as(command.command(ID, invocation))
          .isEqualTo(Path.of("samples/pricing"));
      assertThat(parsed.module()).as(command.command(ID, invocation)).isEqualTo(":api");
      assertThat(command.command(ID, invocation)).endsWith(" samples/pricing :api");
    }
  }

  /// A suite but the default is part of the project: each command offered keeps it, so a mutant is
  /// checked against the tests that found it.
  @Test
  void aSuiteGoesWithEveryCommandInEveryForm() {
    var target = List.of("samples/suites", "--suite=integrationTest");

    assertThat(MutantCommand.DONE_WHEN.command(ID, Invocation.of("mutastic", target)))
        .isEqualTo("mutastic verify m855c8e3c samples/suites --suite=integrationTest");
    assertThat(MutantCommand.DONE_WHEN.command(ID, Invocation.of("maven", target)))
        .isEqualTo(
            "mvn mutastic:verify -Dmutastic.mutant=m855c8e3c -f samples/suites"
                + " -Dmutastic.suite=integrationTest");
    assertThat(MutantCommand.DONE_WHEN.command(ID, Invocation.of("gradle:./gradlew", target)))
        .isEqualTo(
            "./gradlew :mutasticVerify -Pmutastic.mutant=m855c8e3c -p samples/suites"
                + " -Pmutastic.suite=integrationTest");
    var arguments = new ArrayList<>(MutantCommand.DONE_WHEN.arguments(ID));
    arguments.addAll(target);
    assertThat(Main.Command.parse(arguments.toArray(String[]::new)).suite())
        .isEqualTo("integrationTest");
  }

  @Test
  void aPathWithASpaceIsQuoted() {
    var invocation = Invocation.of("mutastic", List.of("my project"));

    assertThat(MutantCommand.REPRODUCE.command(ID, invocation))
        .isEqualTo("mutastic run --only=m855c8e3c 'my project'");
  }

  /// From the Maven plugin, each is its goal, with the options as `mutastic.` properties and the
  /// project as Maven names it: by the plugin's prefix when the build declares it, else by its
  /// coordinates.
  @Test
  void fromMavenEachIsAGoal() {
    var declared = Invocation.of("maven", List.of("my app", ":services/api"));
    var undeclared = Invocation.of("maven:io.mutastic:mutastic-maven-plugin:0.1.0", List.of());

    assertThat(MutantCommand.DONE_WHEN.command(ID, declared))
        .isEqualTo("mvn mutastic:verify -Dmutastic.mutant=m855c8e3c -f 'my app' -pl services/api");
    assertThat(MutantCommand.IGNORE.command(ID, undeclared))
        .isEqualTo(
            "mvn io.mutastic:mutastic-maven-plugin:0.1.0:ignore -Dmutastic.mutant=m855c8e3c"
                + " -Dmutastic.reason=\"<why>\"");
  }

  /// The plugin passes its goal and the `mutastic.` properties on as they are: each command offered
  /// from Maven parses to the same command as the command line's.
  @Test
  void everyCommandOfferedFromMavenParsesForTheSameProject() {
    var invocation = Invocation.of("maven", List.of("samples/pricing", ":api"));
    for (MutantCommand command : MutantCommand.values()) {
      var words = filled(words(command.command(ID, invocation)));
      var arguments = new ArrayList<String>();
      arguments.add(words.get(1).substring("mutastic:".length())); // the goal
      for (int index = 2; index < words.size(); index++) {
        switch (words.get(index)) {
          case "-f" -> arguments.add(words.get(++index));
          case "-pl" -> arguments.add(":" + words.get(++index));
          default -> arguments.add(words.get(index));
        }
      }

      var parsed = Main.Command.parse(arguments.toArray(String[]::new));
      var expected =
          Main.Command.parse(
              java.util.stream.Stream.concat(
                      filled(command.arguments(ID)).stream(), Stream.of("samples/pricing", ":api"))
                  .toArray(String[]::new));

      assertThat(parsed).as(command.command(ID, invocation)).isEqualTo(expected);
    }
  }

  /// From the Gradle plugin, each is the module's task, with the same properties as Gradle sets
  /// them.
  @Test
  void fromGradleEachIsATask() {
    var invocation = Invocation.of("gradle:./gradlew", List.of("my app", ":services:api"));

    assertThat(MutantCommand.DONE_WHEN.command(ID, invocation))
        .isEqualTo(
            "./gradlew :services:api:mutasticVerify -Pmutastic.mutant=m855c8e3c -p 'my app'");
    assertThat(MutantCommand.REPRODUCE.command(ID, Invocation.of("gradle", List.of())))
        .isEqualTo("gradle :mutasticRun -Pmutastic.only=m855c8e3c");
  }

  /// The Gradle the plugin found, a wrapper in a directory with a space, is quoted, so the command
  /// runs as it's copied: in a shell's single quotes, after `sh` when the wrapper isn't executable;
  /// for cmd, a `.bat` in double quotes. Every place a command shows comes from here: the terminal,
  /// the agent's and share-ready text, the events and the report's `mutastic.commands`.
  @Test
  void aWrapperInADirectoryWithASpaceIsQuoted() throws Exception {
    var target = List.of("my app", ":api");

    assertThat(
            MutantCommand.DONE_WHEN.command(
                ID, Invocation.of("gradle:/Users/me/My Projects/gradlew", target)))
        .isEqualTo(
            "'/Users/me/My Projects/gradlew' :api:mutasticVerify -Pmutastic.mutant=m855c8e3c"
                + " -p 'my app'");
    assertThat(
            MutantCommand.DONE_WHEN.command(
                ID, Invocation.of("gradle:sh /Users/me/My Projects/gradlew", target)))
        .startsWith("sh '/Users/me/My Projects/gradlew' :api:mutasticVerify ");
    assertThat(
            MutantCommand.DONE_WHEN.command(
                ID, Invocation.of("gradle:C:\\My Projects\\gradlew.bat", List.of())))
        .isEqualTo("\"C:\\My Projects\\gradlew.bat\" :mutasticVerify -Pmutastic.mutant=m855c8e3c");
    assertThat(MutantCommand.DONE_WHEN.command(ID, Invocation.of("gradle:sh ./gradlew", List.of())))
        .isEqualTo("sh ./gradlew :mutasticVerify -Pmutastic.mutant=m855c8e3c");
  }

  /// Each command offered from Gradle, its wrapper in a directory with a space, is the same words
  /// to a shell as the plugin's: the wrapper's path one word.
  @Test
  @org.junit.jupiter.api.condition.DisabledOnOs(
      value = org.junit.jupiter.api.condition.OS.WINDOWS,
      disabledReason = "a POSIX shell reads the command")
  void everyCommandOfferedFromAWrapperInADirectoryWithASpaceRunsAsItsCopied() throws Exception {
    for (var launcher : List.of("/Users/me/My Projects/gradlew", "sh ../My Projects/gradlew")) {
      var invocation = Invocation.of("gradle:" + launcher, List.of("my app", ":api"));
      for (MutantCommand command : MutantCommand.values()) {
        var written = command.command(ID, invocation);
        var words = argv(String.join(" ", filled(List.of(written))));
        var program =
            launcher.startsWith("sh ") ? List.of("sh", launcher.substring(3)) : List.of(launcher);

        assertThat(words.subList(0, program.size())).as(written).isEqualTo(program);
        assertThat(words.subList(words.size() - 2, words.size()))
            .as(written)
            .containsExactly("-p", "my app");
      }
    }
  }

  /// The words `sh` reads in `command`.
  private static List<String> argv(String command) throws Exception {
    var process = new ProcessBuilder("sh", "-c", "printf '%s\\n' " + command).start();
    var words =
        new String(
            process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
    assertThat(process.waitFor()).as(command).isZero();
    return words.lines().toList();
  }

  /// The plugin passes the `mutastic.` properties on as they are, with its task's module: each
  /// command offered from Gradle parses to the same command as the command line's.
  @Test
  void everyCommandOfferedFromGradleParsesForTheSameProject() {
    var invocation = Invocation.of("gradle:./gradlew", List.of("samples/pricing", ":api"));
    for (MutantCommand command : MutantCommand.values()) {
      var words = filled(words(command.command(ID, invocation)));
      var task = words.get(1);
      var goal = task.substring(task.lastIndexOf(":mutastic") + ":mutastic".length());
      var arguments = new ArrayList<String>();
      arguments.add(Character.toLowerCase(goal.charAt(0)) + goal.substring(1));
      for (int index = 2; index < words.size(); index++) {
        arguments.add(words.get(index).equals("-p") ? words.get(++index) : words.get(index));
      }
      arguments.add(task.substring(0, task.lastIndexOf(":mutastic"))); // the task's module

      assertThat(Main.Command.parse(arguments.toArray(String[]::new)))
          .as(command.command(ID, invocation))
          .isEqualTo(commandLine(command));
    }
  }

  /// What `command` parses to from the command line, for `samples/pricing :api`.
  private static Main.Command commandLine(MutantCommand command) {
    return Main.Command.parse(
        Stream.concat(filled(command.arguments(ID)).stream(), Stream.of("samples/pricing", ":api"))
            .toArray(String[]::new));
  }

  /// A command as a shell splits it: a double-quoted value is one word.
  private static List<String> words(String command) {
    var words = new ArrayList<String>();
    var word = new StringBuilder();
    boolean quoted = false;
    for (int at = 0; at < command.length(); at++) {
      char each = command.charAt(at);
      if (each == ' ' && !quoted) {
        words.add(word.toString());
        word.setLength(0);
      } else {
        quoted ^= each == '"';
        word.append(each);
      }
    }
    words.add(word.toString());
    return words;
  }

  /// The words with the parts a person or an agent fills in filled: `--as=<equivalent|…>` and the
  /// reason's case and why.
  private static List<String> filled(List<String> words) {
    return words.stream()
        .map(
            word ->
                word.replace("<equivalent|unreachable|…>", "equivalent")
                    .replace("<case>", "count is negative")
                    .replace("<why>", "count is a size"))
        .toList();
  }

  /// The agent's proposal asks for the kind and a reason in two sentences, and the reason as it's
  /// offered is one word to a shell, in every form.
  @Test
  void aProposalAsksForItsKindAndAReduction() {
    var target = List.of("samples/pricing");

    assertThat(MutantCommand.PROPOSE.command(ID, Invocation.of("mutastic", target)))
        .isEqualTo(
            "mutastic ignore m855c8e3c --propose --as=<equivalent|unreachable|…>"
                + " --reason=\"Differs only when <case>. That can't happen because <why>.\""
                + " samples/pricing");
    assertThat(MutantCommand.PROPOSE.arguments(ID))
        .containsExactly(
            "ignore",
            ID,
            "--propose",
            "--as=<equivalent|unreachable|…>",
            "--reason=\"Differs only when <case>. That can't happen because <why>.\"");
    assertThat(MutantCommand.PROPOSE.command(ID, Invocation.of("maven", target)))
        .contains(" -Dmutastic.as=<equivalent|unreachable|…> -Dmutastic.reason=\"Differs only");
  }

  @Test
  void theTargetIsTheProjectAsTypedFromHere() {
    var here = Path.of("/code");

    assertThat(Main.target(here, Path.of("/code"), ":")).isEmpty();
    assertThat(Main.target(here, Path.of("/code/samples/pricing"), ":"))
        .containsExactly("samples/pricing");
    assertThat(Main.target(here, Path.of("/elsewhere/app"), ":api"))
        .containsExactly("/elsewhere/app", ":api");
  }

  @Test
  void everyCommandForOneMutantIsOffered() {
    var offered =
        Arrays.stream(MutantCommand.values())
            .map(command -> command.arguments(ID).getFirst())
            .toList();

    for (Main.Subcommand subcommand : Main.Subcommand.values()) {
      if (subcommand.takesMutantId) {
        assertThat(offered)
            .as(
                "`mutastic %s` takes a mutant id, so the output must offer it"
                    .formatted(subcommand.word()))
            .contains(subcommand.word());
      }
    }
  }

  /// What a run says to run next (decision 74) is offered as every other command is: each parses,
  /// as people and agents type it, for the run's project.
  @Test
  void everyHintParsesForTheSameProject() {
    var target = List.of("samples/pricing", ":api");
    var invocation = Invocation.of("mutastic", target);
    var hints =
        List.of(
            new Hint(List.of("run", "--since=origin/main"), "why"),
            new Hint(List.of("run", "--since=HEAD"), "why"),
            new Hint(List.of("next", "--since=main"), "why"),
            new Hint(List.of("next"), "why"),
            new Hint(MutantCommand.EXPLAIN.arguments(ID), "why"));
    for (Hint hint : hints) {
      for (String command : List.of(hint.command(invocation), hint.forAgent(invocation))) {
        var words = List.of(command.split(" ", -1));
        assertThat(words.getFirst()).isEqualTo("mutastic");

        var parsed = Main.Command.parse(words.subList(1, words.size()).toArray(String[]::new));

        assertThat(parsed.directory()).as(command).isEqualTo(Path.of("samples/pricing"));
        assertThat(parsed.module()).as(command).isEqualTo(":api");
      }
    }
  }

  @Test
  void anAgentRunsRunAndNextInItsFormatBeforeTheDirectory() {
    var invocation = Invocation.of("mutastic", List.of("samples/pricing"));

    assertThat(new Hint(List.of("next"), "why").forAgent(invocation))
        .isEqualTo("mutastic next --format=agent samples/pricing");
    assertThat(new Hint(List.of("run", "--since=HEAD"), "why").forAgent(invocation))
        .isEqualTo("mutastic run --since=HEAD --format=agent samples/pricing");
    assertThat(new Hint(MutantCommand.EXPLAIN.arguments(ID), "why").forAgent(invocation))
        .isEqualTo("mutastic explain m855c8e3c samples/pricing");
  }
}
