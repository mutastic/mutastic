package io.mutastic.report; // shard check

import io.mutastic.api.BuiltIn; // shard check
import io.mutastic.api.Mutant; // shard check
import java.io.IOException; // shard check
import java.io.UncheckedIOException; // shard check
import java.nio.file.Files; // shard check
import java.nio.file.Path; // shard check
import java.util.List; // shard check
import java.util.Optional; // shard check
import java.util.function.Function; // shard check
import java.util.regex.Pattern; // shard check
import org.jspecify.annotations.Nullable; // shard check

/// A mutant as the user wrote it: its source file and line, and the line as the mutant has it.
public final class SourceView { // shard check
  private final Path root; // shard check
  private final List<Path> sources; // shard check
  private final List<Path> testSources; // shard check
  private final Invocation invocation; // shard check
  private final Function<String, Optional<String>> classSources; // shard check

  /// Whether what it gives of the project's text is shown: [Untrusted#value]d, for a person's or an
  /// agent's reading. Events and report files keep it as it is.
  private final boolean shown; // shard check

  /// `root` is the project directory, which locations are relative to.
  public SourceView(Path root, List<Path> sources) { // shard check
    this(root, sources, List.of()); // shard check
  } // shard check

  /// With the test sources too, so suggested tests match the class they'd go into.
  public SourceView(Path root, List<Path> sources, List<Path> testSources) { // shard check
    this(root, sources, testSources, Invocation.HERE, className -> Optional.empty(), false); // shard check
  } // shard check

  private SourceView(
      Path root, // shard check
      List<Path> sources, // shard check
      List<Path> testSources, // shard check
      Invocation invocation, // shard check
      Function<String, Optional<String>> classSources, // shard check
      boolean shown) { // shard check
    this.root = root; // shard check
    this.sources = List.copyOf(sources); // shard check
    this.testSources = List.copyOf(testSources); // shard check
    this.invocation = invocation; // shard check
    this.classSources = classSources; // shard check
    this.shown = shown; // shard check
  } // shard check

  /// The same, giving the project's text as it's shown to a person or an agent: a file's name and
  /// the advice's words (which quote the code) [Untrusted#escape]d.
  public SourceView shown() { // shard check
    return shown
        ? this
        : new SourceView(root, sources, testSources, invocation, classSources, true); // shard check
  } // shard check

  /// How the person runs mutastic on this run's project, from where they ran it: what the commands
  /// the output offers need, to work as they're copied.
  public SourceView withInvocation(Invocation invocation) { // shard check
    return new SourceView(root, sources, testSources, invocation, classSources, shown); // shard check
  } // shard check

  /// Where each class's source is, under a source root, as its class file names it
  /// (`com/example/tally/Tally.common.kt` for `com/example/tally/Tally_commonKt`), when it's known:
  /// a class's name doesn't always say.
  public SourceView withClassSources(Function<String, Optional<String>> classSources) { // shard check
    return new SourceView(root, sources, testSources, invocation, classSources, shown); // shard check
  } // shard check

  public Invocation invocation() { // shard check
    return invocation; // shard check
  } // shard check

  /// A test class's source file, relative to the project, if it's in the test sources.
  public Optional<String> testFile(String testClass) { // shard check
    return testPath(testClass).map(this::relative); // shard check
  } // shard check

  /// A test class's file, as Java or Kotlin. Java first, as it's what a test class's name has
  /// always found. A nested class, `PricingTest$Discounts`, is in its outermost class's file.
  private Optional<Path> testPath(String testClass) { // shard check
    int dollar = testClass.indexOf('$'); // shard check
    var outermost = dollar < 0 ? testClass : testClass.substring(0, dollar); // shard check
    var relative = outermost.replace('.', '/'); // shard check
    return java.util.stream.Stream.of(".java", ".kt") // shard check
        .flatMap(
            extension -> testSources.stream().map(source -> source.resolve(relative + extension))) // shard check
        .filter(Files::isRegularFile) // shard check
        .findFirst(); // shard check
  } // shard check

  /// Whether the mutant's source is Kotlin.
  boolean isKotlin(Mutant mutant) { // shard check
    return file(mutant).endsWith(".kt"); // shard check
  } // shard check

