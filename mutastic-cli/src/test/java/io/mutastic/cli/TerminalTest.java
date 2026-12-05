package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class TerminalTest {
  private static final Terminal TTY = new Terminal(true, Map.of());
  private static final Terminal PIPE = new Terminal(false, Map.of());

  @Test
  void peopleGetCardsLogsGetLinesAgentsGetAgentText() {
    assertThat(TTY.defaultFormat()).isEqualTo("full");
    assertThat(PIPE.defaultFormat()).isEqualTo("concise");
    assertThat(new Terminal(true, Map.of("MUTASTIC_AGENT", "1")).defaultFormat())
        .isEqualTo("agent");
  }

  /// Under a coding agent's harness, its own variable picks the agent format (decision 75); a
  /// variable a person's shell can have too changes only progress, and `MUTASTIC_AGENT=0` says no
  /// agent runs it.
  @Test
  void anAgentsHarnessPicksTheAgentFormat() {
    for (String harness : ProgressChoice.HARNESSES) {
      assertThat(new Terminal(true, Map.of(harness, "1")).defaultFormat())
          .as(harness)
          .isEqualTo("agent");
    }
    assertThat(new Terminal(false, Map.of("CLAUDECODE", "1")).defaultFormat()).isEqualTo("agent");
    assertThat(new Terminal(true, Map.of("REPL_ID", "x")).defaultFormat()).isEqualTo("full");
    assertThat(new Terminal(true, Map.of("GOOSE_PROVIDER", "x")).defaultFormat()).isEqualTo("full");
    assertThat(new Terminal(true, Map.of("CLAUDECODE", "1", "MUTASTIC_AGENT", "0")).defaultFormat())
        .isEqualTo("full");
    assertThat(
            new Terminal(false, Map.of("CLAUDECODE", "1", "MUTASTIC_FORMAT", "jsonl"))
                .defaultFormat())
        .isEqualTo("jsonl");
  }

  @Test
  void colourOnlyOnATerminalThatWantsIt() {
    assertThat(TTY.colour("auto")).isTrue();
    assertThat(PIPE.colour("auto")).isFalse();
    assertThat(new Terminal(true, Map.of("NO_COLOR", "")).colour("auto")).isFalse();
    assertThat(new Terminal(true, Map.of("TERM", "dumb")).colour("auto")).isFalse();
    assertThat(new Terminal(false, Map.of("FORCE_COLOR", "1")).colour("auto")).isTrue();
    assertThat(PIPE.colour("always")).isTrue();
    assertThat(TTY.colour("never")).isFalse();
  }

  @Test
  void linksOnlyWhereAPersonCanClickThem() {
    assertThat(TTY.links("auto")).isTrue();
    assertThat(PIPE.links("auto")).isFalse();
    assertThat(new Terminal(true, Map.of("TERM", "dumb")).links("auto")).isFalse();
    assertThat(PIPE.links("always")).isTrue();
  }

  @Test
  void labelsAreSquareUnlessAskedOtherwise() {
    assertThat(TTY.defaultLabels()).isEqualTo("square");
    assertThat(new Terminal(true, Map.of("MUTASTIC_PILLS", "off")).defaultLabels())
        .isEqualTo("off");
  }
}
