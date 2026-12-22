package io.mutastic.report;

import io.mutastic.api.BuiltIn;
import io.mutastic.api.Mutant;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/// A mutant as the user wrote it: its source file and line, and the line as the mutant has it.
public final class SourceView {
  private final Path root;
  private final List<Path> sources;
  private final List<Path> testSources;
  private final Invocation invocation;
  private final Function<String, Optional<String>> classSources;

  /// Whether what it gives of the project's text is shown: [Untrusted#value]d, for a person's or an
  /// agent's reading. Events and report files keep it as it is.
  private final boolean shown;

  /// `root` is the project directory, which locations are relative to.
  public SourceView(Path root, List<Path> sources) {
    this(root, sources, List.of());
  }

  /// With the test sources too, so suggested tests match the class they'd go into.
  public SourceView(Path root, List<Path> sources, List<Path> testSources) {
    this(root, sources, testSources, Invocation.HERE, className -> Optional.empty(), false);
  }

  private SourceView(
      Path root,
      List<Path> sources,
      List<Path> testSources,
      Invocation invocation,
      Function<String, Optional<String>> classSources,
      boolean shown) {
    this.root = root;
    this.sources = List.copyOf(sources);
    this.testSources = List.copyOf(testSources);
    this.invocation = invocation;
    this.classSources = classSources;
    this.shown = shown;
  }

  /// The same, giving the project's text as it's shown to a person or an agent: a file's name and
  /// the advice's words (which quote the code) [Untrusted#escape]d.
  public SourceView shown() {
    return shown
        ? this
        : new SourceView(root, sources, testSources, invocation, classSources, true);
  }

  /// How the person runs mutastic on this run's project, from where they ran it: what the commands
  /// the output offers need, to work as they're copied.
  public SourceView withInvocation(Invocation invocation) {
    return new SourceView(root, sources, testSources, invocation, classSources, shown);
  }

  /// Where each class's source is, under a source root, as its class file names it
  /// (`com/example/tally/Tally.common.kt` for `com/example/tally/Tally_commonKt`), when it's known:
  /// a class's name doesn't always say.
  public SourceView withClassSources(Function<String, Optional<String>> classSources) {
    return new SourceView(root, sources, testSources, invocation, classSources, shown);
  }

  /// How the person runs mutastic on this run's project: every command the output offers is written
  /// by it.
  public Invocation invocation() {
    return invocation;
  }

  /// A test class's source file, relative to the project, if it's in the test sources.
  public Optional<String> testFile(String testClass) {
    return testPath(testClass).map(this::relative);
  }

  /// A test class's file, as Java or Kotlin. Java first, as it's what a test class's name has
  /// always found. A nested class, `PricingTest$Discounts`, is in its outermost class's file.
  private Optional<Path> testPath(String testClass) {
    int dollar = testClass.indexOf('$');
    var outermost = dollar < 0 ? testClass : testClass.substring(0, dollar);
    var relative = outermost.replace('.', '/');
    return java.util.stream.Stream.of(".java", ".kt")
        .flatMap(
            extension -> testSources.stream().map(source -> source.resolve(relative + extension)))
        .filter(Files::isRegularFile)
        .findFirst();
  }

  /// Whether the mutant's source is Kotlin.
  boolean isKotlin(Mutant mutant) {
    return file(mutant).endsWith(".kt");
  }

  /// A test class's source, `com.example.PricingTest`, if it's in the test sources.
  public Optional<String> testSource(String testClass) {
    return testPath(testClass)
        .map(file -> {
          try {
            return Files.readString(file);
          } catch (IOException e) {
            throw new UncheckedIOException(e);
          }
        });
  }

  /// `src/main/java/com/example/Pricing.java`, relative to the project, or the class's own path if
  /// no source directory has it.
  public String file(Mutant mutant) {
    var file = sourceFile(mutant).map(this::relative).orElseGet(() -> namedPath(mutant));
    return shown ? Untrusted.value(file) : file;
  }

  /// The source file itself, for linking to, if it's there.
  public Optional<Path> path(Mutant mutant) {
    return sourceFile(mutant).map(SourceView::real);
  }

  /// The source file's text exactly as on disk, if it's there.
  public Optional<String> text(Mutant mutant) {
    return sourceFile(mutant)
        .map(file -> {
          try {
            return Files.readString(file);
          } catch (IOException e) {
            throw new UncheckedIOException(e);
          }
        });
  }

