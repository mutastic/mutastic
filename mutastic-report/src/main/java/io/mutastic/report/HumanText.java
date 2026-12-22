package io.mutastic.report;

import io.mutastic.api.ClassMutator;
import io.mutastic.api.Comparison;
import io.mutastic.api.LikelyFlaky;
import io.mutastic.api.Mutant;
import io.mutastic.api.MutantResult;
import io.mutastic.api.Report;
import io.mutastic.api.Status;
import io.mutastic.api.WatchedTest;
import io.mutastic.output.Glyphs;
import io.mutastic.output.Style;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/// Output for people at a terminal, in four levels of detail: `full` cards, `brief` cards,
/// `concise` lines and `grouped` lines. Each missed mutant reads like a compiler diagnostic about a
/// missing test: the gap, the code with the change marked, the evidence, the test to write. The
/// summary comes last and ends on the score and the verdict, because the most important line
/// belongs where the eye lands when the run ends.
public final class HumanText {
  /// How much each missed mutant says.
  public enum Detail {
    /// Everything: frame, evidence, help, suggested test, commands.
    FULL,
    /// Headline, the changed line, the evidence, and the id.
    BRIEF,
    /// One line each: where, what, and the id.
    CONCISE,
    /// One line each, under its file and method, the method with the most misses first.
    GROUPED
  }

  /// What the run knows beyond the report: when it started, how long reading the build took, the
  /// report files written, and whether it was one mutant asked for by id.
  ///
  /// @param leftOut the tests the run left out, which the summary names, each with its reason
  /// @param build how long the build tool took building what the run needs, of `setup`
  /// @param pages beside the HTML report the run wrote, the folder of a page for each mutant it
  ///   didn't catch, which opens the report on it: what the ids link to
  /// @param slept how long the machine slept during the run, which Duration leaves out, when it's
  ///   worth saying (see [Slept]); else zero
  /// @param writing how long writing `reports` took, which Duration counts: with thousands of tests
  ///   it can take longer than the mutants did
  /// @param hints what to run next, each a `hint:` line where the fixed `Next:` line once was
  ///   (decision 74)
  public record Run(
      LocalTime startedAt,
      Duration setup,
      List<Path> reports,
      boolean oneMutant,
      List<LeftOut> leftOut,
      Duration build,
      Optional<Path> pages,
      Duration slept,
      Duration writing,
      List<Hint> hints) {
    /// Copies `reports`, `leftOut` and `hints`, so a list changed later doesn't change the run.
    public Run {
      reports = List.copyOf(reports);
      leftOut = List.copyOf(leftOut);
      hints = List.copyOf(hints);
    }

    /// A run that says nothing of what to run next.
    public Run(
        LocalTime startedAt,
        Duration setup,
        List<Path> reports,
        boolean oneMutant,
        List<LeftOut> leftOut,
        Duration build,
        Optional<Path> pages,
        Duration slept,
        Duration writing) {
      this(startedAt, setup, reports, oneMutant, leftOut, build, pages, slept, writing, List.of());
    }

    /// The same, saying `hints` of what to run next.
    public Run saying(List<Hint> hints) {
      return new Run(
          startedAt, setup, reports, oneMutant, leftOut, build, pages, slept, writing, hints);
    }

    /// A run whose reports' writing wasn't timed.
    public Run(
        LocalTime startedAt,
        Duration setup,
        List<Path> reports,
        boolean oneMutant,
        List<LeftOut> leftOut,
        Duration build,
        Optional<Path> pages,
        Duration slept) {
      this(startedAt, setup, reports, oneMutant, leftOut, build, pages, slept, Duration.ZERO);
    }

    /// The same, its reports written in `took`.
    public Run writtenIn(Duration took) {
      return new Run(
          startedAt, setup, reports, oneMutant, leftOut, build, pages, slept, took, hints);
    }

    /// A run the machine didn't sleep through.
    public Run(
        LocalTime startedAt,
        Duration setup,
        List<Path> reports,
        boolean oneMutant,
        List<LeftOut> leftOut,
        Duration build,
        Optional<Path> pages) {
      this(startedAt, setup, reports, oneMutant, leftOut, build, pages, Duration.ZERO);
    }

    /// A run with no mutant pages.
    public Run(
        LocalTime startedAt,
        Duration setup,
        List<Path> reports,
        boolean oneMutant,
        List<LeftOut> leftOut,
        Duration build) {
      this(startedAt, setup, reports, oneMutant, leftOut, build, Optional.empty());
    }

    /// A run whose build wasn't timed apart from its setup.
    public Run(
        LocalTime startedAt,
        Duration setup,
        List<Path> reports,
        boolean oneMutant,
        List<LeftOut> leftOut) {
      this(startedAt, setup, reports, oneMutant, leftOut, Duration.ZERO);
    }

    /// A run that left no tests out.
    public Run(LocalTime startedAt, Duration setup, List<Path> reports, boolean oneMutant) {
      this(startedAt, setup, reports, oneMutant, List.of());
    }

    /// A run that left no tests out, and wasn't one mutant asked for by id.
    public Run(LocalTime startedAt, Duration setup, List<Path> reports) {
      this(startedAt, setup, reports, false);
    }
  }

  /// Missed mutants shown as cards; the rest are counted.
  static final int CARDS = 50;

  /// Cards shown for one file, unless `--each-mutant`, as more than a few at a time are left
  /// unread. Seven is Google's number, used differently: its code review surfaces a budget of seven
  /// mutants for each file a change touches, across the change and drawn at random (Petrović et
  /// al., TSE 2021), where this caps each file and ranks what it shows.
  static final int PER_FILE = 7;

  private final SourceView sources;
  private final int threshold;
  private final Style style;
  private final Detail detail;
  private final Vocabulary words;
  private final boolean eachMutant;
  private final Optional<FailOnNew> failOnNew;
  private final OperatorDocs docs;

  /// The lines a run of the mutants on them (`--at`) was asked for, as its count line names them:
  /// `lines 17–20 of Pricing.java`; empty for any other run.
  private final Optional<String> at;

  /// Text with a card for each line's missed mutants, the latest operator docs, and a run passing
  /// on its score.
  public HumanText(
      SourceView sources, int threshold, Style style, Detail detail, Vocabulary words) {
    this(
        sources,
        threshold,
        style,
        detail,
        words,
        false,
        OperatorDocs.LATEST,
        Optional.empty(),
        Optional.empty());
  }

  private HumanText(
      SourceView sources,
      int threshold,
      Style style,
      Detail detail,
      Vocabulary words,
      boolean eachMutant,
      OperatorDocs docs,
      Optional<FailOnNew> failOnNew,
      Optional<String> at) {
    this.sources = sources.shown();
    this.threshold = threshold;
    this.style = style;
    this.detail = detail;
    this.words = words;
    this.eachMutant = eachMutant;
    this.docs = docs;
    this.failOnNew = failOnNew;
    this.at = at;
  }

  /// The same, with a card for every missed mutant, not one for each line's (`--each-mutant`).
  public HumanText eachMutant(boolean each) {
    return new HumanText(sources, threshold, style, detail, words, each, docs, failOnNew, at);
  }

  /// The same, with each change marked under its line linking to its operator in `docs`, when links
  /// are on.
  public HumanText withDocs(OperatorDocs docs) {
    return new HumanText(sources, threshold, style, detail, words, eachMutant, docs, failOnNew, at);
  }

  /// The same, passing a run on its misses the baseline doesn't hold, not on its score
  /// (`--fail-on-new`).
  public HumanText failingOnNew(FailOnNew judged) {
    return new HumanText(
        sources, threshold, style, detail, words, eachMutant, docs, Optional.of(judged), at);
  }

  /// The same, for a run of the mutants on `lines` (`--at`), `lines 17–20 of Pricing.java`: before
  /// each one's fate, a line counts them and what happened to them.
  public HumanText at(String lines) {
    return new HumanText(
        sources, threshold, style, detail, words, eachMutant, docs, failOnNew, Optional.of(lines));
  }

  /// Whether a run passes: on its new misses with `--fail-on-new`, else on its score.
  private boolean passes(Report report) {
    return failOnNew.map(judged -> judged.passes(report)).orElseGet(() -> report.passes(threshold));
  }

  /// The run's text: the missed mutants as `detail` lays them out, then what else the run found,
  /// and last the summary, compared with the last run when `comparison` is there.
  public String render(Report report, Optional<Comparison> comparison, Run run) {
    var out = new StringBuilder();
    var missed =
        grouped(
            report.results().stream().filter(result -> result.status() == Status.MISSED).toList());
    if (!missed.isEmpty()) {
      out.append(heading());
      switch (detail) {
        case GROUPED -> out.append(groupedLines(missed));
        case CONCISE -> missed.forEach(result -> out.append(line(result)).append('\n'));
        default -> out.append(cards(missed));
      }
    }
    notCovered(report, out);
    onlyFailing(report, out);
    if (GhostCards.any(report)) {
      out.append('\n').append(new GhostCards(sources).render(report));
    }
    warnings(report, out);
    summary(report, comparison, run, out);
    // Each id opens the HTML report on its mutant.
    return run.pages()
        .map(pages -> linkIds(out.toString(), pages, ReportFiles.paged(report)))
        .orElseGet(out::toString);
  }

