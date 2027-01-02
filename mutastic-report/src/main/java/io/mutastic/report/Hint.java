package io.mutastic.report;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/// What to run next after a run, with every value filled in, and why (decision 74): a cheaper
/// `--since` after a slow run of every mutant, `next` for two or more misses, `explain` for one,
/// `doctor` after a long run with no cheaper one, or where a low score is for want of tests. Agents
/// and people found `--since` and `next` in the help and didn't use them; one sentence that names
/// the command, in the run's own numbers, made the difference.
///
/// @param words mutastic's own arguments, `next --since=main` or `explain m855c8e3c`: the run's
///   [Invocation] writes them for its project, as it writes every command offered
/// @param why what it does here, `the 2 missed mutants one at a time, the one most worth a test
///   first`
public record Hint(List<String> words, String why) {
  /// The most a run says.
  public static final int MOST = 2;

  /// Copies `words`, so a list changed later doesn't change the hint.
  public Hint {
    words = List.copyOf(words);
  }

  /// `mutastic next samples/pricing`, as `invocation` writes it.
  public String command(Invocation invocation) {
    return invocation.command(words);
  }

  /// The command as an agent runs it: `run`, `next` and `doctor` in the agent format, which an
  /// agent reads best, `--format=agent` before the directory; `explain` has no agent format.
  public String forAgent(Invocation invocation) {
    if (!AGENT_FORMATTED.contains(words.getFirst())) {
      return command(invocation);
    }
    var withFormat = new ArrayList<>(words);
    withFormat.add("--format=agent");
    return invocation.command(withFormat);
  }

  /// The commands that take the agent format.
  private static final List<String> AGENT_FORMATTED = List.of("run", "next", "doctor");

  /// ` hint: mutastic next . (the 2 missed mutants …)`: a line of the human summary, unstyled.
  public String humanLine(Invocation invocation) {
    return " hint: %s   (%s)".formatted(command(invocation), why);
  }

  /// The agent format's last lines, one for each hint: ``hint: `mutastic next --format=agent .`
  /// (…)``; nothing when there's none.
  public static String agentLines(List<Hint> hints, Invocation invocation) {
    return hints.stream()
        .map(hint -> "hint: `%s` (%s)\n".formatted(hint.forAgent(invocation), hint.why()))
        .collect(Collectors.joining());
  }
}
