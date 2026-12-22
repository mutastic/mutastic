package io.mutastic.report;

import io.mutastic.api.BuiltIn;
import io.mutastic.api.Mutant;
import io.mutastic.api.Status;
import io.mutastic.output.Glyphs;
import io.mutastic.output.Style;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/// What `explain` teaches after a mutant's card: the change in the bytecode, opcode by opcode, and
/// how a jump relates to the source; what the operator does; how the id is made; which site it is;
/// and how the last full run went.
public final class Explanation {
  /// Under the text after a row's label: ` = bytecode `.
  private static final String INDENT = " ".repeat(16);

  /// At most this many columns, indent included, broken between words.
  private static final int WIDTH = 100;

  private final SourceView sources;
  private final Style style;
  private final OperatorDocs docs;

  /// With each operator's place in the latest docs.
  public Explanation(SourceView sources, Style style) {
    this(sources, style, OperatorDocs.LATEST);
  }

  /// With each operator's place in `docs`: the docs of the mutastic running.
  public Explanation(SourceView sources, Style style, OperatorDocs docs) {
    this.sources = sources;
    this.style = style;
    this.docs = docs;
  }

  /// The arid rule that skipped a mutant: its section of the docs, and the `mutastic.yaml` rule
  /// that brings back that rule's skips in its method.
  public record Arid(io.mutastic.api.AridRule rule, String docs, String bringBack) {}

  /// What to put in `mutastic.yaml` to run it, when one of mutastic's own arid rules skipped it. A
  /// `toString()`'s helper or lambda comes back with the `toString()` it serves.
  public static Optional<Arid> arid(Mutant mutant, OperatorDocs docs) {
    return mutant
        .skipped()
        .flatMap(io.mutastic.api.AridRule::of)
        .map(rule ->
            new Arid(
                rule,
                rule.url(docs.base()),
                """
                rules:
                  - mutate: %s#%s
                    arid: [%s]
                    reason: <why a test should check it>
                """
                    .formatted(
                        Untrusted.value(mutant.className().replace('/', '.')),
                        Untrusted.value(keptIn(mutant, rule)),
                        rule.id())));
  }

  /// The method a `mutate:` rule names to bring it back: its own, or for a `toString()`'s helper or
  /// lambda, the `toString()` it serves, the last name in its reason.
  private static String keptIn(Mutant mutant, io.mutastic.api.AridRule rule) {
    if (rule != io.mutastic.api.AridRule.DEBUG_REPRESENTATIONS) {
      return mutant.methodName();
    }
    var reason = mutant.skipped().orElse("");
    var served = reason.lastIndexOf("()`");
    return reason.substring(reason.lastIndexOf('`', served - 1) + 1, served);
  }

  /// How the last full run went for it: its status, and the test that caught it if one did.
  ///
  /// @param caughtByDisplayName the name `caughtBy`'s framework shows for it, where the test's code
  ///   gives one (decision 83)
  public record LastRun(
      Status status, Optional<String> caughtBy, Optional<String> caughtByDisplayName) {
    /// A last run whose catcher has no display name.
    public LastRun(Status status, Optional<String> caughtBy) {
      this(status, caughtBy, Optional.empty());
    }
  }

  /// The rows `explain` shows for `mutant`: bytecode, operator, the arid rule that skipped it if
  /// one did, id, site and last run, `none yet` when `lastRun` is empty.
  public String render(Mutant mutant, Optional<LastRun> lastRun) {
    var rows = new ArrayList<String>();
    rows.add(heading());
    addRow(rows, "bytecode", bytecode(mutant));
    addRow(rows, "operator", operator(mutant));
    arid(mutant, docs).ifPresent(arid -> addArid(rows, arid));
    addRow(rows, "id", id(mutant));
    addRow(rows, "site", List.of(Untrusted.escape(site(mutant))));
    addRow(
        rows,
        "last run",
        List.of(
            lastRun.map(Explanation::described).orElse("none yet: `run` or `next` records one")));
    return String.join("\n", rows) + "\n";
  }

  /// The arid rule, its docs and the rule to copy: that, as it's to be copied, never broken between
  /// words.
  private void addArid(List<String> rows, Arid arid) {
    addRow(
        rows,
        "arid",
        List.of(
            arid.rule().id() + ": " + arid.rule().description(),
            "docs: " + arid.docs(),
            "to run it, add to mutastic.yaml:"));
    arid.bringBack().lines().forEach(line -> rows.add(INDENT + "  " + line));
  }

  /// `mutastic/boundary: what it does`. Its place in the docs is on the card, beside `= mutant`.
  private static List<String> operator(Mutant mutant) {
    var operator = mutant.operator();
    return List.of(operator.id() + ": " + operator.explanation());
  }

  private String heading() {
    var title = " About this mutant ";
    return "\n"
        + style.bold(title)
        + style.dim(Glyphs.RULE.repeat(Math.max(4, 66 - title.length())));
  }

  /// `IF_ICMPLT → IF_ICMPLE`, then what each does, then how the jump relates to the source.
  private List<String> bytecode(Mutant mutant) {
    var lines = new ArrayList<String>();
    lines.add(
        style.bold(
            Untrusted.value(mutant.original()) + " → " + Untrusted.value(mutant.replacement())));
    lines.addAll(meanings(mutant));
    jump(mutant).map(Untrusted::escape).ifPresent(lines::add);
    return lines;
  }

  /// `IF_ICMPLT: jump if the first int is less than the second`: what each opcode does, the
  /// original's first, for each one there are words for.
  static List<String> meanings(Mutant mutant) {
    var meanings = new ArrayList<String>();
    for (String opcode : List.of(mutant.original(), mutant.replacement())) {
      Opcodes.describe(opcode).ifPresent(words -> meanings.add(opcode + ": " + words));
    }
    return meanings;
  }