  /// `text` with each id in `ids` linked to its page in `pages`, as a word of its own. A link
  /// already there is left as it is, its address and all.
  private String linkIds(String text, Path pages, java.util.Set<String> ids) {
    var out = new StringBuilder();
    var escapes = LINK_ESCAPE.matcher(text);
    int from = 0;
    while (escapes.find()) {
      out.append(linkIdsIn(text.substring(from, escapes.start()), pages, ids));
      out.append(escapes.group());
      from = escapes.end();
    }
    return out.append(linkIdsIn(text.substring(from), pages, ids)).toString();
  }

  private String linkIdsIn(String text, Path pages, java.util.Set<String> ids) {
    return ID_WORD
        .matcher(text)
        .replaceAll(found ->
            java.util.regex.Matcher.quoteReplacement(
                ids.contains(found.group())
                    ? style.link(pages.resolve(found.group() + ".html"), found.group())
                    : found.group()));
  }

  /// A link's opening or closing sequence, `ESC ] 8 ; ; address ESC \`.
  private static final java.util.regex.Pattern LINK_ESCAPE =
      java.util.regex.Pattern.compile("\u001b]8;;[^\u001b]*\u001b\\\\");

  /// An id, a word of its own.
  private static final java.util.regex.Pattern ID_WORD =
      java.util.regex.Pattern.compile("(?<![0-9A-Za-z])m[0-9a-f]{8}(?![0-9A-Za-z])");

  /// The first [#CARDS] findings as cards under their files, and how many more missed mutants there
  /// are.
  private String cards(List<MutantResult> missed) {
    var out = new StringBuilder();
    int shown = 0;
    int unshown = 0;
    for (var inFile : byFile(Finding.of(missed, eachMutant))) {
      int room = Math.min(eachMutant ? CARDS : PER_FILE, CARDS - shown);
      if (room == 0) {
        unshown += Finding.mutantsIn(inFile);
      } else {
        appendFile(out, inFile, room, missed);
        shown += Math.min(room, inFile.size());
      }
    }
    if (unshown > 0) {
      out.append('\n')
          .append(
              style.dim(
                  " … and %d more %s mutants (--format=concise lists them all)"
                      .formatted(unshown, words.undetected)))
          .append('\n');
    }
    return out.toString();
  }

  /// The findings of each file, files in the order found.
  private List<List<Finding>> byFile(List<Finding> findings) {
    var byFile = new LinkedHashMap<String, List<Finding>>();
    for (Finding finding : findings) {
      byFile
          .computeIfAbsent(sources.file(finding.lead().mutant()), file -> new ArrayList<>())
          .add(finding);
    }
    return List.copyOf(byFile.values());
  }

  /// One file's header and its first `room` cards, and how many more missed mutants it has.
  private void appendFile(
      StringBuilder out, List<Finding> inFile, int room, List<MutantResult> missed) {
    var lead = inFile.getFirst().lead().mutant();
    out.append('\n').append(fileHeader(sources.file(lead), lead, missed)).append('\n');
    inFile.stream()
        .limit(room)
        .forEach(
            finding -> out.append(detail == Detail.BRIEF ? briefCard(finding) : card(finding)));
    if (inFile.size() > room) {
      out.append('\n')
          .append(
              style.dim(
                  "   … and %d more %s mutants in this file (--each-mutant shows every card)"
                      .formatted(
                          Finding.mutantsIn(inFile.subList(room, inFile.size())),
                          words.undetected)))
          .append('\n');
    }
  }

  /// One file's results, as they finish: `✓` and a count when nothing was missed; `❯` with each
  /// miss and each line no test reaches otherwise.
  public String fileFinished(String project, List<MutantResult> results) {
    return fileFinished(
        project,
        results,
        results.stream().map(MutantResult::took).reduce(Duration.ZERO, Duration::plus));
  }

  /// [#fileFinished(String, List)], saying the file took `took`: from its first mutant's start to
  /// its last one's end, where that's known, rather than its mutants' times added up across the
  /// workers.
  public String fileFinished(String project, List<MutantResult> results, Duration took) {
    var missed = results.stream().filter(result -> result.status() == Status.MISSED).toList();
    var uncovered =
        results.stream().filter(result -> result.status() == Status.NOT_COVERED).toList();
    var lines = new ArrayList<String>(List.of(" " + fileHead(project, results, took)));
    missed.forEach(result -> lines.add(missedLine(result)));
    uncoveredByLine(uncovered).forEach((where, count) -> lines.add(uncoveredLine(where, count)));
    return String.join("\n", lines) + "\n";
  }

  /// `✓ project src/…/Pricing.java (12 mutants) 1.2s`: the file, its counts and how long it took.
  private String fileHead(String project, List<MutantResult> results, Duration took) {
    var missed = results.stream().filter(result -> result.status() == Status.MISSED).toList();
    var uncovered =
        results.stream().filter(result -> result.status() == Status.NOT_COVERED).toList();
    var counts =
        new ArrayList<String>(
            List.of(
                style.dim(
                    "%d mutant%s".formatted(results.size(), results.size() == 1 ? "" : "s"))));
    if (!missed.isEmpty()) {
      counts.add(style.red("%d %s".formatted(missed.size(), words.undetected)));
    }
    if (!uncovered.isEmpty()) {
      counts.add(style.amber("%d %s".formatted(uncovered.size(), words.notCovered)));
    }
    return "%s %s %s %s %s"
        .formatted(
            missed.isEmpty() && uncovered.isEmpty()
                ? style.green(Glyphs.PASS)
                : style.red(Glyphs.POINTER),
            style.label(project, Style.CYAN),
            sources.file(results.getFirst().mutant()),
            style.dim("(") + String.join(style.dim(" | "), counts) + style.dim(")"),
            style.dim(HumanText.seconds(took)));
  }

  /// `Pricing.java:17 discount() >= becomes >`: a mutant as progress shows a worker running it, its
  /// change in the words a miss line uses.
  public String running(Mutant mutant) {
    var file = sources.file(mutant);
    return "%s:%d %s %s"
        .formatted(
            file.substring(Math.max(file.lastIndexOf('/'), file.lastIndexOf('\\')) + 1),
            sources.place(mutant).line(),
            style.bold(plain(Advice.method(mutant))),
            code(sources.advice(mutant).change()));
  }

  private String missedLine(MutantResult result) {
    return "   %s %s %s %s"
        .formatted(
            style.red("×"),
            plain(Advice.method(result.mutant())),
            style.dim(":" + sources.place(result.mutant()).line()),
            code(sources.advice(result.mutant()).change()));
  }

  /// `discount() :17` to how many mutants no test reaches there, in the order found.
  private Map<String, Long> uncoveredByLine(List<MutantResult> uncovered) {
    var byLine = new LinkedHashMap<String, Long>();
    uncovered.forEach(result ->
        byLine.merge(
            plain(Advice.method(result.mutant())) + " :" + sources.place(result.mutant()).line(),
            1L,
            Long::sum));
    return byLine;
  }

  private String uncoveredLine(String where, long count) {
    int colon = where.lastIndexOf(" :");
    return "   %s %s %s %s"
        .formatted(
            style.amber(Glyphs.OPEN),
            where.substring(0, colon),
            style.dim(where.substring(colon + 1)),
            style.dim(
                "no test reaches this line" + (count > 1 ? " (%d mutants)".formatted(count) : "")));
  }

  /// ` Missed ──────`
  private String heading() {
    return "\n"
        + style.red(style.bold(" " + words.heading + " "))
        + style.dim(Glyphs.RULE.repeat(60))
        + "\n";
  }

  /// One missed mutant on one line: `✗ path:line headline id`.
  String line(MutantResult result) {
    var mutant = result.mutant();
    return " %s %s %s %s"
        .formatted(
            style.red(Glyphs.FAIL),
            location(mutant),
            code(sources.advice(result).headline()),
            style.dim(mutant.id()));
  }

  /// Under each file, each method with its misses, the method with the most first.
  private String groupedLines(List<MutantResult> missed) {
    var out = new StringBuilder();
    var byFile =
        missed.stream()
            .collect(
                Collectors.groupingBy(
                    result -> sources.file(result.mutant()),
                    LinkedHashMap::new,
                    Collectors.groupingBy(
                        HumanText::methodKey, LinkedHashMap::new, Collectors.toList())));
    byFile.forEach((file, byMethod) -> {
      var path = sources.path(byMethod.values().iterator().next().getFirst().mutant());
      out.append("\n ")
          .append(style.bold(path.map(found -> style.link(found, file)).orElse(file)))
          .append('\n');
      byMethod.values().stream()
          .sorted(
              Comparator.comparingInt((List<MutantResult> inMethod) -> inMethod.size()).reversed())
          .forEach(inMethod -> appendMethodMisses(out, inMethod));
    });
    return out.toString();
  }

