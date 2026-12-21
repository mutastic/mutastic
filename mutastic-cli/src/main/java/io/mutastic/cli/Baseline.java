package io.mutastic.cli;

import io.mutastic.api.Mutant;
import io.mutastic.api.MutantResult;
import io.mutastic.api.Status;
import io.mutastic.report.FailOnNew;
import io.mutastic.report.SourceView;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.SequencedSet;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/// `.mutastic/baseline.yaml`: the mutants a project missed when its baseline was taken, by id,
/// written by `mutastic baseline` and committed. A miss that isn't in it is new: `gate` holds only
/// new misses, and `next` offers them first. It shrinks with `baseline --prune` as tests catch its
/// mutants, and is never rewritten to take in new misses, or it would hide them.
///
/// ```yaml
/// operators: defaults
/// baseline:
///   - id: m855c8e3c
///     at: com.example.pricing.Pricing#discount, line 17
///     change: '`>=` becomes `>`'
/// ```
///
/// Ids alone decide: a mutant's id is its class, method, position and change, and stays the same
/// while code around it moves (`StableIdsTest`). `at` and `change` are for whoever reads a diff of
/// it. YAML, as the ignores and proposals are, one entry an id, in order of class and method and
/// then id, so a line moving doesn't reorder it.
///
/// `operators:` is the set the run that took it chose, as `--operators` or `mutastic.yaml` chose
/// it: a mutant only another set makes isn't in a baseline taken without it, so `--prune` under
/// another set would take it for gone. A baseline from before it was written has none.
///
/// A build of modules keeps one baseline, at its root, that takes in each module once: `modules:`
/// lists those taken, `[':app', ':core']`, and each of their entries says its `module:`, so pruning
/// one module never drops another's. A baseline with no `modules:` was taken of the build's own
/// directory, `:`, or before modules were written; its entries count as `:`'s.
///
/// `timeouts:`, after the misses, lists the mutants that timed out when it was taken, entries as
/// theirs are (decision 85). A timeout counts as caught, but a faster machine may finish the same
/// mutant with no test failing: `run --fail-on-new` says such a one, and doesn't fail on it.
/// `gate`, `next` and `--prune` read the misses alone. A baseline with no timeouts has no list, and
/// one from before it was written reads as before.
final class Baseline {
  static final Path FILE = Path.of(".mutastic", "baseline.yaml");

  private static final List<String> HEADER =
      List.of(
          "# The mutants this project missed when its baseline was taken, written by `mutastic"
              + " baseline`.",
          "# Commit it. A miss that isn't here is new: the gate holds only new misses. As tests",
          "# catch these, `mutastic baseline --prune` drops them; it never takes in new misses.");

  private static final String LIST = "baseline:";

  /// The list the mutants that timed out are under, after the misses.
  private static final String TIMEOUTS = "timeouts:";

  /// What's said above [#TIMEOUTS], for whoever reads the file.
  private static final String TIMEOUTS_SAID =
      "# These timed out when the baseline was taken, which counts as caught: one missed now isn't"
          + " new.";

  /// A line naming a list, at the start of the line: `baseline:`, `timeouts:`.
  private static final Pattern LIST_NAMED = Pattern.compile("^[a-z]++:\\s*+$");

  private static final Pattern ID = Pattern.compile("^\\s*+- id: (?<id>m[0-9a-f]{8})\\s*+$");

  private static final Pattern OPERATORS =
      Pattern.compile("^operators: (?<operators>\\S.*?)\\s*+$");

  private static final Pattern MODULES = Pattern.compile("^modules: \\[(?<modules>.*)]\\s*+$");

  private static final Pattern MODULE =
      Pattern.compile("^ {4}module: '(?<module>(?:[^']|'')*+)'\\s*+$");

  /// The build's own directory, as a command that names no module has it.
  static final String ROOT = ":";

  /// One mutant, with where it is and what it changes, for the reader.
  record Entry(String id, String at, String change) {}

  /// What a run gives a baseline: an entry for each mutant no test catches, and for each that timed
  /// out.
  record Taken(List<Entry> missed, List<Entry> timedOut) {
    /// Both from a run's results, each in the file's order.
    static Taken of(List<MutantResult> results, SourceView sources) {
      return new Taken(entries(results, sources), timeoutEntries(results, sources));
    }
  }

  private Baseline() {}

  /// The ids of the misses in the project's baseline; empty when it has none.
  static SequencedSet<String> ids(Path directory) {
    var file = directory.resolve(FILE);
    return Files.isRegularFile(file) ? idsIn(read(file)) : new LinkedHashSet<>();
  }

