package io.mutastic.cli;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

/// `mutastic gate`: a coding agent's task, held to what mutastic says of the lines it changed.
///
/// `gate open` keeps where the task starts: the commit, the ignores, the baseline's mutants, and
/// how many tests run and how many are disabled. `gate check` asks whether it's done: the mutants
/// on the lines changed since are each caught or proposed for a person to ignore, no ignore was
/// added, no test was taken away or disabled, and no test that failed at an earlier check is gone
/// ([RedTests]). If not, it says what's left, as the agent format does, so an agent can carry on;
/// after `--tries` of those, it lets the agent stop and says what's still missed, rather than loop.
/// `gate close` forgets the task.
///
/// With `--hook=claude`, each reads a Claude Code hook's input on stdin and answers as a hook does:
/// `open` once per session, `check` with a block and its reason, or a message for the person. An
/// ignore the person accepts between turns, after a check let the agent stop and before the next
/// prompt, joins where the task starts; one made while the agent has the turn stays the agent's.
final class Gate {
  private static final String FILE = "gate.properties";

  /// Before each test that failed at a check, in [#FILE]: its body's fingerprint is the value.
  private static final String RED = "red:";

  /// Before each test that ran when the task started, in [#FILE]: see [StartedTests].
  private static final String STARTED = "started:";

  /// A test, and a test turned off, as JUnit and TestNG write them.
  static final Pattern TEST =
      Pattern.compile(
          "@(?:[\\w.]+\\.)?(Test|ParameterizedTest|RepeatedTest|TestFactory|TestTemplate)\\b");

  /// A line the task took out of a test that said what to expect: an assertion, or a mock's
  /// expectation. Not a comment.
  private static final Pattern EXPECTATION =
      Pattern.compile(
          "^-\\s*+(?!//|\\*).*(?:assert|expect|should|verify\\()", Pattern.CASE_INSENSITIVE);

  private static final Pattern SESSION =
      Pattern.compile("\"session_id\"\\s*:\\s*\"(?<session>[^\"]*)\"");

  private Gate() {}