  /// A method and its count of misses, then each miss: `line:column ✗ headline id`.
  private void appendMethodMisses(StringBuilder out, List<MutantResult> inMethod) {
    out.append(
        "   %s %s\n"
            .formatted(
                plain(Advice.method(inMethod.getFirst().mutant())),
                style.red("%d %s".formatted(inMethod.size(), words.undetected))));
    for (MutantResult result : inMethod) {
      var place = sources.place(result.mutant());
      out.append(
          "     %s %s %s %s\n"
              .formatted(
                  style.dim("%-7s".formatted(place.line() + ":" + place.start())),
                  style.red(Glyphs.FAIL),
                  code(sources.advice(result).headline()),
                  style.dim(result.mutant().id())));
    }
  }

  /// Missed mutants by file, files in the order found; in each file, methods with the most misses
  /// first (where to start), then in source order.
  static List<MutantResult> grouped(List<MutantResult> missed) {
    var byFile = new LinkedHashMap<String, List<MutantResult>>();
    missed.forEach(result ->
        byFile.computeIfAbsent(outerClass(result.mutant()), file -> new ArrayList<>()).add(result));
    var ordered = new ArrayList<MutantResult>();
    for (var inFile : byFile.values()) {
      var perMethod =
          inFile.stream()
              .collect(Collectors.groupingBy(HumanText::methodKey, Collectors.counting()));
      var firstSeen = new LinkedHashMap<String, Integer>();
      inFile.forEach(result -> firstSeen.putIfAbsent(methodKey(result), firstSeen.size()));
      inFile.stream()
          .sorted(
              Comparator.comparingLong(
                      (MutantResult result) -> -perMethod.getOrDefault(methodKey(result), 0L))
                  .thenComparingInt(result -> firstSeen.getOrDefault(methodKey(result), 0)))
          .forEach(ordered::add);
    }
    return ordered;
  }

  /// `❯ src/…/Pricing.java 2 missed in 1 method`
  private String fileHeader(String file, Mutant mutant, List<MutantResult> missed) {
    var inFile =
        missed.stream()
            .filter(result -> outerClass(result.mutant()).equals(outerClass(mutant)))
            .toList();
    long methods = inFile.stream().map(HumanText::methodKey).distinct().count();
    var linked = sources.path(mutant).map(path -> style.link(path, file)).orElse(file);
    return " %s %s  %s"
        .formatted(
            style.blue(Glyphs.POINTER),
            style.bold(linked),
            style.dim(
                "%d %s in %d method%s"
                    .formatted(inFile.size(), words.undetected, methods, methods == 1 ? "" : "s")));
  }

  /// `src/…/Pricing.java:17`, linked to the file when links are on.
  private String location(Mutant mutant) {
    var text = "%s:%d".formatted(sources.file(mutant), sources.place(mutant).line());
    return sources.path(mutant).map(path -> style.link(path, text)).orElse(text);
  }

  private static String methodKey(MutantResult result) {
    return result.mutant().className()
        + "#"
        + result.mutant().methodName()
        + result.mutant().descriptor();
  }

  /// The class a source file is named for: nested classes share their outer class's file.
  private static String outerClass(Mutant mutant) {
    return SourceNames.outerClass(mutant.className());
  }

  /// A missed mutant in full: the label and the gap, the code with the change marked, the mutant as
  /// a before-and-after, the evidence, the help with a test to add, and the commands to reproduce
  /// it and prove the fix.
  String card(MutantResult result) {
    return card(new Finding(List.of(result)));
  }

  /// A finding in full: its lead mutant's card, with each other mutant on the line as its change,
  /// each distinct test to add, and the commands for them all.
  String card(Finding finding) {
    var result = finding.lead();
    var mutant = result.mutant();
    var advice = sources.advice(result);
    var place = sources.place(mutant);
    int width = String.valueOf(place.line() + 1).length();
    var gutter = " ".repeat(width);
    var lines = new ArrayList<String>();
    lines.add("");
    addHead(lines, advice, gutter, finding);
    lines.addAll(frame(mutant, advice, place, width));
    addBeforeAndAfter(lines, mutant, advice, gutter);
    lines.add(operatorLine(mutant, gutter));
    finding.others().forEach(other -> addOther(lines, other, gutter));
    addNotes(lines, gutter, cardNotes(result, advice));
    addHelp(lines, finding, advice, gutter);
    lines.add("");
    addCommands(lines, finding, gutter, MutantCommand.withAMutant());
    return String.join("\n", lines) + "\n";
  }

  /// `= also ✗ headline · m2e491c40`, then `+ the line` with its change, when it can be shown.
  private void addOther(List<String> lines, MutantResult other, String gutter) {
    var diff = sources.diff(other.mutant(), sources.advice(other));
    lines.add(annotation(gutter, alsoMissed(other)));
    if (diff.shown() && !diff.removed()) {
      diff.shownAfter()
          .forEach(
              line -> lines.add(" %s           %s".formatted(gutter, style.green("+ ") + line)));
    } else {
      lines.add(changeInWords(gutter, diff.removed() ? diff.change() : diff.unshown()));
    }
  }

  /// `= operator mutastic/boundary · its place in the docs`, as text to copy in any terminal; a
  /// plugin's operator has no place there, so only its id.
  private String operatorLine(Mutant mutant, String gutter) {
    var operator = mutant.operator();
    return " %s %s operator  %s"
        .formatted(
            gutter,
            style.dim("="),
            operator.id() + docs.url(operator).map(url -> " · " + url).orElse(""));
  }

  /// `= change the change in words`, for a change the card shows no `+` line for.
  private String changeInWords(String gutter, String words) {
    return " %s %s change  %s".formatted(gutter, style.dim("="), code(words));
  }

  /// One mutant in full whatever became of it, for `explain`: a miss gets its card; anything else a
  /// card that says what happened instead, without help or a test to add.
  public String explained(MutantResult result) {
    if (result.status() == Status.MISSED) {
      return card(result);
    }
    return AgentText.coveredOnlyByFailing(result).isPresent()
        ? onlyFailingCard(result)
        : outcomeCard(result);
  }

  /// The card of a mutant neither missed nor covered only by tests failing without it.
  private String outcomeCard(MutantResult result) {
    var mutant = result.mutant();
    var advice = sources.advice(result);
    var place = sources.place(mutant);
    int width = String.valueOf(place.line() + 1).length();
    var gutter = " ".repeat(width);
    var lines = new ArrayList<String>();
    lines.add("");
    lines.add(" %s %s".formatted(outcomeLabel(result), style.bold(code(outcome(result)))));
    lines.add(" %s %s %s".formatted(gutter, style.dim(Glyphs.CORNER), location(mutant)));
    lines.addAll(frame(mutant, advice, place, width));
    addBeforeAndAfter(lines, mutant, advice, gutter);
    lines.add(operatorLine(mutant, gutter));
    var notes = explainedNotes(result, advice);
    if (!notes.isEmpty()) {
      addNotes(lines, gutter, notes);
    }
    lines.add("");
    // Caught, or not to be caught: done when and ignore don't apply.
    addCommands(lines, new Finding(List.of(result)), gutter, List.of(MutantCommand.REPRODUCE));
    return String.join("\n", lines) + "\n";
  }

  private static List<String> explainedNotes(MutantResult result, Advice advice) {
    var notes = new ArrayList<>(advice.notes());
    if (!result.coveredBy().isEmpty()) {
      notes.add(AgentText.testsRun(result, " "));
    }
    result.falseCatchBy().ifPresent(test -> notes.add(AgentText.falseCatch(test)));
    result.flakyCatchBy().ifPresent(test -> notes.add(AgentText.flakyCatch(test)));
    result.duplicateClassBy().ifPresent(test -> notes.add(AgentText.duplicateClass(test)));
    return notes;
  }

  private String outcomeLabel(MutantResult result) {
    return switch (result.status()) {
      case CAUGHT, TIMED_OUT ->
          style.label(Glyphs.PASS + " " + words.detected.toUpperCase(Locale.ROOT), Style.GREEN);
      case NOT_COVERED -> style.label(Glyphs.OPEN + " NOT COVERED", Style.CYAN);
      case NOT_REACHED -> style.label("NOT REACHED", Style.CYAN);
      default -> style.label("SKIPPED", Style.CYAN);
    };
  }

  private static String outcome(MutantResult result) {
    return switch (result.status()) {
      case CAUGHT ->
          "caught by %s%s%s"
              .formatted(
                  AgentText.catcher(
                      AgentText.shortName(result.caughtBy().orElse("a test")), result),
                  AgentText.evidence(result),
                  result
                      .failureOrigin()
                      .map(origin -> by(origin, result.failure().orElse("")))
                      .orElse(""));
      case TIMED_OUT -> AgentText.timedOut(result) + ", which counts as caught";
      case NOT_COVERED ->
          AgentText.coveredOnlyByFailing(result).orElse("no test reaches this line");
      case NOT_REACHED -> AgentText.NOT_REACHED;
      case SKIPPED -> Untrusted.value(result.mutant().skipped().orElse(""));
      case MISSED -> "missed";
    };
  }