  /// A test class's source, `com.example.PricingTest`, if it's in the test sources.
  public Optional<String> testSource(String testClass) { // shard check
    return testPath(testClass) // shard check
        .map(file -> { // shard check
          try { // shard check
            return Files.readString(file); // shard check
          } catch (IOException e) { // shard check
            throw new UncheckedIOException(e); // shard check
          } // shard check
        }); // shard check
  } // shard check

  /// `src/main/java/com/example/Pricing.java`, relative to the project, or the class's own path if
  /// no source directory has it.
  public String file(Mutant mutant) { // shard check
    var file = sourceFile(mutant).map(this::relative).orElseGet(() -> namedPath(mutant)); // shard check
    return shown ? Untrusted.value(file) : file; // shard check
  } // shard check

  /// The source file itself, for linking to, if it's there.
  public Optional<Path> path(Mutant mutant) { // shard check
    return sourceFile(mutant).map(SourceView::real); // shard check
  } // shard check

  /// The source file's text exactly as on disk, if it's there.
  public Optional<String> text(Mutant mutant) { // shard check
    return sourceFile(mutant) // shard check
        .map(file -> { // shard check
          try { // shard check
            return Files.readString(file); // shard check
          } catch (IOException e) { // shard check
            throw new UncheckedIOException(e); // shard check
          } // shard check
        }); // shard check
  } // shard check

  /// The source file's lines as written, if it's there.
  public Optional<List<String>> lines(Mutant mutant) { // shard check
    return sourceFile(mutant) // shard check
        .map(file -> { // shard check
          try { // shard check
            return Files.readAllLines(file); // shard check
          } catch (IOException e) { // shard check
            throw new UncheckedIOException(e); // shard check
          } // shard check
        }); // shard check
  } // shard check

  /// The changed line's text, stripped, if the source is there.
  public Optional<String> line(Mutant mutant) { // shard check
    var place = place(mutant); // shard check
    return lines(mutant) // shard check
        .filter(all -> place.line() >= 1 && place.line() <= all.size()) // shard check
        .map(all -> all.get(place.line() - 1).strip()); // shard check
  } // shard check

  /// Where a change is: its line, and 1-based columns on it with the end exclusive.
  public record Place(int line, int start, int end) {} // shard check

  /// Lines of a source file, `first` to `last`, 1-based and inclusive.
  public record Span(int first, int last) { // shard check
    /// Whether any of lines `from` to `to` is one of these.
    public boolean overlaps(int from, int to) { // shard check
      return from <= last && to >= first; // shard check
    } // shard check
  } // shard check

  /// The lines a mutant's card points at: from javac's line, where its statement starts, to the
  /// line its place is on, which can be later (`return !over && location < 9` split over three
  /// lines is all javac's first, though the `<` is on the third). For code kotlinc copied in from
  /// an inline function, its lines in the file it was copied from, as the card has them.
  public Span span(Mutant mutant) { // shard check
    int placed = place(mutant).line(); // shard check
    int javac = Math.max(1, mutant.line()); // shard check
    return new Span(Math.min(javac, placed), Math.max(javac, placed)); // shard check
  } // shard check

  /// The advice for a mutant, its jump read the way the source has it.
  public Advice advice(Mutant mutant) { // shard check
    return escaped(advice(mutant, java.util.Map.of())); // shard check
  } // shard check

  /// The advice with the inputs the covering tests passed, its jump read the way the source has it.
  public Advice advice(io.mutastic.api.MutantResult result) { // shard check
    return escaped(NamedNotes.of(advice(result.mutant(), result.inputs()), result)); // shard check
  } // shard check

  /// The advice as this view gives it: its words quote the code (an operand, a name), so where the
  /// text is shown they're escaped as the code is.
  private Advice escaped(Advice advice) { // shard check
    return shown ? advice.reworded(Untrusted::escape) : advice; // shard check
  } // shard check

  private Advice advice(Mutant mutant, java.util.Map<String, List<Long>> seen) { // shard check
    if (!isKotlin(mutant)) { // shard check
      return bytecodeAdvice(mutant, seen); // shard check
    } // shard check
    var line = rawLine(mutant); // shard check
    var advice =
        mutant.operator() == BuiltIn.REMOVE_CONDITIONAL
            ? KotlinNulls.of(mutant, Inputs.of(mutant, seen), line) // shard check
                .orElseGet(() -> bytecodeAdvice(mutant, seen)) // shard check
            : bytecodeAdvice(mutant, seen); // shard check
    return advice.reworded(asKotlinWrites(mutant)).reworded(KotlinNames.on(line)); // shard check
  } // shard check