  /// The source file's lines as written, if it's there.
  public Optional<List<String>> lines(Mutant mutant) {
    return sourceFile(mutant)
        .map(file -> {
          try {
            return Files.readAllLines(file);
          } catch (IOException e) {
            throw new UncheckedIOException(e);
          }
        });
  }

  /// The changed line's text, stripped, if the source is there.
  public Optional<String> line(Mutant mutant) {
    var place = place(mutant);
    return lines(mutant)
        .filter(all -> place.line() >= 1 && place.line() <= all.size())
        .map(all -> all.get(place.line() - 1).strip());
  }

  /// Where a change is: its line, and 1-based columns on it with the end exclusive.
  public record Place(int line, int start, int end) {}

  /// Lines of a source file, `first` to `last`, 1-based and inclusive.
  public record Span(int first, int last) {
    /// Whether any of lines `from` to `to` is one of these.
    public boolean overlaps(int from, int to) {
      return from <= last && to >= first;
    }
  }

  /// The lines a mutant's card points at: from javac's line, where its statement starts, to the
  /// line its place is on, which can be later (`return !over && location < 9` split over three
  /// lines is all javac's first, though the `<` is on the third). For code kotlinc copied in from
  /// an inline function, its lines in the file it was copied from, as the card has them.
  public Span span(Mutant mutant) {
    int placed = place(mutant).line();
    int javac = Math.max(1, mutant.line());
    return new Span(Math.min(javac, placed), Math.max(javac, placed));
  }

  /// The advice for a mutant, its jump read the way the source has it.
  public Advice advice(Mutant mutant) {
    return escaped(advice(mutant, java.util.Map.of()));
  }

  /// The advice with the inputs the covering tests passed, its jump read the way the source has it.
  public Advice advice(io.mutastic.api.MutantResult result) {
    return escaped(NamedNotes.of(advice(result.mutant(), result.inputs()), result));
  }

  /// The advice as this view gives it: its words quote the code (an operand, a name), so where the
  /// text is shown they're escaped as the code is.
  private Advice escaped(Advice advice) {
    return shown ? advice.reworded(Untrusted::escape) : advice;
  }

  private Advice advice(Mutant mutant, java.util.Map<String, List<Long>> seen) {
    if (!isKotlin(mutant)) {
      return bytecodeAdvice(mutant, seen);
    }
    var line = rawLine(mutant);
    var advice =
        mutant.operator() == BuiltIn.REMOVE_CONDITIONAL
            ? KotlinNulls.of(mutant, Inputs.of(mutant, seen), line)
                .orElseGet(() -> bytecodeAdvice(mutant, seen))
            : bytecodeAdvice(mutant, seen);
    return advice.reworded(asKotlinWrites(mutant)).reworded(KotlinNames.on(line));
  }

  /// The mutant with its operands as its statement writes them: a string javac wrote in by the name
  /// the source gives it, `msg.equals(EXIT_CODE)` for `msg.equals("{}")`.
  ///
  /// A jump on a value whose operands javac's code didn't leave (`++seen % 10 != 0`, the count kept
  /// with `dup_x1` before it's stored), the two sides of the statement's one `==` or `!=`, if it
  /// has just one: which way the jump goes is then that test's, `IFNE` jumping when `!=` holds.
  public Mutant written(Mutant mutant) {
    var operands = mutant.operands();
    if (operands.isEmpty() && onValue(mutant)) {
      return equality(mutant).map(found -> withOperands(mutant, found.sides())).orElse(mutant);
    }
    if (operands.stream().noneMatch(operand -> operand.indexOf('"') >= 0)) {
      return mutant;
    }
    return withOperands(mutant, WrittenOperands.of(operands, String.join("\n", statement(mutant))));
  }

  /// The one `==` or `!=` a jump on a value with no operands can be. Not in Kotlin, whose `!=` on
  /// objects is a call whose result the jump tests.
  private Optional<OneEquality> equality(Mutant mutant) {
    return isKotlin(mutant)
        ? Optional.empty()
        : OneEquality.in(String.join("\n", statement(mutant)));
  }