  /// `, by an assertion`, `, by a crash in the code`, or `, by the JVM exiting with status 2`: how
  /// the catcher failed, from where the failure came from and what it was.
  private static String by(String origin, String failure) {
    return switch (origin) {
      case "assertion" -> ", by an assertion";
      case "exit" ->
          ", by the JVM exiting with status " + Untrusted.value(failure.replace("exit: ", ""));
      default -> ", by a crash in the " + origin;
    };
  }

  /// `done when`, `reproduce`, `or ignore`: the commands for one mutant, its outcome styled like
  /// its label, so `passes` doesn't read as part of what to type.
  private void addCommands(
      List<String> lines, Finding finding, String gutter, List<MutantCommand> commands) {
    for (MutantCommand command : commands) {
      var text = command.text(finding, sources.invocation());
      var outcome = command.outcome();
      lines.add(
          command(
              gutter,
              command.label(),
              outcome.isEmpty() || !text.endsWith(outcome)
                  ? text
                  : text.substring(0, text.length() - outcome.length()) + style.dim(outcome)));
    }
  }

  /// `✗ MISSED headline`, then `┌─ src/…/Pricing.java:17`, for the finding's lead; with its id
  /// after the headline when the card has others, as each of theirs follows its own. The label,
  /// then the headline: plain words with its code bold. A bold around it all would be ended by the
  /// first code term's reset, leaving its start bold and the rest plain.
  private void addHead(List<String> lines, Advice advice, String gutter, Finding finding) {
    var mutant = finding.lead().mutant();
    lines.add(
        " %s %s%s"
            .formatted(
                style.label(
                    Glyphs.FAIL + " " + words.undetected.toUpperCase(Locale.ROOT), Style.RED),
                code(advice.headline()),
                finding.mutants().size() > 1 ? style.dim(" · " + mutant.id()) : ""));
    lines.add(" %s %s %s".formatted(gutter, style.dim(Glyphs.CORNER), location(mutant)));
  }

  /// The changed line between the lines either side, the change marked under it; nothing when the
  /// source isn't there.
  private List<String> frame(Mutant mutant, Advice advice, SourceView.Place place, int width) {
    var file = sources.lines(mutant).filter(all -> place.line() >= 1 && place.line() <= all.size());
    if (file.isEmpty()) {
      return List.of();
    }
    var source = file.get();
    var gutter = " ".repeat(width);
    var bar = style.dim(Glyphs.GUTTER);
    var lines = new ArrayList<String>();
    lines.add(" %s %s".formatted(gutter, bar));
    for (int number = Math.max(1, place.line() - 1);
        number <= Math.min(source.size(), place.line() + 1);
        number++) {
      lines.add(
          " %s %s %s"
              .formatted(
                  style.dim(pad(number, width)), bar, Untrusted.value(source.get(number - 1))));
      if (number == place.line()) {
        lines.add(caret(gutter, place, advice, docs.url(mutant.operator())));
      }
    }
    lines.add(" %s %s".formatted(gutter, bar));
    return lines;
  }

  /// `^^ changed to >`, under the change.
  private String caret(String gutter, SourceView.Place place, Advice advice) {
    return caret(gutter, place, advice, Optional.empty());
  }

  /// `^^ changed to >`, under the change, linking to `operatorDocs` when links are on: the
  /// operator's place in the docs, for what it changes and the bug it stands for.
  private String caret(
      String gutter, SourceView.Place place, Advice advice, Optional<String> operatorDocs) {
    var marked = style.red("^".repeat(place.end() - place.start()) + " " + advice.changedTo());
    return " %s %s %s"
        .formatted(
            gutter,
            style.dim(Glyphs.GUTTER),
            " ".repeat(place.start() - 1)
                + operatorDocs.map(url -> style.link(url, marked)).orElse(marked));
  }

  /// `= mutant - the statement` and `+ the statement mutated`, when the source shows the change
  /// exactly; otherwise `= change the change in words`, never words where code goes.
  private void addBeforeAndAfter(List<String> lines, Mutant mutant, Advice advice, String gutter) {
    var diff = sources.diff(mutant, advice);
    if (!diff.shown()) {
      lines.add(changeInWords(gutter, diff.unshown()));
      return;
    }
    var before = diff.shownBefore();
    lines.add(
        " %s %s mutant  %s".formatted(gutter, style.dim("="), style.red("- ") + before.getFirst()));
    before.stream()
        .skip(1)
        .forEach(line -> lines.add(" %s           %s".formatted(gutter, style.red("- ") + line)));
    diff.shownAfter()
        .forEach(line -> lines.add(" %s           %s".formatted(gutter, style.green("+ ") + line)));
  }

  /// The advice's evidence, then which tests cover it and that they still pass.
  private static List<String> cardNotes(MutantResult result, Advice advice) {
    var notes = new ArrayList<>(advice.notes());
    notes.add(
        "%s (%s)".formatted(AgentText.testsRun(result, " "), stillPass(result))
            + result
                .unconfirmed()
                .map(test ->
                    "; %s failed once, then passed: flaky".formatted(AgentText.shortName(test)))
                .orElse(""));
    result.falseCatchBy().ifPresent(test -> notes.add(AgentText.falseCatch(test)));
    result.flakyCatchBy().ifPresent(test -> notes.add(AgentText.flakyCatch(test)));
    result.duplicateClassBy().ifPresent(test -> notes.add(AgentText.duplicateClass(test)));
    return notes;
  }

  /// `= note: the first`, the rest dim under it.
  private void addNotes(List<String> lines, String gutter, List<String> notes) {
    lines.add(annotation(gutter, style.blue(style.bold("note")) + ": " + code(notes.getFirst())));
    notes.stream()
        .skip(1)
        .forEach(note -> lines.add(" " + gutter + "         " + style.dim(code(note))));
  }

  /// ` │ = text`, a line the card adds below the code.
  private String annotation(String gutter, String text) {
    return " %s %s %s".formatted(gutter, style.dim("="), text);
  }

  /// `= help: the fix`, then each test to add. When the card has a test for more than one of its
  /// mutants, each test comes after its own mutant's fix and id, since the lead's fix describes
  /// only the lead's test.
  private void addHelp(List<String> lines, Finding finding, Advice advice, String gutter) {
    var indent = " " + gutter + "         ";
    var each = SuggestedTest.eachMutant(finding, sources);
    if (!SuggestedTest.eachHasItsOwn(each)) {
      lines.add(annotation(gutter, style.green(style.bold("help")) + ": " + code(advice.fix())));
      SuggestedTest.distinct(finding, sources)
          .forEach(test -> addSuggestedTest(lines, test, indent));
      return;
    }
    lines.add(
        annotation(gutter, style.green(style.bold("help")) + ": " + SuggestedTest.eachHelp(each)));
    for (SuggestedTest.ForMutant one : each) {
      lines.add("");
      lines.add(
          indent
              + code(sources.advice(one.result()).fix())
              + style.dim(" · " + one.result().mutant().id()));
      one.test().ifPresent(test -> addTestLines(lines, test, indent));
    }
  }

  private void addSuggestedTest(List<String> lines, SuggestedTest test, String indent) {
    lines.add("");
    addTestLines(lines, test, indent);
  }

  private void addTestLines(List<String> lines, SuggestedTest test, String indent) {
    lines.add(
        indent + style.dim("// in " + Untrusted.value(SourceNames.sourceName(test.testClass()))));
    test.lines().stream()
        .map(Untrusted::value)
        .forEach(line -> lines.add(indent + (line.startsWith("  ") ? style.green(line) : line)));
    lines.add(
        indent
            + style.dim(
                "check today's value is the one you intend: the test pins what the code does now"));
  }

  /// The card cut down: the gap, the changed line, the evidence and the id.
  String briefCard(MutantResult result) {
    return briefCard(new Finding(List.of(result)));
  }

  /// A finding cut down: the lead's gap and changed line, each other mutant's headline, the
  /// evidence and the ids.
  String briefCard(Finding finding) {
    var result = finding.lead();
    var mutant = result.mutant();
    var advice = sources.advice(result);
    var place = sources.place(mutant);
    int width = String.valueOf(place.line()).length();
    var gutter = " ".repeat(width);
    var lines = new ArrayList<String>();
    lines.add("");
    addHead(lines, advice, gutter, finding);
    sources
        .lines(mutant)
        .filter(all -> place.line() >= 1 && place.line() <= all.size())
        .ifPresent(source -> lines.addAll(changedLine(source, place, advice, gutter)));
    var evidence =
        advice.notes().isEmpty() ? List.of(AgentText.testsRun(result, " ")) : advice.notes();
    finding.others().forEach(other -> lines.add(annotation(gutter, alsoMissed(other))));
    addNotes(lines, gutter, evidence);
    lines.add(annotation(gutter, idAndFullCard(finding)));
    return String.join("\n", lines) + "\n";
  }