  /// The ids of the mutants that timed out when the project's baseline was taken; empty when it has
  /// none, or was taken before they were written.
  static SequencedSet<String> timeouts(Path directory) {
    var file = directory.resolve(FILE);
    return Files.isRegularFile(file) ? timeoutsIn(read(file)) : new LinkedHashSet<>();
  }

  /// The ids of the misses in a baseline's text.
  static SequencedSet<String> idsIn(String text) {
    return idsUnder(text, false);
  }

  /// The ids of the mutants that timed out, in a baseline's text.
  static SequencedSet<String> timeoutsIn(String text) {
    return idsUnder(text, true);
  }

  /// The ids under `timeouts:`, or under `baseline:`: an entry belongs to the last list named above
  /// it, and one with none above it is a miss.
  private static SequencedSet<String> idsUnder(String text, boolean timedOut) {
    var ids = new LinkedHashSet<String>();
    boolean inTimeouts = false;
    for (var line : text.lines().toList()) {
      var entry = ID.matcher(line);
      if (entry.matches()) {
        if (inTimeouts == timedOut) {
          ids.add(entry.group("id"));
        }
      } else if (LIST_NAMED.matcher(line).matches()) {
        inTimeouts = line.strip().equals(TIMEOUTS);
      }
    }
    return ids;
  }

  /// The baseline as it was at a commit: what a gated task started from.
  static SequencedSet<String> idsAt(Path directory, String commit) {
    return new Git(directory).at(commit, FILE).map(Baseline::idsIn).orElseGet(LinkedHashSet::new);
  }

  /// The operators the baseline was taken under, `defaults` or `stronger,-stream`: empty for a
  /// baseline from before they were written, or none.
  static Optional<String> operators(Path directory) {
    var file = directory.resolve(FILE);
    if (!Files.isRegularFile(file)) {
      return Optional.empty();
    }
    return read(file)
        .lines()
        .map(OPERATORS::matcher)
        .filter(Matcher::matches)
        .map(found -> found.group("operators"))
        .findFirst();
  }

  static boolean exists(Path directory) {
    return Files.isRegularFile(directory.resolve(FILE));
  }

  /// The modules the baseline was taken of, in the order they were: `:` alone for one with no
  /// `modules:`, and none when there's no baseline.
  static List<String> modules(Path directory) {
    var file = directory.resolve(FILE);
    if (!Files.isRegularFile(file)) {
      return List.of();
    }
    return read(file)
        .lines()
        .map(MODULES::matcher)
        .filter(Matcher::matches)
        .findFirst()
        .map(found -> listed(found.group("modules")))
        .orElse(List.of(ROOT));
  }

  /// `':app', ':core'` as the modules it names.
  private static List<String> listed(String modules) {
    return java.util.Arrays.stream(modules.split(","))
        .map(String::strip)
        .filter(module -> module.length() >= 2 && module.startsWith("'") && module.endsWith("'"))
        .map(module -> module.substring(1, module.length() - 1).replace("''", "'"))
        .toList();
  }

  /// The ids of `module`'s misses: those that say it, and for `:` those that say none.
  static Set<String> idsOf(Path directory, String module) {
    var file = directory.resolve(FILE);
    var ids = new LinkedHashSet<String>();
    if (!Files.isRegularFile(file)) {
      return ids;
    }
    String id = "";
    String of = ROOT;
    for (var line : misses(read(file))) {
      var entry = ID.matcher(line);
      var named = MODULE.matcher(line);
      if (entry.matches()) {
        addOf(ids, id, of, module);
        id = entry.group("id");
        of = ROOT;
      } else if (named.matches()) {
        of = named.group("module").replace("''", "'");
      }
    }
    addOf(ids, id, of, module);
    return ids;
  }

  private static void addOf(Set<String> ids, String id, String of, String module) {
    if (!id.isEmpty() && of.equals(module)) {
      ids.add(id);
    }
  }

  /// A mutant no test catches, missed or reached by none: what a baseline holds, and what `run
  /// --fail-on-new` counts as a new miss when the baseline doesn't hold it.
  static boolean uncaught(MutantResult result) {
    return FailOnNew.uncaught(result);
  }

  /// A mutant whose tests didn't finish in time: caught, but kept under the baseline's `timeouts:`,
  /// as a faster machine may finish it uncaught.
  static boolean timedOut(MutantResult result) {
    return result.status() == Status.TIMED_OUT;
  }

  /// An entry for each mutant no test catches, in the file's order.
  static List<Entry> entries(List<MutantResult> results, SourceView sources) {
    return entries(results, sources, Baseline::uncaught);
  }

  /// An entry for each mutant that timed out, in the file's order, for its `timeouts:`.
  static List<Entry> timeoutEntries(List<MutantResult> results, SourceView sources) {
    return entries(results, sources, Baseline::timedOut);
  }