  /// Whether the mutant is of a jump on one value, `IFEQ` or `IFNE`.
  private static boolean onValue(Mutant mutant) {
    return Advice.onJump(mutant.operator())
        && (mutant.original().equals("IFEQ") || mutant.original().equals("IFNE"));
  }

  private static Mutant withOperands(Mutant mutant, List<String> written) {
    return new Mutant(
        mutant.className(),
        mutant.methodName(),
        mutant.descriptor(),
        mutant.ordinal(),
        mutant.line(),
        mutant.operator(),
        mutant.original(),
        mutant.replacement(),
        mutant.skipped(),
        mutant.copies(),
        written,
        mutant.inlinedFrom(),
        mutant.inputs());
  }

  /// `name.isEmpty()` is `length() == 0` to the bytecode, as kotlinc copies it in: the card says
  /// what the line does. And Kotlin's `length` has no brackets.
  private java.util.function.UnaryOperator<String> asKotlinWrites(Mutant mutant) {
    var text = rawLine(mutant);
    var empty = KOTLIN_EMPTY.matcher(text);
    if (empty.find()) {
      var written = empty.group();
      var compared = written.endsWith("isEmpty()") ? "length() == 0" : "length() > 0";
      return words -> words.replace("`" + compared + "`", "`" + written + "`");
    }
    return text.contains(".length") ? words -> words.replace("length()", "length") : words -> words;
  }

  private static final Pattern KOTLIN_EMPTY = Pattern.compile("[\\w.]*\\.is(Not)?Empty\\(\\)");

  private String rawLine(Mutant mutant) {
    var all = lines(mutant).orElse(List.of());
    return mutant.line() >= 1 && mutant.line() <= all.size() ? all.get(mutant.line() - 1) : "";
  }

  /// The advice from the bytecode, its operands as the statement writes them, its jump read from
  /// the mutant as it was found.
  private Advice bytecodeAdvice(Mutant found, java.util.Map<String, List<Long>> seen) {
    var mutant = written(found);
    return switch (mutant.operator()) {
      case BuiltIn.LOGICAL_CONNECTOR ->
          Advice.connector(mutant, Inputs.of(mutant, seen), connective(mutant));
      case BuiltIn.CONSTANT_VALUE ->
          Advice.constant(mutant, Inputs.of(mutant, seen), charactersOn(mutant));
      case BuiltIn.REMOVE_SWITCH_ARM ->
          Advice.switchArm(mutant, Inputs.of(mutant, seen), charactersOn(mutant));
      case BuiltIn.REMOVE_VOID_CALL, BuiltIn.REMOVE_DISCARDED_CALL ->
          Advice.removedCall(mutant, Inputs.of(mutant, seen), String.join("\n", statement(mutant)));
      default -> Advice.of(mutant, seen, asWritten(found));
    };
  }

  /// A number as the line has it: `'a'` for `97`, when the line has that letter in quotes and not
  /// the number. The mutant's own value goes the same way, if it's a character too.
  private java.util.function.UnaryOperator<String> charactersOn(Mutant mutant) {
    var all = lines(mutant).orElse(List.of());
    var text = mutant.line() >= 1 && mutant.line() <= all.size() ? all.get(mutant.line() - 1) : "";
    var today = mutant.replacement().split(" ", 4)[1];
    boolean quoted = isCharacter(today) && text.contains(quoted(today));
    return value -> quoted && isCharacter(value) ? quoted(value) : value;
  }

  /// Whether the number is a character that can be written in quotes as it is.
  private static boolean isCharacter(String value) {
    return value.matches("\\d{2,3}")
        && Integer.parseInt(value) >= ' '
        && Integer.parseInt(value) <= '~';
  }

  private static String quoted(String value) {
    return "'" + (char) Integer.parseInt(value) + "'";
  }

  /// The connector a connector mutant swaps, when its statement has just one `&&` or `||`; its two
  /// sides too, when the connector is on the mutant's line and they can be read off it.
  Optional<Advice.Connective> connective(Mutant mutant) {
    var statement = String.join("\n", statement(mutant));
    int ands = occurrences(statement, "&&");
    int ors = occurrences(statement, "||");
    if (ands + ors != 1) {
      return Optional.empty();
    }
    var connector = ands == 1 ? "&&" : "||";
    // javac's line, not `line(mutant)`, whose place is found from this advice.
    var all = lines(mutant).orElse(List.of());
    var text = mutant.line() >= 1 && mutant.line() <= all.size() ? all.get(mutant.line() - 1) : "";
    int at = text.indexOf(connector);
    if (at < 0) {
      return Optional.of(new Advice.Connective(connector, Optional.empty(), Optional.empty()));
    }
    return Optional.of(
        new Advice.Connective(
            connector, Sides.left(text, at), Sides.right(text, at + connector.length())));
  }