  /// `also ✗ headline · m2e491c40`
  private String alsoMissed(MutantResult other) {
    return "also    %s %s %s"
        .formatted(
            style.red(Glyphs.FAIL),
            code(sources.advice(other).headline()),
            style.dim("· " + other.mutant().id()));
  }

  /// `id: m855c8e3c · mutastic run … --format=full for the whole card`
  private String idAndFullCard(Finding finding) {
    return style.dim(finding.mutants().size() == 1 ? "id:" : "ids:")
        + " "
        + finding.ids().replace(",", ", ")
        + " "
        + style.dim(
            "· %s --format=full for the whole card"
                .formatted(MutantCommand.REPRODUCE.command(finding.ids(), sources.invocation())));
  }

  /// Just the changed line, the change marked under it.
  private List<String> changedLine(
      List<String> source, SourceView.Place place, Advice advice, String gutter) {
    var bar = style.dim(Glyphs.GUTTER);
    return List.of(
        " %s %s".formatted(gutter, bar),
        " %s %s %s"
            .formatted(
                style.dim(String.valueOf(place.line())),
                bar,
                Untrusted.value(source.get(place.line() - 1))),
        caret(gutter, place, advice),
        " %s %s".formatted(gutter, bar));
  }

  private String command(String gutter, String label, String text) {
    return " %s %s %s".formatted(gutter, style.dim("%-10s".formatted(label)), text);
  }

  private static String stillPass(MutantResult result) {
    int count = result.coveredBy().size();
    if (AgentText.ranEveryTest(result)) {
      return count == 1 ? "it still passes" : "all %d still pass".formatted(count);
    }
    return count == 1
        ? "its 1 covering test still passes"
        : "all %d covering tests still pass".formatted(count);
  }

  private void notCovered(Report report, StringBuilder out) {
    var byLine = notCoveredByLine(report);
    if (byLine.isEmpty()) {
      return;
    }
    out.append('\n')
        .append(style.amber(style.bold(" " + capitalise(words.notCovered) + " ")))
        .append(
            style.dim(
                "(no test reaches these lines%s)".formatted(AgentText.onlyLeftOutReaching(report))))
        .append('\n');
    appendNotCoveredLines(out, report, byLine);
    SuggestedTest.startingPoints(unreached(report), sources, 1)
        .forEach(assertion ->
            out.append("     %s %s\n".formatted(style.dim("try:"), style.green(assertion))));
  }

  /// ` Not covered (only tests that fail without the mutant reach these)`, then a card for each
  /// mutant only such tests reached (decision 80); nothing when there's none.
  private void onlyFailing(Report report, StringBuilder out) {
    var carded =
        report.results().stream()
            .filter(result -> AgentText.coveredOnlyByFailing(result).isPresent())
            .toList();
    if (carded.isEmpty()) {
      return;
    }
    out.append('\n')
        .append(style.amber(style.bold(" " + capitalise(words.notCovered) + " ")))
        .append(style.dim("(only tests that fail without the mutant reach these)"))
        .append('\n');
    carded.forEach(result -> out.append(onlyFailingCard(result)));
  }

  /// The card of a mutant only tests failing without the mutant reached: what happened, and what to
  /// do, in place of a test to add.
  private String onlyFailingCard(MutantResult result) {
    var mutant = result.mutant();
    var advice = sources.advice(result);
    var place = sources.place(mutant);
    int width = String.valueOf(place.line() + 1).length();
    var gutter = " ".repeat(width);
    var lines = new ArrayList<String>();
    lines.add("");
    lines.add(
        " %s %s%s"
            .formatted(
                outcomeLabel(result),
                style.bold(AgentText.ONLY_FAILING),
                style.dim(" · " + mutant.id())));
    lines.add(" %s %s %s".formatted(gutter, style.dim(Glyphs.CORNER), location(mutant)));
    lines.addAll(frame(mutant, advice, place, width));
    addBeforeAndAfter(lines, mutant, advice, gutter);
    lines.add(operatorLine(mutant, gutter));
    addOnlyFailingHelp(lines, result.coveredOnlyBy(), gutter);
    lines.add("");
    addCommands(lines, new Finding(List.of(result)), gutter, List.of(MutantCommand.REPRODUCE));
    return String.join("\n", lines) + "\n";
  }

  /// `= note:` what happened, and `= help:` what to do, for a mutant only `tests` reached.
  private void addOnlyFailingHelp(List<String> lines, List<String> tests, String gutter) {
    addNotes(lines, gutter, List.of(AgentText.failsEvenWithout(tests)));
    lines.add(
        annotation(
            gutter,
            style.green(style.bold("help")) + ": " + code(AgentText.passOnTheirOwn(tests, false))));
  }

  /// The first [#CARDS] places no test reaches, and how many more there are; under a place in a
  /// `main`, what to do about it.
  private void appendNotCoveredLines(
      StringBuilder out, Report report, Map<String, List<Mutant>> byLine) {
    byLine.entrySet().stream()
        .limit(CARDS)
        .forEach(entry -> {
          out.append(notCoveredLine(entry.getKey(), entry.getValue().size()));
          AgentText.onlyLeftOut(report, entry.getValue())
              .ifPresent(only -> out.append("     %s\n".formatted(style.dim(only))));
          OnlyFromMain.advice(entry.getValue(), sources)
              .ifPresent(advice -> out.append("     %s\n".formatted(code(advice))));
        });
    if (byLine.size() > CARDS) {
      out.append(
          style.dim(
              "   … and %d more %s\n"
                  .formatted(byLine.size() - CARDS, eachMutant ? "lines" : "methods")));
    }
  }

  private String notCoveredLine(String where, long count) {
    return "   %s %s %s\n"
        .formatted(
            style.amber(Glyphs.OPEN),
            where,
            style.dim("(%d mutant%s)".formatted(count, count == 1 ? "" : "s")));
  }

  /// `src/…/Pricing.java:17 discount()` to the mutants no test reaches there, in report order: one
  /// entry per method, at its first such line, or with `--each-mutant` one per line.
  private Map<String, List<Mutant>> notCoveredByLine(Report report) {
    return NotCovered.grouped(
        unreached(report), sources, eachMutant, mutant -> plain(Advice.method(mutant)));
  }

  /// The mutants no test reaches: not covered, and not only by tests that fail without the mutant,
  /// which have cards of their own (decision 80).
  private static List<MutantResult> unreached(Report report) {
    return report.results().stream()
        .filter(result -> result.status() == Status.NOT_COVERED)
        .filter(result -> AgentText.coveredOnlyByFailing(result).isEmpty())
        .toList();
  }

  private void warnings(Report report, StringBuilder out) {
    var lines = new ArrayList<String>();
    report.flaky().forEach(test -> lines.add(flakyWarning(test, report.whyFlaky(test))));
    lines.addAll(likelyFlakyWarnings(report));
    Suspects.unrelatedCatches(report).forEach(note -> lines.add(unrelatedCatchesNote(note)));
    if (!report.staleIgnores().isEmpty()) {
      lines.add(staleIgnoresWarning(report));
    }
    report.unmatched().forEach(none -> lines.add(unmatchedWarning(none, report)));
    if (NoneReached.in(report)) {
      lines.add(" %s %s".formatted(style.amber("!"), NoneReached.text(report)));
    }
    RepeatedIgnores.in(report)
        .forEach(repeated ->
            lines.add(
                " %s %s".formatted(style.blue("note:"), code(RepeatedIgnores.text(repeated)))));
    if (!lines.isEmpty()) {
      out.append('\n');
      lines.forEach(line -> out.append(line).append('\n'));
    }
  }

  /// A test the run was told to leave out that named none of its tests (decision 28).
  private String unmatchedWarning(io.mutastic.api.UnmatchedExclusion none, Report report) {
    return " %s %s"
        .formatted(style.amber("! left out nothing:"), AgentText.unmatched(none, report));
  }

  /// A line for each reason a test was named likely flaky, the strongest first, then one for each
  /// test watched since an earlier run named it.
  private List<String> likelyFlakyWarnings(Report report) {
    var lines = new ArrayList<String>();
    for (var named : report.likelyFlaky()) {
      if (!named.mutants(LikelyFlaky.CHANGED).isEmpty()) {
        lines.add(changedBetweenRunsWarning(named));
      }
      if (!named.mutants(LikelyFlaky.NOT_REPEATED).isEmpty()) {
        lines.add(unconfirmedWarning(named));
      }
    }
    for (var named : report.orderDependent()) {
      lines.add(
          " %s %s"
              .formatted(style.amber("! order-dependent:"), AgentText.orderDependentLine(named)));
    }
    for (var named : report.leftFiles()) {
      lines.add(" %s %s".formatted(style.amber("! left files:"), AgentText.leftFilesLine(named)));
    }
    report.watched().forEach(watched -> lines.add(watchedWarning(watched)));
    return lines;
  }

