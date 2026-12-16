package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import io.mutastic.report.Invocation;
import io.mutastic.report.MutantCommand;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/// A run of a suite but the default offers commands that carry it, `--suite=allTests`, where the
/// command takes it: each runs as it's printed. Before, `or propose:` carried it to `ignore`, which
/// refuses it (`ignore doesn't take --suite`, exit 2), as an ignore holds for every suite.
class OfferedSuiteTest {
  private static final String ID = "m855c8e3c";
  private static final List<String> TARGET = List.of("samples/suites", "--suite=allTests");

  @Test
  void everyCommandOfferedForAMutantParsesAsPrinted() {
    var invocation = Invocation.of("mutastic", TARGET);
    for (MutantCommand command : MutantCommand.values()) {
      var printed = command.command(ID, invocation);
      var words = words(filled(printed));

      assertThatCode(() -> parsed(words)).as(printed).doesNotThrowAnyException();
      assertThat(parsed(words).suite())
          .as(printed)
          .isEqualTo(
              takesTheSuite(words.get(1)) ? "allTests" : io.mutastic.api.BuildTool.DEFAULT_SUITE);
    }
  }

  @Test
  void anIgnoreOrAProposalNamesTheProjectAlone() {
    assertThat(MutantCommand.PROPOSE.command(ID, Invocation.of("mutastic", TARGET)))
        .endsWith("because <why>.\" samples/suites");
    assertThat(MutantCommand.IGNORE.command(ID, Invocation.of("maven", TARGET)))
        .isEqualTo(
            "mvn mutastic:ignore -Dmutastic.mutant=m855c8e3c -Dmutastic.reason=\"<why>\" -f"
                + " samples/suites");
    assertThat(Invocation.of("gradle:./gradlew", TARGET).command(List.of("ignore", "--prune")))
        .isEqualTo("./gradlew :mutasticIgnore -Pmutastic.prune -p samples/suites");
    assertThat(MutantCommand.DONE_WHEN.command(ID, Invocation.of("mutastic", TARGET)))
        .isEqualTo("mutastic verify m855c8e3c samples/suites --suite=allTests");
  }

  /// What [Invocation#RUN_TESTS] says carries the suite is what the command line takes it on.
  @Test
  void theCommandsThatCarryTheSuiteAreThoseThatTakeIt() {
    var takeIt =
        Options.named("--suite").commands().stream()
            .map(Main.Subcommand::word)
            .collect(Collectors.toSet());

    assertThat(Invocation.RUN_TESTS).isEqualTo(takeIt);
  }

  private static boolean takesTheSuite(String command) {
    return Invocation.RUN_TESTS.contains(command);
  }

  /// The words after `mutastic`, as the command line reads them.
  private static Main.Command parsed(List<String> words) {
    var arguments = new ArrayList<>(words.subList(1, words.size()));
    return Main.Command.parse(arguments.toArray(String[]::new));
  }

  /// The command with what a person or an agent fills in filled.
  private static String filled(String command) {
    return command
        .replace("<equivalent|unreachable|…>", "equivalent")
        .replace("<case>", "count is negative")
        .replace("<why>", "count is a size");
  }

  /// A command as a shell splits it: a double-quoted value is one word, without its quotes.
  private static List<String> words(String command) {
    var words = new ArrayList<String>();
    var word = new StringBuilder();
    boolean quoted = false;
    for (int at = 0; at < command.length(); at++) {
      char each = command.charAt(at);
      if (each == '"') {
        quoted = !quoted;
      } else if (each == ' ' && !quoted) {
        words.add(word.toString());
        word.setLength(0);
      } else {
        word.append(each);
      }
    }
    words.add(word.toString());
    return words;
  }
}