  private static int occurrences(String text, String token) {
    int count = 0;
    for (int at = text.indexOf(token); at >= 0; at = text.indexOf(token, at + token.length())) {
      count++;
    }
    return count;
  }

  /// Whether the mutant's jump tests the condition as written: the statement has the written form
  /// of the jump's test (`a > 0`, from its operands) and not its opposite (`a <= 0`); failing that,
  /// the written operator and not the opposite one anywhere. When it has both or neither, javac's
  /// usual inverted jump. A jump on a boolean goes by its opcode.
  boolean asWritten(Mutant given) {
    var operator = given.operator();
    if (!Advice.onJump(operator)) {
      return false;
    }
    if (given.operands().isEmpty() && onValue(given)) {
      // Which way it goes is the one test's own: `IFNE` holds for a `!=`, whatever's around it.
      return equality(given).map(found -> found.heldBy(given.original())).orElse(false);
    }
    var mutant = written(given);
    var onBoolean = Advice.jumpsWhenTrue(mutant);
    if (onBoolean.isPresent()) {
      return onBoolean.get();
    }
    var inverted = Advice.jump(mutant.original(), mutant.operands(), false);
    var written = Advice.jump(mutant.original(), mutant.operands(), true);
    if (inverted.isEmpty() || written.isEmpty()) {
      return false;
    }
    return inStatement(mutant, written.get(), inverted.get());
  }

  /// Whether the statement has the jump's test as written, `written`, rather than its opposite.
  private boolean inStatement(Mutant mutant, String written, String inverted) {
    var statement = String.join("\n", statement(mutant));
    var operands = mutant.operands();
    if (operands.size() == 2) {
      // The other test can have the opposite operator, `a > 0 || b <= 2`: the whole test says.
      boolean asTest = hasTest(statement, operands, written);
      if (asTest != hasTest(statement, operands, inverted)) {
        return asTest;
      }
    }
    return statement.contains(" " + written + " ") && !statement.contains(" " + inverted + " ");
  }

  /// Whether the statement has `a > 0`, the operands either side of the operator, as whole words.
  private static boolean hasTest(String statement, List<String> operands, String operator) {
    var test = "%s %s %s".formatted(operands.get(0), operator, operands.get(1));
    return Pattern.compile("(?<![\\w$.])" + Pattern.quote(test) + "(?![\\w$(])")
        .matcher(statement)
        .find();
  }

  /// The lines of the statement javac gives the mutant's line to: from that line to the one that
  /// ends it.
  private List<String> statement(Mutant mutant) {
    var all = lines(mutant).orElse(List.of());
    int first = mutant.line();
    if (first < 1 || first > all.size()) {
      return List.of();
    }
    return all.subList(first - 1, statementEnd(all, first));
  }

  /// The line that ends the statement starting on `first`, at most [#STATEMENT_LINES] on.
  private static int statementEnd(List<String> all, int first) {
    int last = first;
    while (last < all.size()
        && last - first < STATEMENT_LINES
        && !endsStatement(all.get(last - 1))) {
      last++;
    }
    return last;
  }

  /// The lines `first` to `last` of a source file, 1-based and inclusive.
  private record Statement(List<String> all, int first, int last) {}

  /// The longest statement searched for the changed operator.
  private static final int STATEMENT_LINES = 12;