  private String staleIgnoresWarning(Report report) {
    var ids = report.staleIgnores().stream().map(io.mutastic.api.Ignore::id).toList();
    return " %s %s: %s code changed or is gone, so %s mutant%s ran; remove with `%s`"
        .formatted(
            style.amber(
                ids.size() == 1 ? "! an ignore no longer holds:" : "! ignores no longer hold:"),
            Untrusted.values(ids),
            ids.size() == 1 ? "its" : "their",
            ids.size() == 1 ? "its" : "their",
            ids.size() == 1 ? "" : "s",
            sources.invocation().command(PRUNE));
  }

  /// `ignore --prune`: what removes the ignores that no longer hold.
  static final List<String> PRUNE = List.of("ignore", "--prune");

  private String flakyWarning(String test, Optional<io.mutastic.api.FlakyTest> why) {
    if (why.filter(io.mutastic.api.FlakyTest::failsAlone).isPresent()) {
      return (" %s %s passes among the others but fails on its own, with no mutant in (run again"
              + " after the mutants, it failed%s); its catches don't count, the mutants it reached"
              + " ran again without it, and the run can't pass until it passes on its own")
          .formatted(
              style.red("! flaky:"),
              AgentText.shortName(test),
              why.get().failedWith().map(failed -> " with " + Untrusted.value(failed)).orElse(""));
    }
    return " %s %s failed, then passed when run again; left out of this run%s%s"
        .formatted(
            style.amber("! flaky:"),
            AgentText.whatFailed(test),
            test.contains("#") ? "" : " with every test in it",
            flakyReason(why));
  }

  /// `; it failed with HttpTimeoutException, from outside the code`, or what it reaches that
  /// changes from run to run.
  private static String flakyReason(Optional<io.mutastic.api.FlakyTest> why) {
    if (why.isEmpty()) {
      return "";
    }
    if (!why.get().reachesInTest().isEmpty()) {
      return "; its own code reaches %s".formatted(Untrusted.values(why.get().reachesInTest()));
    }
    var outside = why.get().outsideCause();
    if (why.get().failedOutside() && outside.isPresent()) {
      return "; it failed with %s, from outside the code".formatted(Untrusted.value(outside.get()));
    }
    return why.get().reaches().isEmpty()
        ? ""
        : "; it reaches %s".formatted(Untrusted.values(why.get().reaches()));
  }

  private String changedBetweenRunsWarning(LikelyFlaky named) {
    return " %s %s; with the code unchanged, whether it catches %s changed since the last run. %s"
        .formatted(
            style.amber("! likely flaky:"),
            AgentText.shortName(named.test()),
            Untrusted.values(named.mutants(LikelyFlaky.CHANGED)),
            AgentText.noneCount(named));
  }

  private String unconfirmedWarning(LikelyFlaky named) {
    var unconfirmed = named.mutants(LikelyFlaky.NOT_REPEATED);
    return " %s %s; its %s of %s didn't repeat when run again. %s"
        .formatted(
            style.amber("! likely flaky:"),
            AgentText.shortName(named.test()),
            unconfirmed.size() == 1 ? "catch" : "catches",
            Untrusted.values(unconfirmed),
            AgentText.noneCount(named));
  }

  private String watchedWarning(WatchedTest watched) {
    return " %s %s".formatted(style.amber("! watched:"), AgentText.watchedLine(watched));
  }

  private String unrelatedCatchesNote(Suspects.UnrelatedCatches note) {
    return " %s %s caught %d mutants in %d different methods, each with %s thrown in the test itself"
        .formatted(
            style.dim("note:"),
            AgentText.shortName(note.test()),
            note.mutants().size(),
            note.methods(),
            Untrusted.value(note.failure().substring(note.failure().lastIndexOf('.') + 1)));
  }

  /// What to run next, under the misses it's about; the rows; and last the score with its verdict,
  /// the line the cursor lands under. A run of mutants asked for by id ends on each one's fate.
  private void summary(Report report, Optional<Comparison> comparison, Run run, StringBuilder out) {
    if (!run.hints().isEmpty()) {
      out.append('\n');
      run.hints()
          .forEach(
              hint -> out.append(style.dim(hint.humanLine(sources.invocation()))).append('\n'));
    }
    appendRows(out, rows(report, comparison, run));
    if (run.oneMutant()) {
      out.append('\n');
      at.ifPresent(lines -> out.append(" %s: %s\n".formatted(lines, counted(report))));
      out.append(report.results().isEmpty() ? " " + verdict(report) + "\n" : fates(report));
    }
  }

  /// `4 mutants, 3 caught, 1 missed`: how many there are, then how many had each fate, the fates
  /// none had left out.
  private String counted(Report report) {
    int all = report.results().size();
    var counts = new ArrayList<>(List.of(all + (all == 1 ? " mutant" : " mutants")));
    var fates = new LinkedHashMap<String, Long>();
    fates.put(words.detected, report.count(Status.CAUGHT) + report.count(Status.TIMED_OUT));
    fates.put(words.undetected, report.count(Status.MISSED));
    fates.put(words.notCovered, report.count(Status.NOT_COVERED));
    fates.put("not reached", report.count(Status.NOT_REACHED));
    fates.put("skipped", report.count(Status.SKIPPED));
    fates.forEach((fate, count) -> {
      if (count > 0) {
        counts.add(count + " " + fate);
      }
    });
    return String.join(", ", counts);
  }

  /// Why a run ran no test, as the Rust edition says it.
  private static final String NOTHING_TO_RUN = "no mutant to run";

  /// The summary's rows, label to value, in the order shown.
  private Map<String, String> rows(Report report, Optional<Comparison> comparison, Run run) {
    var rows = new LinkedHashMap<String, String>();
    rows.put("Classes", classesRow(report));
    rows.put("Mutants", mutantsRow(report));
    putWhenThere(rows, report);
    if (report.testsRan()) {
      rows.put("Test runs", testRunsRow(report));
    }
    rows.put("Start at", run.startedAt().format(DateTimeFormatter.ofPattern("HH:mm:ss")));
    rows.put("Duration", durationRow(report, run));
    rows.put("Tests", testsRow(report));
    if (!run.reports().isEmpty()) {
      rows.put("Reports", String.join(style.dim(" · "), reports(run)));
    }
    var leftOut = leftOutRow(run.leftOut(), report);
    if (!leftOut.isEmpty()) {
      rows.put("Left out", leftOut);
    }
    if (!run.oneMutant()) { // one mutant has a fate, not a score
      rows.put("Score", scoreRow(report, comparison) + testsLeftOut(report, run));
    }
    return rows;
  }

  /// Each test left out on a line of its own: one from `mutastic.yaml` with its reason, as a test
  /// left out may be a broken one hidden, and one given for this run marked so. Then the code the
  /// run found and didn't mutate (decision 82).
  private String leftOutRow(List<LeftOut> leftOut, Report report) {
    var tests =
        leftOut.stream()
            .map(test ->
                test.reason()
                    .map(reason -> Untrusted.value(test.test()) + ": " + Untrusted.value(reason))
                    .orElse(Untrusted.value(test.test()) + style.dim(" (--exclude-tests)")));
    var code = NotMutated.constants(report.folded()).map(style::dim).stream();
    return Stream.concat(tests, code).collect(Collectors.joining("\n"));
  }

  /// ` · 2 tests left out`, after a score over fewer tests than the build runs: their mutants can
  /// only count as not covered, so it can only be lower, and it's said where it's read. A name that
  /// left out nothing isn't counted: its line says so.
  private String testsLeftOut(Report report, Run run) {
    int count = run.leftOut().size() - report.unmatched().size();
    return count == 0 || report.score().isEmpty()
        ? ""
        : style.dim("  · %s left out".formatted(count(count, "test")));
  }

  /// Each report file as typed from where mutastic ran, linked to the file itself: a terminal
  /// guessing a link from the text alone opened `/build/mutastic/mutation.html`. A path is the
  /// project's text, so what can't be seen in it is escaped; never cut, as it's a file to open.
  private List<String> reports(Run run) {
    return run.reports().stream()
        .map(file -> style.link(file, Untrusted.escape(Here.shown(file))))
        .toList();
  }

  /// The rows only some runs have: the change it was scoped to, an audit, where the misses are,
  /// flaky tests.
  private void putWhenThere(Map<String, String> rows, Report report) {
    report
        .scope()
        .ifPresent(scope ->
            rows.put(
                "Changed",
                "%s in %s since %s"
                    .formatted(
                        count(scope.lineCount(), "line"),
                        count(scope.files(), "file"),
                        scope.since())));
    putRunsAnyway(rows, report);
    var worst = worstMethods(report);
    if (!worst.isEmpty()) {
      rows.put("Worst at", worst);
    }
    if (!report.flaky().isEmpty()) {
      rows.put("Flaky", flakyRow(report));
    }
  }