  /// The mutant with its operands as its statement writes them: a string javac wrote in by the name
  /// the source gives it, `msg.equals(EXIT_CODE)` for `msg.equals("{}")`.
  ///
  /// A jump on a value whose operands javac's code didn't leave (`++seen % 10 != 0`, the count kept
  /// with `dup_x1` before it's stored), the two sides of the statement's one `==` or `!=`, if it
  /// has just one: which way the jump goes is then that test's, `IFNE` jumping when `!=` holds.
  public Mutant written(Mutant mutant) { // shard check
    var operands = mutant.operands(); // shard check
    if (operands.isEmpty() && onValue(mutant)) { // shard check
      return equality(mutant).map(found -> withOperands(mutant, found.sides())).orElse(mutant); // shard check
    } // shard check
    if (operands.stream().noneMatch(operand -> operand.indexOf('"') >= 0)) { // shard check
      return mutant; // shard check
    } // shard check
    return withOperands(mutant, WrittenOperands.of(operands, String.join("\n", statement(mutant)))); // shard check
  } // shard check

  /// The one `==` or `!=` a jump on a value with no operands can be. Not in Kotlin, whose `!=` on
  /// objects is a call whose result the jump tests.
  private Optional<OneEquality> equality(Mutant mutant) { // shard check
    return isKotlin(mutant) // shard check
        ? Optional.empty() // shard check
        : OneEquality.in(String.join("\n", statement(mutant))); // shard check
  } // shard check

  /// Whether the mutant is of a jump on one value, `IFEQ` or `IFNE`.
  private static boolean onValue(Mutant mutant) { // shard check
    return Advice.onJump(mutant.operator()) // shard check
        && (mutant.original().equals("IFEQ") || mutant.original().equals("IFNE")); // shard check
  } // shard check

  private static Mutant withOperands(Mutant mutant, List<String> written) { // shard check
    return new Mutant(
        mutant.className(), // shard check
        mutant.methodName(), // shard check
        mutant.descriptor(), // shard check
        mutant.ordinal(), // shard check
        mutant.line(), // shard check
        mutant.operator(), // shard check
        mutant.original(), // shard check
        mutant.replacement(), // shard check
        mutant.skipped(), // shard check
        mutant.copies(), // shard check
        written, // shard check
        mutant.inlinedFrom(), // shard check
        mutant.inputs()); // shard check
  } // shard check

  /// `name.isEmpty()` is `length() == 0` to the bytecode, as kotlinc copies it in: the card says
  /// what the line does. And Kotlin's `length` has no brackets.
  private java.util.function.UnaryOperator<String> asKotlinWrites(Mutant mutant) { // shard check
    var text = rawLine(mutant); // shard check
    var empty = KOTLIN_EMPTY.matcher(text); // shard check
    if (empty.find()) { // shard check
      var written = empty.group(); // shard check
      var compared = written.endsWith("isEmpty()") ? "length() == 0" : "length() > 0"; // shard check
      return words -> words.replace("`" + compared + "`", "`" + written + "`"); // shard check
    } // shard check
    return text.contains(".length") ? words -> words.replace("length()", "length") : words -> words; // shard check
  } // shard check

  private static final Pattern KOTLIN_EMPTY = Pattern.compile("[\\w.]*\\.is(Not)?Empty\\(\\)"); // shard check

  private String rawLine(Mutant mutant) { // shard check
    var all = lines(mutant).orElse(List.of()); // shard check
    return mutant.line() >= 1 && mutant.line() <= all.size() ? all.get(mutant.line() - 1) : ""; // shard check
  } // shard check

  /// The advice from the bytecode, its operands as the statement writes them, its jump read from
  /// the mutant as it was found.
  private Advice bytecodeAdvice(Mutant found, java.util.Map<String, List<Long>> seen) { // shard check
    var mutant = written(found); // shard check
    return switch (mutant.operator()) { // shard check
      case BuiltIn.LOGICAL_CONNECTOR ->
          Advice.connector(mutant, Inputs.of(mutant, seen), connective(mutant)); // shard check
      case BuiltIn.CONSTANT_VALUE ->
          Advice.constant(mutant, Inputs.of(mutant, seen), charactersOn(mutant)); // shard check
      case BuiltIn.REMOVE_SWITCH_ARM ->
          Advice.switchArm(mutant, Inputs.of(mutant, seen), charactersOn(mutant)); // shard check
      case BuiltIn.REMOVE_VOID_CALL, BuiltIn.REMOVE_DISCARDED_CALL ->
          Advice.removedCall(mutant, Inputs.of(mutant, seen), String.join("\n", statement(mutant))); // shard check
      default -> Advice.of(mutant, seen, asWritten(found)); // shard check
    }; // shard check
  } // shard check