  /// Where the mutant's change is in the source.
  ///
  /// javac gives a whole statement the line it starts on, so `return !over && location < 9` split
  /// over three lines is all "line 57", though the `<` is on line 59. So the operator is looked for
  /// on every line of the statement (up to the line that ends it): found exactly once, that's the
  /// place, to the column. Otherwise the place is the statement on javac's line, start to end. For
  /// a removed call it's the method's name; for a returned default, the `return` statement. Columns
  /// 1 to 2 of javac's line when the source isn't there.
  public Place place(Mutant mutant) {
    var all = lines(mutant).orElse(List.of());
    int first = mutant.line();
    if (first < 1 || first > all.size() || all.get(first - 1).isBlank()) {
      return new Place(Math.max(1, first), 1, 2);
    }
    var statement = new Statement(all, first, statementEnd(all, first));
    return token(mutant)
        .flatMap(token -> onlyPlaceOf(token, mutant.operator(), statement))
        .orElseGet(() -> wholeLine(all.get(first - 1), first));
  }

  /// Where the token is in the statement, if it's there exactly once.
  private static Optional<Place> onlyPlaceOf(
      String token, io.mutastic.api.Operator operator, Statement statement) {
    @Nullable Place found = null;
    int count = 0;
    for (int number = statement.first(); number <= statement.last(); number++) {
      var text = statement.all().get(number - 1);
      for (int at = text.indexOf(token); at >= 0; at = text.indexOf(token, at + 1)) {
        count++;
        found =
            operator.onCalls()
                ? new Place(number, at + 1, at + token.length())
                : operator == io.mutastic.api.BuiltIn.RETURN_VALUE
                    ? new Place(number, at + 1, text.stripTrailing().length() + 1)
                    : new Place(number, at + 2, at + token.length()); // inside its spaces
      }
    }
    return count == 1 && found != null ? Optional.of(found) : Optional.empty();
  }

  /// The whole line, from its first non-blank character to its end.
  private static Place wholeLine(String line, int number) {
    int indent = line.length() - line.stripLeading().length();
    return new Place(number, indent + 1, line.stripTrailing().length() + 1);
  }

  /// The source text the change is to: ` >= ` with its spaces, `record(` for a removed call,
  /// `return ` for a returned default.
  private Optional<String> token(Mutant mutant) {
    var advice = advice(mutant);
    return advice
        .before()
        .map(before -> " " + before + " ")
        .or(() ->
            mutant.operator().onCalls()
                ? Optional.of(calledName(mutant.original()) + "(")
                : mutant.operator() == io.mutastic.api.BuiltIn.RETURN_VALUE
                    ? Optional.of("return ")
                    : Optional.empty());
  }

  /// A line that ends a statement or opens or closes a block: the statement can't run past it.
  private static boolean endsStatement(String line) {
    var code = line.contains("//") ? line.substring(0, line.indexOf("//")) : line;
    var end = code.stripTrailing();
    return end.endsWith(";") || end.endsWith("{") || end.endsWith("}");
  }

  /// `record` for `INVOKEVIRTUAL com/example/Audit.record(Ljava/lang/String;)V`. kotlinc adds a
  /// hash to the name of a function taking an inline class (`Text--4IGK_g` for Compose's `Text`),
  /// after a `-` no Java name can have: the source calls it by what comes before.
  static String calledName(String call) {
    var target = call.substring(call.indexOf(' ') + 1, call.indexOf('('));
    var name = target.substring(target.lastIndexOf('.') + 1);
    int mangled = name.indexOf('-');
    return mangled > 0 ? name.substring(0, mangled) : name;
  }

  /// What a card shows of the mutant's change: its statement's lines, as written and as the mutant
  /// has them when the source shows the change exactly, and the change in words.
  public Diff diff(Mutant mutant, Advice advice) {
    var all = lines(mutant).orElse(List.of());
    int line = mutant.line();
    if (line < 1 || line > all.size() || all.get(line - 1).isBlank()) {
      return new Diff(0, List.of(), Optional.empty(), advice.change());
    }
    boolean kotlin = isKotlin(mutant);
    boolean ownLine = mutant.operator() == BuiltIn.REMOVE_SWITCH_ARM;
    int first = ownLine ? line : Statements.start(all, line, kotlin);
    int last = ownLine ? line : Statements.end(all, line, kotlin);
    var before = all.subList(first - 1, last);
    int from = before.subList(0, line - first).stream().mapToInt(text -> text.length() + 1).sum();
    var changed =
        new ChangedSource(String.join("\n", before), from, kotlin)
            .changed(written(mutant), advice)
            .map(text -> Statements.linesOf(text, before))
            .filter(after -> !after.equals(before));
    return new Diff(first, before, changed, advice.change());
  }