  /// What a run ran beyond its mutants: an audit of the arid filters, and ghosts.
  private static void putRunsAnyway(Map<String, String> rows, Report report) {
    var audit = AridAudit.of(report);
    if (audit.happened()) {
      var rules = audit.rules();
      rows.put(
          "Arid audit",
          rules.isEmpty()
              ? audit.summary()
              : audit.summary()
                  + "\na test checks what they do: to run them, add to mutastic.yaml\n  "
                  + String.join("\n  ", rules));
    }
    if (GhostCards.lookedFor(report)) {
      rows.put("Ghosts", GhostCards.summary(report));
    }
  }

  /// `1 line`, `8 lines`.
  private static String count(int number, String noun) {
    return number + " " + noun + (number == 1 ? "" : "s");
  }

  /// Each row, its label right-aligned to the longest.
  private void appendRows(StringBuilder out, Map<String, String> rows) {
    int width = rows.keySet().stream().mapToInt(String::length).max().orElse(0);
    out.append('\n');
    // A value's later lines sit under its first, in the values' column.
    var under = "\n" + " ".repeat(width + 3);
    rows.forEach((label, value) ->
        out.append(
            " %s  %s\n"
                .formatted(
                    style.dim(" ".repeat(width - label.length()) + label),
                    value.replace("\n", under))));
  }

  private String classesRow(Report report) {
    var files = filesByOutcome(report);
    return String.join(
            style.dim(" | "),
            Stream.of(
                    style.green(style.bold(files[0] + " clean")),
                    files[1] == 0
                        ? null
                        : style.red(style.bold(files[1] + " " + words.classesWith)))
                .filter(java.util.Objects::nonNull)
                .toList())
        // The total only where both counts are shown: with one, it would say that count again.
        + (files[0] > 0 && files[1] > 0 ? style.dim(" (" + (files[0] + files[1]) + ")") : "");
  }

  private String mutantsRow(Report report) {
    long caught = report.count(Status.CAUGHT);
    long missed = report.count(Status.MISSED);
    long timedOut = report.count(Status.TIMED_OUT);
    long notCovered = report.count(Status.NOT_COVERED);
    return String.join(
            style.dim(" · "),
            Stream.of(
                    style.green(Glyphs.PASS + " " + style.bold(caught + " " + words.detected)),
                    missed == 0
                        ? null
                        : style.red(
                            Glyphs.FAIL + " " + style.bold(missed + " " + words.undetected)),
                    timedOut == 0
                        ? null
                        : style.amber(Glyphs.TIMER + " " + timedOut + " timed out"),
                    notCovered == 0
                        ? null
                        : style.amber(Glyphs.OPEN + " " + notCovered + " " + words.notCovered),
                    notReached(report),
                    report.count(Status.SKIPPED) == 0 ? null : style.dim(skippedByKind(report)))
                .filter(java.util.Objects::nonNull)
                .toList())
        + style.dim(" (" + report.results().size() + ")");
  }

  /// `3 not reached`, or nothing when none was (decision 71).
  private @Nullable String notReached(Report report) {
    long count = report.count(Status.NOT_REACHED);
    return count == 0 ? null : style.amber(count + " not reached");
  }

  /// The test runs made, and how many there would have been running every test on every mutant.
  private String testRunsRow(Report report) {
    long runs = report.results().stream().mapToLong(MutantResult::testsRun).sum();
    long ran =
        report.results().stream()
            .filter(result ->
                result.status() != Status.SKIPPED && result.status() != Status.NOT_COVERED)
            .count();
    return runs + style.dim(" (%d without coverage selection)".formatted(ran * report.tests()));
  }

  /// The run's time and its phases; and under them, when the machine slept for long enough during
  /// the run, how long: the time awake leaves it out, and the clock doesn't.
  private String durationRow(Report report, Run run) {
    var row =
        "%s %s"
            .formatted(
                seconds(run.setup().plus(report.took()).plus(run.writing())),
                style.dim("(" + String.join(", ", phases(report, run)) + ")"));
    return run.slept().isZero() ? row : row + "\n" + Slept.line(run.slept());
  }

  /// The run's time by phase, `setup 3.5s, build 9m41s, coverage 7m23s, mutants 34m12s, checking
  /// 51.0s, reports 1.2s`: the build and the checking after the mutants where they were timed, and
  /// the reports where any were written.
  private static List<String> phases(Report report, Run run) {
    var phases = runPhases(report, run);
    if (!run.reports().isEmpty()) {
      phases.add("reports " + seconds(run.writing()));
    }
    return phases;
  }

  /// The phases up to the reports.
  private static List<String> runPhases(Report report, Run run) {
    var phases = new ArrayList<String>();
    phases.add("setup " + seconds(run.setup().minus(run.build())));
    if (!run.build().isZero()) {
      phases.add("build " + seconds(run.build()));
    }
    if (!report.testsRan()) {
      return phases;
    }
    phases.add("coverage " + seconds(report.coverage()));
    phases.add(
        "mutants " + seconds(report.took().minus(report.coverage()).minus(report.checking())));
    if (!report.checking().isZero()) {
      phases.add("checking " + seconds(report.checking()));
    }
    return phases;
  }

  private static String flakyRow(Report report) {
    return "%d test%s left out"
        .formatted(report.flaky().size(), report.flaky().size() == 1 ? "" : "s");
  }

  private String testsRow(Report report) {
    if (!report.testsRan()) {
      return "none ran: " + NOTHING_TO_RUN;
    }
    if (report.tests() == 0) {
      return "none found (mutastic runs JUnit Platform tests)";
    }
    return "%d on JDK %d · %d worker%s%s"
        .formatted(
            report.tests(),
            report.jdk(),
            report.workers(),
            report.workers() == 1 ? "" : "s",
            report.replaced() == 0
                ? ""
                : style.dim(" (%d replaced after a timeout)".formatted(report.replaced())));
  }

  /// `90.9% [PASS] 1 missed, above the threshold of 80. = vs last run (same code)`: the score, its
  /// verdict, how it moved, and what it is where tests reach.
  private String scoreRow(Report report, Optional<Comparison> comparison) {
    if (report.score().isEmpty()) {
      return style.bold("none") + "  " + verdict(report);
    }
    var score = "%.1f%%".formatted(report.score().getAsDouble());
    return (passes(report) ? style.green(style.bold(score)) : style.red(style.bold(score)))
        + "  "
        + verdict(report)
        + delta(report, comparison)
        + coveredScore(report);
  }

  /// ` · 74.1% where tests reach`, when some code is out of their reach: the score of what they
  /// run.
  private String coveredScore(Report report) {
    var covered = report.coveredScore();
    return report.count(Status.NOT_COVERED) == 0 || covered.isEmpty()
        ? ""
        : style.dim("  · %.1f%% where tests reach".formatted(covered.getAsDouble()));
  }

  /// PASS or FAIL, and why: on the score, or with `--fail-on-new` on the new misses.
  private String verdict(Report report) {
    if (report.score().isEmpty()) {
      return passed(style.dim("Nothing to measure: no mutants to score."));
    }
    if (!report.failingAlone().isEmpty()) {
      return failedAlone();
    }
    if (failOnNew.isPresent()) {
      return onNewMisses(report, failOnNew.get());
    }
    return onScore(report, report.count(Status.MISSED));
  }

  /// PASS when the score reaches the threshold, else FAIL with why. Every mutant was caught only
  /// when none was missed and none is out of the tests' reach: a mutant no test reaches wasn't
  /// caught either, so a pass with some says how many.
  private String onScore(Report report, long missed) {
    long notCovered = report.count(Status.NOT_COVERED);
    if (report.passes(threshold)) {
      var counted =
          notCovered == 0
              ? "%d %s".formatted(missed, words.undetected)
              : "%d %s, %d %s".formatted(missed, words.undetected, notCovered, words.notCovered);
      return passed(
          style.green(
              missed == 0 && notCovered == 0
                  ? words.allDetected
                  : threshold <= 0
                      // A threshold of 0 passes every run, set or not: there's nothing to reach.
                      ? "%s, with no threshold to reach.".formatted(counted)
                      : "%s, above the threshold of %d.".formatted(counted, threshold)));
    }
    return failed(
        "Below the threshold of %d: %d %s, %d %s."
            .formatted(
                threshold,
                missed,
                words.undetected,
                report.count(Status.NOT_COVERED),
                words.notCovered));
  }

  /// With `--fail-on-new`: PASS while every mutant no test catches is in the baseline, else FAIL
  /// with the new ones by id. Either ends with those that timed out in the baseline and are missed
  /// now, which don't fail it (decision 85).
  private String onNewMisses(Report report, FailOnNew judged) {
    var added = judged.newMisses(report);
    int known = judged.inBaseline(report);
    var below = judged.belowFloor(report);
    var timeouts = judged.timeoutsSaid(report);
    if (added.isEmpty() && !below) {
      return passed(style.green("No new misses: %d in the baseline%s.".formatted(known, timeouts)));
    }
    var why = new ArrayList<String>();
    if (!added.isEmpty()) {
      why.add(
          "%d new %s, not in the baseline (%d in it): %s"
              .formatted(
                  added.size(),
                  added.size() == 1 ? "miss" : "misses",
                  known,
                  String.join(", ", added)));
    }
    if (below) {
      why.add(judged.belowFloorSaid(report));
    }
    var said = String.join("; ", why);
    return failed(Character.toUpperCase(said.charAt(0)) + said.substring(1) + timeouts + ".");
  }