  /// A number as the line has it: `'a'` for `97`, when the line has that letter in quotes and not
  /// the number. The mutant's own value goes the same way, if it's a character too.
  private java.util.function.UnaryOperator<String> charactersOn(Mutant mutant) { // shard check
    var all = lines(mutant).orElse(List.of()); // shard check
    var text = mutant.line() >= 1 && mutant.line() <= all.size() ? all.get(mutant.line() - 1) : ""; // shard check
    var today = mutant.replacement().split(" ", 4)[1]; // shard check
    boolean quoted = isCharacter(today) && text.contains(quoted(today)); // shard check
    return value -> quoted && isCharacter(value) ? quoted(value) : value; // shard check
  } // shard check

  /// Whether the number is a character that can be written in quotes as it is.
  private static boolean isCharacter(String value) { // shard check
    return value.matches("\\d{2,3}") // shard check
        && Integer.parseInt(value) >= ' '
        && Integer.parseInt(value) <= '~'; // shard check
  } // shard check

  private static String quoted(String value) { // shard check
    return "'" + (char) Integer.parseInt(value) + "'"; // shard check
  } // shard check

  /// The connector a connector mutant swaps, when its statement has just one `&&` or `||`; its two
  /// sides too, when the connector is on the mutant's line and they can be read off it.
  Optional<Advice.Connective> connective(Mutant mutant) { // shard check
    var statement = String.join("\n", statement(mutant)); // shard check
    int ands = occurrences(statement, "&&"); // shard check
    int ors = occurrences(statement, "||"); // shard check
    if (ands + ors != 1) { // shard check
      return Optional.empty(); // shard check
    } // shard check
    var connector = ands == 1 ? "&&" : "||"; // shard check
    // javac's line, not `line(mutant)`, whose place is found from this advice.
    var all = lines(mutant).orElse(List.of()); // shard check
    var text = mutant.line() >= 1 && mutant.line() <= all.size() ? all.get(mutant.line() - 1) : ""; // shard check
    int at = text.indexOf(connector); // shard check
    if (at < 0) { // shard check
      return Optional.of(new Advice.Connective(connector, Optional.empty(), Optional.empty())); // shard check
    } // shard check
    return Optional.of(
        new Advice.Connective(
            connector, Sides.left(text, at), Sides.right(text, at + connector.length()))); // shard check
  } // shard check

  private static int occurrences(String text, String token) { // shard check
    int count = 0; // shard check
    for (int at = text.indexOf(token); at >= 0; at = text.indexOf(token, at + token.length())) { // shard check
      count++; // shard check
    } // shard check
    return count; // shard check
  } // shard check

  /// Whether the mutant's jump tests the condition as written: the statement has the written form
  /// of the jump's test (`a > 0`, from its operands) and not its opposite (`a <= 0`); failing that,
  /// the written operator and not the opposite one anywhere. When it has both or neither, javac's
  /// usual inverted jump. A jump on a boolean goes by its opcode.
  boolean asWritten(Mutant given) { // shard check
    var operator = given.operator(); // shard check
    if (!Advice.onJump(operator)) { // shard check
      return false; // shard check
    } // shard check
    if (given.operands().isEmpty() && onValue(given)) { // shard check
      // Which way it goes is the one test's own: `IFNE` holds for a `!=`, whatever's around it.
      return equality(given).map(found -> found.heldBy(given.original())).orElse(false); // shard check
    } // shard check
    var mutant = written(given); // shard check
    var onBoolean = Advice.jumpsWhenTrue(mutant); // shard check
    if (onBoolean.isPresent()) { // shard check
      return onBoolean.get(); // shard check
    } // shard check
    var inverted = Advice.jump(mutant.original(), mutant.operands(), false); // shard check
    var written = Advice.jump(mutant.original(), mutant.operands(), true); // shard check
    if (inverted.isEmpty() || written.isEmpty()) { // shard check
      return false; // shard check
    } // shard check
    return inStatement(mutant, written.get(), inverted.get()); // shard check
  } // shard check

