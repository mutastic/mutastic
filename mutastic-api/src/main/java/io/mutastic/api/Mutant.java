package io.mutastic.api;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/// One mutation of one instruction: which method, which mutation site in it (counted in bytecode
/// order), and what the instruction becomes. A skipped mutant never runs: the change can't be told
/// apart from the original, or it's code no test is meant to pin.
///
/// @param className the class's internal name, `com/example/Pricing`
/// @param ordinal which site in the method, counted per kind of site: every arithmetic, branch and
///   return instruction counts as an instruction site, and every call as a call site, whichever
///   operators apply, so a new operator never shifts the ids of existing mutants
/// @param original the instruction: an opcode, `IF_ICMPLT`, or a call, `INVOKEVIRTUAL
///   com/example/Audit.record(Ljava/lang/String;)V`
/// @param replacement what it becomes: `IF_ICMPLE`, `return false` or `remove call`
/// @param skipped why it doesn't run, `equivalent: already returns the default`, if it doesn't
/// @param copies more sites (of the same kind) that get the same change at the same time: the
///   copies javac makes of a `finally` block, one per way out of the `try`
/// @param operands what the instruction works on, as the source names it (`total`, `100`), when the
///   bytecode before it says; not part of the fingerprint
/// @param inlinedFrom the source file `line` is in, under a source root (`probe/Helpers.kt`), when
///   the instruction is a copy of code from another file than the class's: what kotlinc's inline
///   functions leave; not part of the fingerprint
/// @param inputs which of the operands are the method's inputs, as the source names them: a
///   parameter, or a field reached from one, that the method neither assigns nor shadows (decision
///   78); a card's fix names an input only when it's one. Not part of the fingerprint
public record Mutant(
    String className,
    String methodName,
    String descriptor,
    int ordinal,
    int line,
    Operator operator,
    String original,
    String replacement,
    Optional<String> skipped,
    List<Integer> copies,
    List<String> operands,
    Optional<String> inlinedFrom,
    List<String> inputs) {

  /// Copies `copies`, `operands` and `inputs`, so lists changed later don't change the mutant.
  public Mutant {
    copies = List.copyOf(copies);
    operands = List.copyOf(operands);
    inputs = List.copyOf(inputs);
  }

  /// A mutant none of whose operands is known to be an input.
  public Mutant(
      String className,
      String methodName,
      String descriptor,
      int ordinal,
      int line,
      Operator operator,
      String original,
      String replacement,
      Optional<String> skipped,
      List<Integer> copies,
      List<String> operands,
      Optional<String> inlinedFrom) {
    this(
        className,
        methodName,
        descriptor,
        ordinal,
        line,
        operator,
        original,
        replacement,
        skipped,
        copies,
        operands,
        inlinedFrom,
        List.of());
  }

  /// A mutant in its class's own file.
  public Mutant(
      String className,
      String methodName,
      String descriptor,
      int ordinal,
      int line,
      Operator operator,
      String original,
      String replacement,
      Optional<String> skipped,
      List<Integer> copies,
      List<String> operands) {
    this(
        className,
        methodName,
        descriptor,
        ordinal,
        line,
        operator,
        original,
        replacement,
        skipped,
        copies,
        operands,
        Optional.empty());
  }

  /// A mutant whose operands aren't known.
  public Mutant(
      String className,
      String methodName,
      String descriptor,
      int ordinal,
      int line,
      Operator operator,
      String original,
      String replacement,
      Optional<String> skipped,
      List<Integer> copies) {
    this(
        className,
        methodName,
        descriptor,
        ordinal,
        line,
        operator,
        original,
        replacement,
        skipped,
        copies,
        List.of());
  }

  /// A mutant of one site.
  public Mutant(
      String className,
      String methodName,
      String descriptor,
      int ordinal,
      int line,
      Operator operator,
      String original,
      String replacement,
      Optional<String> skipped) {
    this(
        className,
        methodName,
        descriptor,
        ordinal,
        line,
        operator,
        original,
        replacement,
        skipped,
        List.of());
  }

  /// The same mutant, skipped for `reason` (`user: …`).
  @Internal
  public Mutant skippedFor(String reason) {
    return new Mutant(
        className,
        methodName,
        descriptor,
        ordinal,
        line,
        operator,
        original,
        replacement,
        Optional.of(reason),
        copies,
        operands,
        inlinedFrom,
        inputs);
  }

  /// How a twin's skip starts: `twin: same as m11989fc0`. A twin always does what another mutant at
  /// its place does, so it doesn't run: that one runs for it, and the place counts once.
  public static final String SAME_AS = "twin: same as ";

  /// The same mutant, a twin of `partner`'s: skipped, as `partner` runs for it.
  @Internal
  public Mutant sameAs(String partner) {
    return skippedFor(SAME_AS + partner);
  }

  /// The id of the mutant this one always does the same as, which runs for it, when it's a twin.
  public Optional<String> sameAs() {
    return skipped
        .filter(reason -> reason.startsWith(SAME_AS))
        .map(reason -> reason.substring(SAME_AS.length()));
  }

  /// The same mutant, to run: for an audit of what a filter skips.
  @Internal
  public Mutant unskipped() {
    return new Mutant(
        className,
        methodName,
        descriptor,
        ordinal,
        line,
        operator,
        original,
        replacement,
        Optional.empty(),
        copies,
        operands,
        inlinedFrom,
        inputs);
  }

  /// The same mutant, at where its code really is: `file` when that's another file than its
  /// class's.
  @Internal
  public Mutant at(int realLine, Optional<String> file) {
    return new Mutant(
        className,
        methodName,
        descriptor,
        ordinal,
        realLine,
        operator,
        original,
        replacement,
        skipped,
        copies,
        operands,
        file,
        inputs);
  }

  /// Whether the change is made at `site` (counted in this mutant's kind of site).
  @Internal
  public boolean changes(int site) {
    return site == ordinal || copies.contains(site);
  }

  /// Stable across runs and line moves: class, method, site and replacement, and the operator for
  /// all but the first ones still built in ([BuiltIn#first]), but no line number, because code
  /// moves during review far more often than it changes. A `finally` block's copies share the first
  /// copy's fingerprint.
  public String fingerprint() {
    var key =
        className
            + "#"
            + methodName
            + descriptor
            + "@"
            + ordinal
            + ":"
            + replacement
            + (operator instanceof BuiltIn builtIn && builtIn.first() ? "" : "|" + operator.id());
    try {
      var hash = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(hash, 0, 8);
    } catch (NoSuchAlgorithmException e) {
      throw new AssertionError("every JDK has SHA-256", e);
    }
  }

  /// `m11989fc0`: what people type.
  public String id() {
    return "m" + fingerprint().substring(0, 8);
  }

  /// `com.example.Pricing`.
  public String binaryName() {
    return className.replace('/', '.');
  }
}