  /// Each mutant's fate, one a line, when they were asked for by id.
  private String fates(Report report) {
    return report.results().stream()
        .map(result -> " %s\n".formatted(fate(report, result)))
        .collect(Collectors.joining());
  }

  /// FAIL, whatever the score: a test that caught mutants fails on its own.
  private String failedAlone() {
    return failed(
        "A test that caught mutants fails on its own, with no mutant in, so its catches"
            + " don't count: see the flaky tests above.");
  }

  /// `[PASS]` and why, already styled.
  private String passed(String why) {
    return style.label("PASS", Style.GREEN) + " " + why;
  }

  /// `[FAIL]` and why, in red.
  private String failed(String why) {
    return style.label("FAIL", Style.RED) + " " + style.red(why);
  }

  /// `[MISSED] m855c8e3c is still missed`: one mutant's verdict, for a run that asked for it.
  private String fate(Report report, MutantResult result) {
    var id = result.mutant().id();
    return switch (result.status()) {
      case CAUGHT ->
          detectedFate(
              "%s is %s by %s%s"
                  .formatted(
                      id,
                      words.detected,
                      AgentText.catcher(
                          AgentText.shortName(result.caughtBy().orElse("a test")), result),
                      AgentText.evidence(result)));
      case TIMED_OUT ->
          detectedFate("%s is %s: %s".formatted(id, words.detected, AgentText.timedOut(result)));
      case MISSED -> missedFate(id);
      case NOT_COVERED -> notCoveredFate(report, result);
      case NOT_REACHED -> notReachedFate(id);
      case SKIPPED ->
          style.label("SKIPPED", Style.CYAN)
              + " "
              + "%s is skipped: %s"
                  .formatted(id, Untrusted.value(result.mutant().skipped().orElse("")));
    };
  }

  /// `m855c8e3c: no test reaches its line`, or which likely flaky test alone did.
  private String notCoveredFate(Report report, MutantResult result) {
    var why = AgentText.onlyLeftOut(report, result).orElse("no test reaches its line");
    return redFate(words.notCovered, "%s: %s".formatted(result.mutant().id(), why));
  }

  /// `[NOT REACHED] m855c8e3c isn't reached: …`: its tests passed without running it.
  private String notReachedFate(String id) {
    return style.label("NOT REACHED", Style.CYAN)
        + " "
        + id
        + " isn't reached: "
        + AgentText.NOT_REACHED;
  }

  /// `m855c8e3c is still missed · done when mutastic verify m855c8e3c passes`.
  private String missedFate(String id) {
    var doneWhen = MutantCommand.DONE_WHEN.text(id, sources.invocation());
    return redFate(
        words.undetected,
        "%s is still %s · done when %s".formatted(id, words.undetected, doneWhen));
  }

  private String detectedFate(String text) {
    return style.label(words.detected.toUpperCase(Locale.ROOT), Style.GREEN)
        + " "
        + style.green(text);
  }

  private String redFate(String label, String text) {
    return style.label(label.toUpperCase(Locale.ROOT), Style.RED) + " " + style.red(text);
  }

  /// {clean, with misses}: source files with mutants, by whether any was missed or not covered.
  private static long[] filesByOutcome(Report report) {
    var byFile =
        report.results().stream()
            .collect(
                Collectors.groupingBy(
                    result -> outerClass(result.mutant()),
                    Collectors.mapping(MutantResult::status, Collectors.toSet())));
    long withMisses =
        byFile.values().stream()
            .filter(statuses ->
                statuses.contains(Status.MISSED) || statuses.contains(Status.NOT_COVERED))
            .count();
    return new long[] {byFile.size() - withMisses, withMisses};
  }

  /// `2 skipped (1 equivalent, 1 ignored as unreachable)`: the kind is each reason's first word,
  /// and an ignore's the sort it was given.
  private static String skippedByKind(Report report) {
    var byKind = new TreeMap<String, Long>();
    report.results().stream()
        .filter(result -> result.status() == Status.SKIPPED)
        .forEach(result ->
            byKind.merge(kind(result.mutant().skipped().orElse("other: ?")), 1L, Long::sum));
    return "%d skipped (%s)"
        .formatted(
            report.count(Status.SKIPPED),
            byKind.entrySet().stream()
                .map(entry -> entry.getValue() + " " + entry.getKey())
                .collect(Collectors.joining(", ")));
  }

  /// `equivalent` for `equivalent: …`; `ignored as unreachable` for `user: unreachable: …
  /// (ignored)`.
  private static String kind(String reason) {
    var first = reason.substring(0, Math.max(0, reason.indexOf(':')));
    if (!reason.endsWith("(ignored)")) {
      return first;
    }
    var rest = reason.substring(first.length() + 1).strip();
    return io.mutastic.api.Ignore.KINDS.stream()
        .filter(kind -> rest.startsWith(kind + ":"))
        .findFirst()
        .map(kind -> "ignored as " + kind)
        .orElse("ignored");
  }

  /// ` ▲ 2.0 vs last run (same code)`, when there was one; or that it wasn't compared, as the last
  /// run used other operators.
  private String delta(Report report, Optional<Comparison> comparison) {
    var notCompared = comparison.flatMap(Comparison::notCompared);
    if (notCompared.isPresent()) {
      return style.dim("  · " + notCompared.get());
    }
    var now = report.score();
    return comparison
        .filter(found -> now.isPresent() && found.previousScore().isPresent())
        .map(found -> {
          double change =
              Math.round((now.getAsDouble() - found.previousScore().getAsDouble()) * 10) / 10.0;
          var sameness = style.dim(" (" + found.sameness() + ")");
          if (change == 0) {
            return style.dim("  = vs last run") + sameness;
          }
          var text =
              "%s %.1f vs last run"
                  .formatted(change > 0 ? Glyphs.UP : Glyphs.DOWN, Math.abs(change));
          return "  " + (change > 0 ? style.green(text) : style.red(text)) + sameness;
        })
        .orElse("");
  }

  /// The three methods with the most missed mutants: where to start.
  private static String worstMethods(Report report) {
    Map<String, Long> byMethod =
        report.results().stream()
            .filter(result -> result.status() == Status.MISSED)
            .collect(
                Collectors.groupingBy(
                    result -> methodLabel(result.mutant()),
                    LinkedHashMap::new,
                    Collectors.counting()));
    return byMethod.entrySet().stream()
        .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder()))
        .limit(3)
        .map(entry -> "%s %d %s".formatted(entry.getKey(), entry.getValue(), Glyphs.FAIL))
        .collect(Collectors.joining(" · "));
  }

  /// `Shipping.Zone.surcharge()`, or `Shipping.heavyOnes() (a lambda)`: where the misses are, as
  /// the source names it.
  static String methodLabel(Mutant mutant) {
    return Untrusted.escape(methodLabelOf(mutant));
  }

  private static String methodLabelOf(Mutant mutant) {
    var where = SourceNames.of(mutant);
    var member = new ClassMutator.Member(mutant.methodName(), mutant.descriptor());
    if (mutant.operator() instanceof ClassMutator && !member.isMethod()) {
      return member.isClass() ? where.className() : where.className() + "." + member.simpleName();
    }
    if (where.method().isEmpty()) {
      return where.className() + where.kind().map(kind -> " (" + plain(kind) + ")").orElse("");
    }
    return where.className()
        + "."
        + where.method()
        + "()"
        + where.kind().map(kind -> " (" + plain(kind) + ")").orElse("");
  }

  /// Backticks mark code in the templates; in the terminal they become bold text instead.
  private String code(String text) {
    var out = new StringBuilder();
    var parts = text.split("`", -1);
    for (int i = 0; i < parts.length; i++) {
      out.append(i % 2 == 1 ? style.bold(parts[i]) : parts[i]);
    }
    return out.toString();
  }

  private static String plain(String text) {
    return text.replace("`", "");
  }

  private static String capitalise(String text) {
    return Character.toUpperCase(text.charAt(0)) + text.substring(1);
  }

  private static String pad(int number, int width) {
    var text = String.valueOf(number);
    return " ".repeat(width - text.length()) + text;
  }

  /// `340ms`, `2.1s`, `1m39s`.
  public static String seconds(Duration duration) {
    long millis = duration.toMillis();
    if (millis < 1000) {
      return millis + "ms";
    }
    if (millis < 60_000) {
      return "%.1fs".formatted(millis / 1000.0);
    }
    return "%dm%02ds".formatted(millis / 60_000, (millis / 1000) % 60);
  }
}