  /// Whether the statement has the jump's test as written, `written`, rather than its opposite.
  private boolean inStatement(Mutant mutant, String written, String inverted) { // shard check
    var statement = String.join("\n", statement(mutant)); // shard check
    var operands = mutant.operands(); // shard check
    if (operands.size() == 2) { // shard check
      // The other test can have the opposite operator, `a > 0 || b <= 2`: the whole test says.
      boolean asTest = hasTest(statement, operands, written); // shard check
      if (asTest != hasTest(statement, operands, inverted)) { // shard check
        return asTest; // shard check
      } // shard check
    } // shard check
    return statement.contains(" " + written + " ") && !statement.contains(" " + inverted + " "); // shard check
  } // shard check

  /// Whether the statement has `a > 0`, the operands either side of the operator, as whole words.
  private static boolean hasTest(String statement, List<String> operands, String operator) { // shard check
    var test = "%s %s %s".formatted(operands.get(0), operator, operands.get(1)); // shard check
    return Pattern.compile("(?<![\\w$.])" + Pattern.quote(test) + "(?![\\w$(])") // shard check
        .matcher(statement) // shard check
        .find(); // shard check
  } // shard check

  /// The lines of the statement javac gives the mutant's line to: from that line to the one that
  /// ends it.
  private List<String> statement(Mutant mutant) { // shard check
    var all = lines(mutant).orElse(List.of()); // shard check
    int first = mutant.line(); // shard check
    if (first < 1 || first > all.size()) { // shard check
      return List.of(); // shard check
    } // shard check
    return all.subList(first - 1, statementEnd(all, first)); // shard check
  } // shard check

  /// The line that ends the statement starting on `first`, at most [#STATEMENT_LINES] on.
  private static int statementEnd(List<String> all, int first) { // shard check
    int last = first; // shard check
    while (last < all.size() // shard check
        && last - first < STATEMENT_LINES
        && !endsStatement(all.get(last - 1))) { // shard check
      last++; // shard check
    } // shard check
    return last; // shard check
  } // shard check

  /// The lines `first` to `last` of a source file, 1-based and inclusive.
  private record Statement(List<String> all, int first, int last) {} // shard check

  /// The longest statement searched for the changed operator.
  private static final int STATEMENT_LINES = 12; // shard check

  /// Where the mutant's change is in the source.
  ///
  /// javac gives a whole statement the line it starts on, so `return !over && location < 9` split
  /// over three lines is all "line 57", though the `<` is on line 59. So the operator is looked for
  /// on every line of the statement (up to the line that ends it): found exactly once, that's the
  /// place, to the column. Otherwise the place is the statement on javac's line, start to end. For
  /// a removed call it's the method's name; for a returned default, the `return` statement. Columns
  /// 1 to 2 of javac's line when the source isn't there.
  public Place place(Mutant mutant) { // shard check
    var all = lines(mutant).orElse(List.of()); // shard check
    int first = mutant.line(); // shard check
    if (first < 1 || first > all.size() || all.get(first - 1).isBlank()) { // shard check
      return new Place(Math.max(1, first), 1, 2); // shard check
    } // shard check
    var statement = new Statement(all, first, statementEnd(all, first)); // shard check
    return token(mutant) // shard check
        .flatMap(token -> onlyPlaceOf(token, mutant.operator(), statement)) // shard check
        .orElseGet(() -> wholeLine(all.get(first - 1), first)); // shard check
  } // shard check

  /// Where the token is in the statement, if it's there exactly once.
  private static Optional<Place> onlyPlaceOf(
      String token, io.mutastic.api.Operator operator, Statement statement) { // shard check
    @Nullable Place found = null; // shard check
    int count = 0; // shard check
    for (int number = statement.first(); number <= statement.last(); number++) { // shard check
      var text = statement.all().get(number - 1); // shard check
      for (int at = text.indexOf(token); at >= 0; at = text.indexOf(token, at + 1)) { // shard check
        count++; // shard check
        found =
            operator.onCalls() // shard check
                ? new Place(number, at + 1, at + token.length()) // shard check
                : operator == io.mutastic.api.BuiltIn.RETURN_VALUE
                    ? new Place(number, at + 1, text.stripTrailing().length() + 1) // shard check
                    : new Place(number, at + 2, at + token.length()); // inside its spaces
      } // shard check
    } // shard check
    return count == 1 && found != null ? Optional.of(found) : Optional.empty(); // shard check
  } // shard check