  /// A conditional jump usually tests the opposite of the source: javac jumps past an `if`'s body
  /// when its condition is false. Said in the mutant's own terms when its operands are known.
  Optional<String> jump(Mutant mutant) {
    var operator = mutant.operator();
    if (!Advice.onJump(operator)) {
      return Optional.empty();
    }
    var opcode = mutant.original();
    if (sources.written(mutant).operands().isEmpty()
        && (opcode.equals("IFEQ") || opcode.equals("IFNE"))) {
      return Optional.of(
          "which of the condition's checks this jump is can't be told from the source, so which"
              + " way it goes isn't said");
    }
    if (sources.asWritten(mutant)) {
      return Optional.of(
          "here the jump is taken when the condition holds, as the first test of an `||` is, so"
              + " it reads as the source does");
    }
    return Optional.of(
        concrete(mutant)
            .orElse(
                "javac compiles an `if` to a jump past its body when the condition is false, so"
                    + " the jump tests the opposite of the source"));
  }

  /// `javac compiles total >= 100 to IF_ICMPLT, a jump past the body when total < 100 ...`.
  private Optional<String> concrete(Mutant mutant) {
    var operands = sources.written(mutant).operands();
    var advice = sources.advice(mutant);
    var jumps = Opcodes.symbol(mutant.original());
    var mutatedJumps = Opcodes.symbol(mutant.replacement());
    if (operands.size() != 2
        || !known(List.of(advice.before(), advice.after(), jumps, mutatedJumps))) {
      return Optional.empty();
    }
    var compared = "`%s %s %s`";
    var left = operands.get(0);
    var right = operands.get(1);
    return Optional.of(
        ("javac compiles %s to %s, a jump past the body when %s: the opposite of the source."
                + " With %s it jumps when %s, so the body runs only when %s")
            .formatted(
                compared.formatted(left, advice.before().get(), right),
                mutant.original(),
                compared.formatted(left, jumps.get(), right),
                mutant.replacement(),
                compared.formatted(left, mutatedJumps.get(), right),
                compared.formatted(left, advice.after().get(), right)));
  }

  private static boolean known(List<Optional<String>> all) {
    return all.stream().allMatch(Optional::isPresent);
  }

  /// How the id is made, then why it stays the same.
  static List<String> id(Mutant mutant) {
    boolean first = mutant.operator() instanceof BuiltIn builtIn && builtIn.first();
    return List.of(
        ("%s: `m` and the first 8 hex digits of its fingerprint, %s, a SHA-256 of the class,"
                + " method, site and change%s")
            .formatted(mutant.id(), mutant.fingerprint(), first ? "" : ", and the operator"),
        "no line number goes in, so the id stays the same when code above it moves");
  }

  /// Which site of its method it is, and how the sites are counted.
  static String site(Mutant mutant) {
    if (mutant.operator() instanceof io.mutastic.api.ClassMutator) {
      return "a change to the class as a whole, on %s".formatted(mutant.methodName());
    }
    if (mutant.operator() instanceof io.mutastic.api.Mutator && !mutant.operator().onCalls()) {
      return "instruction %d of %s%s, counting every instruction in bytecode order from 1"
          .formatted(mutant.ordinal() + 1, mutant.methodName(), mutant.descriptor());
    }
    var kind = mutant.operator().onCalls() ? "call site" : "instruction site";
    var counted =
        mutant.operator().onCalls()
            ? "calls are counted in bytecode order"
            : "arithmetic, branches and returns are counted in bytecode order; calls apart";
    return "%s %d of %s%s, counting from 1 (%s)"
        .formatted(kind, mutant.ordinal() + 1, mutant.methodName(), mutant.descriptor(), counted);
  }

  /// ` = bytecode first line`, then the rest dim beneath it, each wrapped under the first.
  private void addRow(List<String> rows, String label, List<String> lines) {
    var first = wrapped(lines.getFirst());
    rows.add(
        "    %s %s  %s"
            .formatted(
                style.dim("="), style.blue(style.bold("%-8s".formatted(label))), first.getFirst()));
    first.stream().skip(1).forEach(line -> rows.add(INDENT + line));
    lines.stream()
        .skip(1)
        .flatMap(line -> wrapped(line).stream())
        .forEach(line -> rows.add(INDENT + style.dim(line)));
  }

  private static List<String> wrapped(String text) {
    var lines = new ArrayList<String>();
    var line = new StringBuilder();
    for (String word : List.of(text.split(" ", -1))) {
      if (line.length() > 0 && INDENT.length() + line.length() + 1 + word.length() > WIDTH) {
        lines.add(line.toString());
        line.setLength(0);
      }
      if (line.length() > 0) {
        line.append(' ');
      }
      line.append(word);
    }
    lines.add(line.toString());
    return lines;
  }

  /// The last run's result, in words: `missed: every covering test still passed`.
  static String described(LastRun run) {
    return switch (run.status()) {
      case CAUGHT ->
          "caught"
              + run.caughtBy()
                  .map(test ->
                      " by " + ShownNames.of(AgentText.shortName(test), run.caughtByDisplayName()))
                  .orElse("");
      case MISSED -> "missed: every covering test still passed";
      case TIMED_OUT -> "caught: its tests ran out of time";
      case NOT_COVERED -> "not covered: no test reached its line";
      case NOT_REACHED -> "not reached: every covering test passed without running it";
      case SKIPPED -> "skipped";
    };
  }
}