  private static List<Entry> entries(
      List<MutantResult> results, SourceView sources, Predicate<MutantResult> held) {
    return results.stream()
        .filter(held)
        .map(MutantResult::mutant)
        .sorted(
            Comparator.comparing(Mutant::className)
                .thenComparing(Mutant::methodName)
                .thenComparing(Mutant::id))
        .map(mutant -> new Entry(mutant.id(), at(mutant), sources.advice(mutant).change()))
        .toList();
  }

  private static String at(Mutant mutant) {
    return "%s#%s, line %d"
        .formatted(mutant.className().replace('/', '.'), mutant.methodName(), mutant.line());
  }

  /// Writes the entries, taken under `operators`, replacing the file.
  static void write(Path directory, String operators, List<Entry> entries) {
    write(directory, operators, ROOT, entries);
  }

  /// Writes `module`'s entries, taken under `operators`, with no mutant that timed out.
  static void write(Path directory, String operators, String module, List<Entry> entries) {
    write(directory, operators, module, new Taken(entries, List.of()));
  }

  /// Writes `module`'s misses and the mutants that timed out, taken under `operators`: the file,
  /// when there's none; else each list added after those of the modules it holds, which stay as
  /// they are. A module but `:` is listed under `modules:`, and each of its entries says it.
  static void write(Path directory, String operators, String module, Taken taken) {
    var entries = taken.missed();
    var timeouts = taken.timedOut();
    var file = directory.resolve(FILE);
    var text = Files.isRegularFile(file) ? read(file) : "";
    var modules = new ArrayList<>(modules(directory));
    modules.add(module);
    var lines = new ArrayList<>(HEADER);
    lines.add("operators: " + operators);
    if (!modules.equals(List.of(ROOT))) {
      lines.add(
          "modules: [" + String.join(", ", modules.stream().map(Baseline::quoted).toList()) + "]");
    }
    lines.add(LIST);
    lines.addAll(misses(text));
    addEntries(lines, module, entries);
    var heldTimeouts = heldTimeouts(text);
    if (!heldTimeouts.isEmpty() || !timeouts.isEmpty()) {
      lines.add(TIMEOUTS_SAID);
      lines.add(TIMEOUTS);
      lines.addAll(heldTimeouts);
      addEntries(lines, module, timeouts);
    }
    writeLines(file, lines);
  }

  private static void addEntries(List<String> lines, String module, List<Entry> entries) {
    for (var entry : entries) {
      lines.add("  - id: " + entry.id());
      lines.add("    at: " + quoted(entry.at()));
      lines.add("    change: " + quoted(entry.change()));
      if (!module.equals(ROOT)) {
        lines.add("    module: " + quoted(module));
      }
    }
  }

  /// The lines of a baseline's misses, as they are: everything after `baseline:`, to the timeouts.
  private static List<String> misses(String text) {
    var lines = text.lines().toList();
    int list = lines.indexOf(LIST);
    if (list < 0) {
      return List.of();
    }
    int end = lines.indexOf(TIMEOUTS_SAID);
    if (end < 0) {
      end = lines.indexOf(TIMEOUTS);
    }
    return lines.subList(list + 1, end > list ? end : lines.size());
  }

  /// The lines of a baseline's timeouts, as they are: everything after `timeouts:`.
  private static List<String> heldTimeouts(String text) {
    var lines = text.lines().toList();
    int list = lines.indexOf(TIMEOUTS);
    return list < 0 ? List.of() : lines.subList(list + 1, lines.size());
  }

  /// Drops the entries whose ids are in `caught`, each whole, and keeps the rest as they were: how
  /// many it dropped.
  static int prune(Path directory, Set<String> caught) {
    var file = directory.resolve(FILE);
    var kept = new ArrayList<String>();
    int dropped = 0;
    boolean dropping = false;
    for (var line : read(file).lines().toList()) {
      var id = ID.matcher(line);
      if (id.matches()) {
        dropping = caught.contains(id.group("id"));
        dropped += dropping ? 1 : 0;
      } else if (!line.startsWith("    ")) {
        dropping = false;
      }
      if (!dropping) {
        kept.add(line);
      }
    }
    writeLines(file, kept);
    return dropped;
  }

  /// In single quotes, as YAML has them: a quote inside is doubled.
  private static String quoted(String value) {
    return "'" + value.replace("'", "''") + "'";
  }

  private static String read(Path file) {
    try {
      return Files.readString(file);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static void writeLines(Path file, List<String> lines) {
    try {
      Files.createDirectories(file.getParent());
      Files.write(file, lines);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