  /// The whole line, from its first non-blank character to its end.
  private static Place wholeLine(String line, int number) { // shard check
    int indent = line.length() - line.stripLeading().length(); // shard check
    return new Place(number, indent + 1, line.stripTrailing().length() + 1); // shard check
  } // shard check

  /// The source text the change is to: ` >= ` with its spaces, `record(` for a removed call,
  /// `return ` for a returned default.
  private Optional<String> token(Mutant mutant) { // shard check
    var advice = advice(mutant); // shard check
    return advice
        .before() // shard check
        .map(before -> " " + before + " ") // shard check
        .or(() ->
            mutant.operator().onCalls() // shard check
                ? Optional.of(calledName(mutant.original()) + "(") // shard check
                : mutant.operator() == io.mutastic.api.BuiltIn.RETURN_VALUE
                    ? Optional.of("return ") // shard check
                    : Optional.empty()); // shard check
  } // shard check

  /// A line that ends a statement or opens or closes a block: the statement can't run past it.
  private static boolean endsStatement(String line) { // shard check
    var code = line.contains("//") ? line.substring(0, line.indexOf("//")) : line;
    var end = code.stripTrailing(); // shard check
    return end.endsWith(";") || end.endsWith("{") || end.endsWith("}"); // shard check
  } // shard check

  /// `record` for `INVOKEVIRTUAL com/example/Audit.record(Ljava/lang/String;)V`. kotlinc adds a
  /// hash to the name of a function taking an inline class (`Text--4IGK_g` for Compose's `Text`),
  /// after a `-` no Java name can have: the source calls it by what comes before.
  static String calledName(String call) { // shard check
    var target = call.substring(call.indexOf(' ') + 1, call.indexOf('(')); // shard check
    var name = target.substring(target.lastIndexOf('.') + 1); // shard check
    int mangled = name.indexOf('-'); // shard check
    return mangled > 0 ? name.substring(0, mangled) : name; // shard check
  } // shard check

  /// What a card shows of the mutant's change: its statement's lines, as written and as the mutant
  /// has them when the source shows the change exactly, and the change in words.
  public Diff diff(Mutant mutant, Advice advice) { // shard check
    var all = lines(mutant).orElse(List.of()); // shard check
    int line = mutant.line(); // shard check
    if (line < 1 || line > all.size() || all.get(line - 1).isBlank()) { // shard check
      return new Diff(0, List.of(), Optional.empty(), advice.change()); // shard check
    } // shard check
    boolean kotlin = isKotlin(mutant); // shard check
    boolean ownLine = mutant.operator() == BuiltIn.REMOVE_SWITCH_ARM; // shard check
    int first = ownLine ? line : Statements.start(all, line, kotlin); // shard check
    int last = ownLine ? line : Statements.end(all, line, kotlin); // shard check
    var before = all.subList(first - 1, last); // shard check
    int from = before.subList(0, line - first).stream().mapToInt(text -> text.length() + 1).sum(); // shard check
    var changed =
        new ChangedSource(String.join("\n", before), from, kotlin) // shard check
            .changed(written(mutant), advice) // shard check
            .map(text -> Statements.linesOf(text, before)) // shard check
            .filter(after -> !after.equals(before)); // shard check
    return new Diff(first, before, changed, advice.change()); // shard check
  } // shard check

  /// The mutant's change as source, when its card can show it: the span it replaces, and what
  /// replaces it.
  public Optional<SourceChange> change(Mutant mutant) { // shard check
    return SourceChange.of(diff(mutant, advice(mutant))); // shard check
  } // shard check

  /// Where the mutant's line is: for code copied in from another file, that file and no other, as
  /// the line is one of its; for a class whose class file names its file, that file and no other,
  /// so a missing source root shows as no file, never as another file of the package that mentions
  /// the class (a `JsonObject` placed in `PathMatcher.kt`).
  private Optional<Path> sourceFile(Mutant mutant) { // shard check
    var found =
        sources.stream() // shard check
            .map(source -> source.resolve(namedPath(mutant))) // shard check
            .filter(Files::isRegularFile) // shard check
            .findFirst(); // shard check
    boolean named =
        mutant.inlinedFrom().isPresent() || classSources.apply(mutant.className()).isPresent(); // shard check
    return named ? found : found.or(() -> kotlinFile(mutant)); // shard check
  } // shard check

