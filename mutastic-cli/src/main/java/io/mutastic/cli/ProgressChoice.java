package io.mutastic.cli;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/// How progress is shown, from `--progress`, else `MUTASTIC_PROGRESS`, else where it goes: see
/// `PROGRESS.md`. Who is watching changes progress; an agent's harness changes the format too
/// ([Terminal#defaultFormat]).
final class ProgressChoice {
  private ProgressChoice() {}

  static final List<String> CHOICES = List.of("auto", "bar", "counter", "none");

  /// Variables a CI service sets, besides `CI`. Some CI pretends to be a terminal.
  private static final List<String> CI =
      List.of(
          "TF_BUILD",
          "GITHUB_ACTIONS",
          "GITLAB_CI",
          "BUILDKITE",
          "JENKINS_URL",
          "TEAMCITY_VERSION",
          "CIRCLECI");

  /// Variables a coding agent's harness sets in its shell (decision 75): with one there, and no
  /// `MUTASTIC_AGENT=0`, an agent is running mutastic, so the format is the agent's and progress
  /// comes as lines.
  static final List<String> HARNESSES =
      List.of(
          "CLAUDECODE",
          "CLAUDE_CODE",
          "AI_AGENT",
          "GEMINI_CLI",
          "CODEX_SANDBOX",
          "CODEX_THREAD_ID",
          "OPENCODE",
          "CURSOR_AGENT",
          "COPILOT_AGENT",
          "COPILOT_CLI",
          "AUGMENT_AGENT",
          "JUNIE_DATA");

  /// Variables an agent's environment sets that can be set where a person types too: they change
  /// only progress, which stays lines, never the format.
  static final List<String> PROGRESS_ONLY = List.of("REPL_ID", "GOOSE_PROVIDER");

  /// The mode: as chosen, by option or environment; else counter lines for the agent and JSON Lines
  /// formats, whose readers' harnesses stop a process quiet for too long; else `auto`.
  static Progress.Mode mode(Optional<String> given, String format, Terminal terminal) {
    var chosen = given.or(() -> fromEnvironment(terminal.env())).orElse("");
    return switch (chosen) {
      case "bar" -> Progress.Mode.BAR;
      case "counter" -> Progress.Mode.COUNTER;
      case "none" -> Progress.Mode.NONE;
      case "auto" -> auto(terminal);
      default ->
          format.equals("agent") || format.equals("jsonl") ? Progress.Mode.COUNTER : auto(terminal);
    };
  }

  /// `auto`: in place on a terminal a person is watching; counter lines anywhere else.
  static Progress.Mode auto(Terminal terminal) {
    var env = terminal.env();
    boolean watched =
        terminal.stderrIsTerminal() && !"dumb".equals(env.get("TERM")) && !ci(env) && !agent(env);
    return watched ? Progress.Mode.BAR : Progress.Mode.COUNTER;
  }

  /// `CI` set to anything but `false` or `0`, or a CI service's own variable.
  static boolean ci(Map<String, String> env) {
    var ci = env.get("CI");
    return (ci != null && !ci.equals("false") && !ci.equals("0"))
        || CI.stream().anyMatch(env::containsKey);
  }

  /// Whether the terminal draws progress in its tab or taskbar (OSC 9;4), from what it says of
  /// itself: Windows Terminal, ConEmu, Ghostty and WezTerm do. Others ignore the sequence, but some
  /// take `ESC ] 9` for a notification, so it's sent only where it's known.
  /// `MUTASTIC_TERM_PROGRESS` (or Cargo's `CARGO_TERM_PROGRESS_TERM_INTEGRATION`), `true` or
  /// `false`, decides instead.
  static boolean tab(Map<String, String> env) {
    var asked =
        Optional.ofNullable(env.get("MUTASTIC_TERM_PROGRESS"))
            .or(() -> Optional.ofNullable(env.get("CARGO_TERM_PROGRESS_TERM_INTEGRATION")));
    if (asked.isPresent()) {
      return List.of("true", "1", "always").contains(asked.get());
    }
    return env.containsKey("WT_SESSION")
        || "ON".equals(env.get("ConEmuANSI"))
        || "xterm-ghostty".equals(env.get("TERM"))
        || List.of("ghostty", "WezTerm").contains(env.getOrDefault("TERM_PROGRAM", ""));
  }

  /// Whether progress is for an agent: `MUTASTIC_AGENT=1`, or a coding agent's own variable, unless
  /// `MUTASTIC_AGENT=0` says no agent runs it.
  static boolean agent(Map<String, String> env) {
    return agentFormat(env)
        || (!"0".equals(env.get("MUTASTIC_AGENT"))
            && PROGRESS_ONLY.stream().anyMatch(env::containsKey));
  }

  /// Whether the format is the agent's when none is chosen (decision 75): `MUTASTIC_AGENT=1`, or a
  /// variable a coding agent's harness sets, unless `MUTASTIC_AGENT=0`.
  static boolean agentFormat(Map<String, String> env) {
    return switch (env.getOrDefault("MUTASTIC_AGENT", "")) {
      case "1" -> true;
      case "0" -> false;
      default -> HARNESSES.stream().anyMatch(env::containsKey);
    };
  }

  private static Optional<String> fromEnvironment(Map<String, String> env) {
    var chosen = Optional.ofNullable(env.get("MUTASTIC_PROGRESS")).filter(set -> !set.isBlank());
    chosen
        .filter(choice -> !CHOICES.contains(choice))
        .ifPresent(
            choice -> {
              throw new Main.ConfigException(
                  "environment",
                  "unknown progress %s in MUTASTIC_PROGRESS (one of %s)"
                      .formatted(choice, String.join(", ", CHOICES)));
            });
    return chosen;
  }
}