  /// Where a task started, and how often the gate has sent the agent back since it last passed.
  ///
  /// @param session the agent's session that opened it, when a hook did: empty otherwise
  /// @param baselined the baseline's mutants when it opened, kept since git may not see
  ///   `.mutastic/`: empty in a file an older gate wrote, which has only the start commit's
  /// @param tree the working tree when the gate last sent the agent back, as [Git#tree] gives it:
  ///   empty when it hasn't since it last passed
  /// @param red the tests that failed at a check since the gate opened, each with its body's
  ///   fingerprint then, as [RedTests] keeps them
  /// @param stopped the ignores when a hooked check last let the agent stop, until the next prompt:
  ///   empty while the agent has the turn. What's ignored after it is the person's, made between
  ///   turns
  /// @param operators the operators the open chose, as it chose them (`stronger`), which every
  ///   check runs: empty in a file an older gate wrote, whose checks choose as `gate open` would
  /// @param excluded the tests under `exclude-tests:` in `mutastic.yaml` when it opened: one the
  ///   task adds is a test taken away. Empty in a file an older gate wrote, which kept none
  record State(
      String session,
      String base,
      Set<String> ignored,
      Optional<Set<String>> baselined,
      Shape shape,
      int blocks,
      String tree,
      Map<String, String> red,
      Optional<Set<String>> stopped,
      List<String> operators,
      Optional<Set<String>> excluded) {
    State {
      operators = List.copyOf(operators);
      excluded = excluded.map(Set::copyOf);
      ignored = Set.copyOf(ignored);
      baselined = baselined.map(Set::copyOf);
      red = Map.copyOf(red);
      stopped = stopped.map(Set::copyOf);
    }

    /// Sent back: the agent has the turn, so what it ignores now is its own.
    State blockedOnce(String now) {
      return new State(
          session,
          base,
          ignored,
          baselined,
          shape,
          blocks + 1,
          now,
          red,
          Optional.empty(),
          operators,
          excluded);
    }

    State passed() {
      return new State(
          session, base, ignored, baselined, shape, 0, "", red, stopped, operators, excluded);
    }

    /// The agent let stop, with what's ignored `now`.
    State stoppedWith(Set<String> now) {
      return new State(
          session,
          base,
          ignored,
          baselined,
          shape,
          blocks,
          tree,
          red,
          Optional.of(now),
          operators,
          excluded);
    }

    /// These, and the tests that failed at this check too.
    State remembering(Map<String, String> failed) {
      var all = new TreeMap<>(red);
      all.putAll(failed);
      return new State(
          session, base, ignored, baselined, shape, blocks, tree, all, stopped, operators,
          excluded);
    }

    /// A new prompt, with what's ignored `now`: the ignores the person made between turns, after
    /// the agent stopped, are the task's to start from, as those there when it opened are; one the
    /// agent made in its turn stays the agent's, whatever the person says next. With no stop since
    /// the last prompt, the agent still has the turn, and nothing changes.
    State prompted(Set<String> now) {
      if (stopped.isEmpty()) {
        return this;
      }
      var atStop = stopped.get();
      var kept = new TreeSet<String>();
      for (var id : now) {
        if (ignored.contains(id) || !atStop.contains(id)) {
          kept.add(id);
        }
      }
      return new State(
          session,
          base,
          kept,
          baselined,
          shape,
          blocks,
          tree,
          red,
          Optional.empty(),
          operators,
          excluded);
    }

    /// Whether the agent was sent back, and has changed nothing since.
    boolean unchangedSinceBlocked(String now) {
      return blocks > 0 && !tree.isEmpty() && tree.equals(now);
    }

    static Optional<State> read(Path work) {
      var file = work.resolve(FILE);
      if (!Files.isRegularFile(file)) {
        return Optional.empty();
      }
      var properties = new Properties();
      try (var in = Files.newBufferedReader(file)) {
        properties.load(in);
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
      return Optional.of(of(properties));
    }

    /// The state [#FILE] holds.
    private static State of(Properties properties) {
      var stopped = Optional.ofNullable(properties.getProperty("stopped")).map(State::ids);
      var baselined = Optional.ofNullable(properties.getProperty("baselined")).map(State::ids);
      return new State(
          properties.getProperty("session", ""),
          properties.getProperty("base", ""),
          ids(properties.getProperty("ignored", "")),
          baselined,
          new Shape(
              Integer.parseInt(properties.getProperty("tests", "0")),
              Integer.parseInt(properties.getProperty("disabled", "0")),
              0,
              startedIn(properties)),
          Integer.parseInt(properties.getProperty("blocks", "0")),
          properties.getProperty("tree", ""),
          redIn(properties),
          stopped,
          operatorsIn(properties.getProperty("operators", "")),
          Optional.ofNullable(properties.getProperty("excluded")).map(State::ids));
    }

    /// Operators as [#FILE] keeps them, `stronger,-stream`: none in a file an older gate wrote.
    private static List<String> operatorsIn(String value) {
      return value.isEmpty() ? List.of() : List.of(value.split(",", -1));
    }

    /// Ids as [#FILE] keeps them: separated by commas.
    private static Set<String> ids(String value) {
      return value.isEmpty() ? Set.of() : Set.of(value.split(",", -1));
    }

    /// The tests that ran at the start: none in a file an older gate wrote, whose checks compare
    /// how many tests there are alone.
    private static Map<String, StartedTests.Written> startedIn(Properties properties) {
      var started = new TreeMap<String, StartedTests.Written>();
      for (var key : properties.stringPropertyNames()) {
        if (key.startsWith(STARTED)) {
          started.put(
              key.substring(STARTED.length()),
              StartedTests.Written.of(properties.getProperty(key)));
        }
      }
      return started;
    }

    private static Map<String, String> redIn(Properties properties) {
      var red = new TreeMap<String, String>();
      for (var key : properties.stringPropertyNames()) {
        if (key.startsWith(RED)) {
          red.put(key.substring(RED.length()), properties.getProperty(key));
        }
      }
      return red;
    }

    void write(Path work) {
      var properties = properties();
      try {
        Files.createDirectories(work);
        try (var out = Files.newBufferedWriter(work.resolve(FILE))) {
          properties.store(out, "mutastic gate: where this task started");
        }
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }

    /// The state as [#FILE] keeps it.
    private Properties properties() {
      var properties = new Properties();
      properties.setProperty("session", session);
      properties.setProperty("base", base);
      properties.setProperty("ignored", String.join(",", new TreeSet<>(ignored)));
      baselined.ifPresent(
          ids -> properties.setProperty("baselined", String.join(",", new TreeSet<>(ids))));
      properties.setProperty("tests", String.valueOf(shape.tests()));
      properties.setProperty("disabled", String.valueOf(shape.disabled()));
      properties.setProperty("blocks", String.valueOf(blocks));
      properties.setProperty("tree", tree);
      stopped.ifPresent(
          ids -> properties.setProperty("stopped", String.join(",", new TreeSet<>(ids))));
      red.forEach((test, body) -> properties.setProperty(RED + test, body));
      shape.written().forEach((test, is) -> properties.setProperty(STARTED + test, is.kept()));
      if (!operators.isEmpty()) {
        properties.setProperty("operators", String.join(",", operators));
      }
      excluded.ifPresent(
          tests -> properties.setProperty("excluded", String.join(",", new TreeSet<>(tests))));
      return properties;
    }

    static boolean close(Path work) {
      try {
        return Files.deleteIfExists(work.resolve(FILE));
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }
  }

  /// The test files, there when the task started, that it took an expectation out of: by name.
  /// Every mutant is caught by a test made to fit a wrong change, so the score can't show it.
  static Set<String> changedExpectations(List<Path> testSources, String base) {
    var files = new TreeSet<String>();
    for (var root : testSources) {
      var file = "";
      for (var line : new Git(root).diff(base).lines().toList()) {
        if (line.startsWith("--- ")) {
          file =
              line.equals("--- /dev/null")
                  ? ""
                  : Path.of(line.substring(6)).getFileName().toString();
        } else if (!file.isEmpty() && EXPECTATION.matcher(line).find()) {
          files.add(file);
        }
      }
    }
    return files;
  }

  /// How many tests the test sources have, each parameterized test's rows counted, and how many of
  /// them are disabled, from their annotations: see [TestRows]. `dynamic` are the tests whose rows
  /// only a run counts ([Cases]), and `written` those that run, by name ([StartedTests]).
  record Shape(int tests, int disabled, int dynamic, Map<String, StartedTests.Written> written) {
    Shape {
      written = Map.copyOf(written);
    }

    static Shape of(List<Path> testSources) {
      var read = TestRows.read(testSources);
      var rows = read.rows();
      return new Shape(rows.tests(), rows.disabled(), rows.dynamic(), read.tests());
    }

    /// Whether this has fewer tests running than `before`: fewer, or more of them disabled.
    boolean fewerThan(Shape before) {
      return tests < before.tests || disabled > before.disabled;
    }
  }

  /// Whether the task is done, what to say, and whether that's to the agent (`blocks`) or past it,
  /// to the person.
  ///
  /// @param red the tests that failed at this check, to remember: see [State#red]
  record Verdict(boolean passes, boolean gaveUp, String text, Map<String, String> red) {
    Verdict {
      red = Map.copyOf(red);
    }

    Verdict(boolean passes, boolean gaveUp, String text) {
      this(passes, gaveUp, text, Map.of());
    }

    static Verdict pass(String text) {
      return new Verdict(true, false, text);
    }

    static Verdict block(String text) {
      return new Verdict(false, false, text);
    }

    /// Held by tests that fail with no mutant in, which the gate remembers.
    static Verdict red(String text, Map<String, String> failing) {
      return new Verdict(false, false, text, failing);
    }
  }

  /// The session a Claude Code hook's input names, or empty.
  static String session(String hookInput) {
    var found = SESSION.matcher(hookInput);
    return found.find() ? found.group("session") : "";
  }

  /// What a Claude Code hook answers: a block, whose reason is the agent's next instruction, or a
  /// message for the person.
  static String claudeHook(Verdict verdict) {
    return verdict.passes()
        ? "{\"systemMessage\": " + quoted(verdict.text()) + "}"
        : "{\"decision\": \"block\", \"reason\": " + quoted(verdict.text()) + "}";
  }

  /// A JSON string.
  static String quoted(String text) {
    var out = new StringBuilder("\"");
    for (int at = 0; at < text.length(); at++) {
      char ch = text.charAt(at);
      switch (ch) {
        case '"' -> out.append("\\\"");
        case '\\' -> out.append("\\\\");
        case '\n' -> out.append("\\n");
        case '\r' -> out.append("\\r");
        case '\t' -> out.append("\\t");
        default -> {
          if (ch < 0x20) {
            out.append("\\u%04x".formatted((int) ch));
          } else {
            out.append(ch);
          }
        }
      }
    }
    return out.append('"').toString();
  }
}