  /// The path its class file names, when it names one; else the one its class's name implies.
  private String namedPath(Mutant mutant) { // shard check
    return mutant.inlinedFrom().isPresent() // shard check
        ? expectedPath(mutant) // shard check
        : classSources.apply(mutant.className()).orElseGet(() -> expectedPath(mutant)); // shard check
  } // shard check

  /// Where kotlinc's class came from: Kotlin doesn't name a file for a class. `ShelfKt`, a file's
  /// top-level functions, is `Shelf.kt`; `Shelf` is in `Shelf.kt` if there is one, or else in the
  /// first file of its package that mentions it.
  private Optional<Path> kotlinFile(Mutant mutant) { // shard check
    var java = expectedPath(mutant); // shard check
    int slash = java.lastIndexOf('/'); // shard check
    var directory = slash < 0 ? "" : java.substring(0, slash); // shard check
    var name = java.substring(slash + 1, java.length() - ".java".length()); // shard check
    var simple = name.endsWith("Kt") ? name.substring(0, name.length() - 2) : name; // shard check
    var mention = Pattern.compile("\\b" + Pattern.quote(simple) + "\\b"); // shard check
    return sources.stream() // shard check
        .map(source -> source.resolve(directory)) // shard check
        .filter(Files::isDirectory) // shard check
        .flatMap(inPackage -> kotlinFileIn(inPackage, simple, mention).stream()) // shard check
        .findFirst(); // shard check
  } // shard check

  private static Optional<Path> kotlinFileIn(Path directory, String simple, Pattern mention) { // shard check
    var named = directory.resolve(simple + ".kt"); // shard check
    if (Files.isRegularFile(named)) { // shard check
      return Optional.of(named); // shard check
    } // shard check
    try (var files = Files.list(directory)) { // shard check
      return files
          .filter(file -> file.toString().endsWith(".kt")) // shard check
          .sorted() // shard check
          .filter(file -> mentions(file, mention)) // shard check
          .findFirst(); // shard check
    } catch (IOException e) { // shard check
      throw new UncheckedIOException(e); // shard check
    } // shard check
  } // shard check

  private static boolean mentions(Path file, Pattern mention) { // shard check
    try { // shard check
      return mention.matcher(Files.readString(file)).find(); // shard check
    } catch (IOException e) { // shard check
      throw new UncheckedIOException(e); // shard check
    } // shard check
  } // shard check

  /// `com/example/Pricing.java`, for `com/example/Pricing$Tier` too; or the file the mutant's code
  /// was copied in from.
  private static String expectedPath(Mutant mutant) { // shard check
    if (mutant.inlinedFrom().isPresent()) { // shard check
      return mutant.inlinedFrom().get(); // shard check
    } // shard check
    return SourceNames.outerClass(withoutComposableSingletons(mutant.className())) + ".java"; // shard check
  } // shard check

  private static final String SINGLETONS = "ComposableSingletons$"; // shard check

  /// `com/example/FocusAppKt` for `com/example/ComposableSingletons$FocusAppKt`: the Compose
  /// compiler keeps a file's composable lambdas in a class named for the file's.
  static String withoutComposableSingletons(String className) { // shard check
    int simple = className.lastIndexOf('/') + 1; // shard check
    return className.startsWith(SINGLETONS, simple) // shard check
        ? className.substring(0, simple) + className.substring(simple + SINGLETONS.length()) // shard check
        : className; // shard check
  } // shard check

  /// `src/main/java/com/example/Pricing.java`, with `/` between its parts on every platform, so a
  /// card reads the same on Windows; the whole path when it's outside the project.
  private String relative(Path file) { // shard check
    var absolute = real(file); // shard check
    var base = real(root); // shard check
    return absolute.startsWith(base) // shard check
        ? base.relativize(absolute).toString().replace(java.io.File.separatorChar, '/') // shard check
        : absolute.toString(); // shard check
  } // shard check

  /// Links resolved: the build may name a directory through one (macOS's `/var` is `/private/var`)
  /// and the user through the other.
  private static Path real(Path path) { // shard check
    try { // shard check
      return path.toRealPath(); // shard check
    } catch (IOException e) { // shard check
      return path.toAbsolutePath().normalize(); // shard check
    } // shard check
  } // shard check
} // shard check