  /// The mutant's change as source, when its card can show it: the span it replaces, and what
  /// replaces it.
  public Optional<SourceChange> change(Mutant mutant) {
    return SourceChange.of(diff(mutant, advice(mutant)));
  }

  /// Where the mutant's line is: for code copied in from another file, that file and no other, as
  /// the line is one of its; for a class whose class file names its file, that file and no other,
  /// so a missing source root shows as no file, never as another file of the package that mentions
  /// the class (a `JsonObject` placed in `PathMatcher.kt`).
  private Optional<Path> sourceFile(Mutant mutant) {
    var found =
        sources.stream()
            .map(source -> source.resolve(namedPath(mutant)))
            .filter(Files::isRegularFile)
            .findFirst();
    boolean named =
        mutant.inlinedFrom().isPresent() || classSources.apply(mutant.className()).isPresent();
    return named ? found : found.or(() -> kotlinFile(mutant));
  }

  /// The path its class file names, when it names one; else the one its class's name implies.
  private String namedPath(Mutant mutant) {
    return mutant.inlinedFrom().isPresent()
        ? expectedPath(mutant)
        : classSources.apply(mutant.className()).orElseGet(() -> expectedPath(mutant));
  }

  /// Where kotlinc's class came from: Kotlin doesn't name a file for a class. `ShelfKt`, a file's
  /// top-level functions, is `Shelf.kt`; `Shelf` is in `Shelf.kt` if there is one, or else in the
  /// first file of its package that mentions it.
  private Optional<Path> kotlinFile(Mutant mutant) {
    var java = expectedPath(mutant);
    int slash = java.lastIndexOf('/');
    var directory = slash < 0 ? "" : java.substring(0, slash);
    var name = java.substring(slash + 1, java.length() - ".java".length());
    var simple = name.endsWith("Kt") ? name.substring(0, name.length() - 2) : name;
    var mention = Pattern.compile("\\b" + Pattern.quote(simple) + "\\b");
    return sources.stream()
        .map(source -> source.resolve(directory))
        .filter(Files::isDirectory)
        .flatMap(inPackage -> kotlinFileIn(inPackage, simple, mention).stream())
        .findFirst();
  }

  private static Optional<Path> kotlinFileIn(Path directory, String simple, Pattern mention) {
    var named = directory.resolve(simple + ".kt");
    if (Files.isRegularFile(named)) {
      return Optional.of(named);
    }
    try (var files = Files.list(directory)) {
      return files
          .filter(file -> file.toString().endsWith(".kt"))
          .sorted()
          .filter(file -> mentions(file, mention))
          .findFirst();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static boolean mentions(Path file, Pattern mention) {
    try {
      return mention.matcher(Files.readString(file)).find();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /// `com/example/Pricing.java`, for `com/example/Pricing$Tier` too; or the file the mutant's code
  /// was copied in from.
  private static String expectedPath(Mutant mutant) {
    if (mutant.inlinedFrom().isPresent()) {
      return mutant.inlinedFrom().get();
    }
    return SourceNames.outerClass(withoutComposableSingletons(mutant.className())) + ".java";
  }

  private static final String SINGLETONS = "ComposableSingletons$";

  /// `com/example/FocusAppKt` for `com/example/ComposableSingletons$FocusAppKt`: the Compose
  /// compiler keeps a file's composable lambdas in a class named for the file's.
  static String withoutComposableSingletons(String className) {
    int simple = className.lastIndexOf('/') + 1;
    return className.startsWith(SINGLETONS, simple)
        ? className.substring(0, simple) + className.substring(simple + SINGLETONS.length())
        : className;
  }

  /// `src/main/java/com/example/Pricing.java`, with `/` between its parts on every platform, so a
  /// card reads the same on Windows; the whole path when it's outside the project.
  private String relative(Path file) {
    var absolute = real(file);
    var base = real(root);
    return absolute.startsWith(base)
        ? base.relativize(absolute).toString().replace(java.io.File.separatorChar, '/')
        : absolute.toString();
  }

  /// Links resolved: the build may name a directory through one (macOS's `/var` is `/private/var`)
  /// and the user through the other.
  private static Path real(Path path) {
    try {
      return path.toRealPath();
    } catch (IOException e) {
      return path.toAbsolutePath().normalize();
    }
  }
}
