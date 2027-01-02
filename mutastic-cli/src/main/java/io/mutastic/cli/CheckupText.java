package io.mutastic.cli;

import io.mutastic.cli.Checkup.Found;
import io.mutastic.output.Envelope;
import io.mutastic.output.Fit;
import io.mutastic.output.Glyphs;
import io.mutastic.output.HelpLayout;
import io.mutastic.output.Style;
import io.mutastic.report.HumanText;
import io.mutastic.report.JsonEvents;
import io.mutastic.report.ReportedRun.SourceFile;
import io.mutastic.report.Untrusted;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/// What `mutastic doctor` prints: for a person, for an agent and as events. The verdict is a
/// person's last line, as a run's score is, and an agent's first.
///
/// @param again the command that looks again, `mutastic doctor samples/pricing`
/// @param clock today, to say how long ago the run was
record CheckupText(Checkup checkup, String again, Clock clock) {
  /// Files, or tests, shown for a finding; the rest are counted.
  private static final int MOST_FILES = 3;

  private static final int BAR = 24;

  /// The longest file name that's padded to, so one long name doesn't push every count away.
  private static final int NAME = 32;

  // ── for a person ──

  /// The findings, then the rows a run's summary has, in lines of at most `width` columns, but for
  /// a command, which is never broken.
  String human(Style style, int width) {
    var out = new StringBuilder();
    for (var found : checkup.found()) {
      headline(found, style, width).forEach(line -> out.append(line).append('\n'));
      body(found, style, width).forEach(line -> out.append(line).append('\n'));
      out.append('\n');
    }
    rows(style, width).forEach(line -> out.append(line).append('\n'));
    return out.toString();
  }

  /// ` ! Your tests run this code but miss … weak-tests`: its id on a line of its own where it
  /// doesn't fit.
  private static List<String> headline(Found found, Style style, int width) {
    var mark = found.check().broken ? style.red(Glyphs.FAIL) : style.amber("!");
    var lines = new ArrayList<String>();
    for (var line : HelpLayout.wrapped(Untrusted.value(found.says()), width - 3)) {
      lines.add((lines.isEmpty() ? " " + mark + " " : "   ") + style.bold(line));
    }
    var id = style.dim(found.check().id());
    var last = lines.removeLast();
    if (Fit.width(last) + 2 + Fit.width(id) <= width) {
      lines.add(last + "  " + id);
    } else {
      lines.add(last);
      lines.add("   " + id);
    }
    return lines;
  }

  private static List<String> body(Found found, Style style, int width) {
    var lines = new ArrayList<String>();
    found.place().ifPresent(place -> lines.add(style.dim(place.toString())));
    found.detail().stream()
        .flatMap(detail -> detail.lines())
        .flatMap(detail -> HelpLayout.wrapped(Untrusted.value(detail), width - 5).stream())
        .forEach(lines::add);
    files(found, style, width).forEach(lines::add);
    slow(found.slow(), style, width).forEach(lines::add);
    found.fix().ifPresent(fix -> lines.addAll(fix(fix, style, width)));
    found.open().ifPresent(file -> lines.add(style.dim("open") + " " + style.cyan(file)));
    return lines.stream().map(line -> "     " + line).toList();
  }

  /// A row for each of the worst files, then how many more there are.
  private static List<String> files(Found found, Style style, int width) {
    var shown = found.files().stream().limit(MOST_FILES).toList();
    int name = shown.stream().mapToInt(file -> nameOf(file).length()).max().orElse(0);
    var lines = new ArrayList<String>();
    for (var file : shown) {
      var counts =
          HelpLayout.padded(nameOf(file), Math.min(NAME, name) + 2)
              + style.bold("%4d".formatted(found.about(file)))
              + style.dim(" of %4d %s".formatted(found.of(file), found.fate()));
      boolean room = 5 + Fit.width(counts) + 2 + BAR <= width;
      lines.add(room ? counts + "  " + bar(found, file, style) : counts);
    }
    var rest = found.files().stream().skip(MOST_FILES).toList();
    if (!rest.isEmpty()) {
      lines.add(
          style.dim(
              "and %d more in %s"
                  .formatted(
                      rest.stream().mapToInt(found::about).sum(), counted(rest.size(), "file"))));
    }
    return lines;
  }

  /// A row for each of the slowest tests, its bar its share of every test's time, then what the
  /// rest take.
  private static List<String> slow(Checkup.Slow slow, Style style, int width) {
    var shown = slow.tests().stream().limit(MOST_FILES).toList();
    int name = shown.stream().mapToInt(test -> nameOf(test).length()).max().orElse(0);
    var lines = new ArrayList<String>();
    for (var test : shown) {
      var row =
          HelpLayout.padded(nameOf(test), Math.min(NAME, name) + 2)
              + style.bold("%6s".formatted(HumanText.seconds(test.took())));
      boolean room = 5 + Fit.width(row) + 2 + BAR <= width;
      lines.add(room ? row + "  " + share(test.took(), slow.all(), style) : row);
    }
    var rest = slow.tests().stream().skip(MOST_FILES).toList();
    if (!rest.isEmpty()) {
      var more = rest.stream().map(Checkup.SlowTest::took).reduce(Duration.ZERO, Duration::plus);
      lines.add(style.dim("and %s in %d more".formatted(HumanText.seconds(more), rest.size())));
    }
    return lines;
  }

  /// `part` of `all`, to the nearest.
  private static String share(Duration part, Duration all, Style style) {
    var filled = (int) Math.round((double) BAR * part.toMillis() / Math.max(1, all.toMillis()));
    return style.amber(Glyphs.FILLED.repeat(filled)) + style.dim(Glyphs.RULE.repeat(BAR - filled));
  }

  /// `StatementTest#isWhole`: a test's own name, without its package.
  private static String nameOf(Checkup.SlowTest test) {
    var method = Math.max(0, test.test().indexOf('#'));
    return Untrusted.value(test.test().substring(test.test().lastIndexOf('.', method) + 1));
  }

  /// How much of a file is fine, then how much isn't.
  private static String bar(Found found, SourceFile file, Style style) {
    int of = found.of(file);
    var fine = (int) Math.round((double) BAR * (of - found.about(file)) / Math.max(1, of));
    return style.green(Glyphs.FILLED.repeat(fine)) + style.red(Glyphs.RULE.repeat(BAR - fine));
  }

  /// A file's own name, without its directories.
  private static String nameOf(SourceFile file) {
    return Untrusted.value(file.path().substring(file.path().lastIndexOf('/') + 1));
  }

  /// `fix mutastic next the one most worth a test`: what it does goes under where it doesn't fit. A
  /// command is whole, whatever the width.
  private static List<String> fix(Checkup.Fix fix, Style style, int width) {
    var label = style.dim("fix") + "  ";
    if (fix.command().isEmpty()) {
      var wrapped = HelpLayout.wrapped(fix.why(), width - 10);
      var lines = new ArrayList<>(List.of(label + wrapped.getFirst()));
      wrapped.stream().skip(1).forEach(line -> lines.add("     " + line));
      return lines;
    }
    var line = label + style.cyan(fix.command());
    if (fix.why().isEmpty()) {
      return List.of(line);
    }
    if (5 + Fit.width(line) + 3 + fix.why().length() <= width) {
      return List.of(line + "   " + style.dim(fix.why()));
    }
    var lines = new ArrayList<>(List.of(line));
    HelpLayout.wrapped(fix.why(), width - 10).forEach(more -> lines.add("     " + style.dim(more)));
    return lines;
  }

  /// What was skipped or waits, the run gone by, and the verdict, in the shape of a run's summary.
  private List<String> rows(Style style, int width) {
    var lines = new ArrayList<String>();
    for (var skipped : checkup.skipped()) {
      lines.add(row("Skipped", skipped.check(), style));
      HelpLayout.wrapped(Untrusted.value(skipped.reason()), width - 12)
          .forEach(line -> lines.add(" ".repeat(12) + style.dim(line)));
    }
    if (!checkup.waiting().isEmpty()) {
      lines.add(row("Waiting", waiting(), style));
    }
    checkup.ranAt().ifPresent(at -> lines.add(row("From", "the run " + when(at), style)));
    lines.add(row("Doctor", verdict(style), style));
    return lines;
  }

  /// `[FAIL] 1 broken · 2 to improve · 6 fine`.
  private String verdict(Style style) {
    var counts = new ArrayList<String>();
    if (checkup.broken() > 0) {
      counts.add(style.red(checkup.broken() + " broken"));
    }
    if (checkup.toImprove() > 0) {
      counts.add(style.amber(checkup.toImprove() + " to improve"));
    }
    counts.add(style.green(checkup.fine() + " fine"));
    var label =
        checkup.passes() ? style.label("PASS", Style.GREEN) : style.label("FAIL", Style.RED);
    return label + " " + String.join(style.dim(" · "), counts);
  }

  private static String row(String label, String value, Style style) {
    return style.dim("%10s".formatted(label)) + "  " + value;
  }

  private String waiting() {
    int waiting = checkup.waiting().size();
    return "%s %s %s"
        .formatted(
            counted(waiting, "check"), waiting == 1 ? "needs" : "need", checkup.waitingFor());
  }

  /// `on 30 December, 2 days ago`; with its year when that's most of a year back.
  String when(Instant at) {
    var day = LocalDate.ofInstant(at, clock.getZone());
    long ago = ChronoUnit.DAYS.between(day, LocalDate.now(clock));
    var written = DateTimeFormatter.ofPattern(ago < 300 ? "d MMMM" : "d MMMM yyyy", Locale.ENGLISH);
    var since = ago <= 0 ? "today" : ago == 1 ? "yesterday" : ago + " days ago";
    return "on %s, %s".formatted(written.format(day), since);
  }

  /// `1 file`, `5 files`.
  private static String counted(int count, String what) {
    return "%d %s%s".formatted(count, what, count == 1 ? "" : "s");
  }

  // ── for an agent ──

  static final String RULES =
      "fix what's broken first, one at a time; change tests and setup, never production code;"
          + " skipping a check, leaving a test out, lowering a threshold or accepting an ignore is"
          + " for a person to decide";

  /// The verdict first, then each finding with its evidence and when it's done, the project's own
  /// text fenced.
  String agent() {
    var out = new StringBuilder();
    out.append(
        "mutastic doctor: %s · %d broken, %d to improve, %d fine\n"
            .formatted(
                checkup.passes() ? "PASS" : "FAIL",
                checkup.broken(),
                checkup.toImprove(),
                checkup.fine()));
    checkup.ranAt().ifPresent(at -> out.append("from: the run %s\n".formatted(when(at))));
    if (!checkup.waiting().isEmpty()) {
      var ids = checkup.waiting().stream().map(Checkup.Check::id).collect(Collectors.joining(", "));
      out.append("waiting: %s (%s)\n".formatted(waiting(), ids));
    }
    if (!checkup.found().isEmpty()) {
      out.append("rules: %s\n".formatted(RULES));
    }
    var quoted = quoted();
    return quoted.isEmpty() ? out.toString() : out + Untrusted.fence(quoted);
  }

  /// What was skipped and found, with the project's own words in it.
  private String quoted() {
    var quoted = new StringBuilder();
    for (var skipped : checkup.skipped()) {
      quoted.append(
          "\nskipped %s: %s\n".formatted(skipped.check(), Untrusted.value(skipped.reason())));
    }
    for (int at = 0; at < checkup.found().size(); at++) {
      quoted.append('\n').append(entry(at + 1, checkup.found().get(at)));
    }
    return quoted.toString();
  }

  private String entry(int number, Found found) {
    var id = found.check().id();
    var lines = new ArrayList<String>();
    lines.add(
        "%d. %s %s: %s"
            .formatted(
                number,
                found.check().broken ? "broken" : "to improve",
                id,
                Untrusted.value(found.says())));
    found.place().ifPresent(place -> lines.add("at " + place));
    found.detail().stream()
        .flatMap(String::lines)
        .forEach(detail -> lines.add("evidence: " + Untrusted.value(detail)));
    found.files().stream().limit(MOST_FILES).forEach(file -> lines.add(evidence(found, file)));
    found.slow().tests().stream().limit(MOST_FILES).forEach(test -> lines.add(evidence(test)));
    found.fix().ifPresent(fix -> lines.add(agentFix(fix)));
    found.open().ifPresent(file -> lines.add("read: " + file));
    lines.add("done when: `%s` no longer lists %s".formatted(again, id));
    return lines.getFirst()
        + lines.stream().skip(1).map(line -> "\n   " + line).collect(Collectors.joining())
        + "\n";
  }

  private static String evidence(Checkup.SlowTest test) {
    return "evidence: %s, %s"
        .formatted(Untrusted.value(test.test()), HumanText.seconds(test.took()));
  }

  private static String evidence(Found found, SourceFile file) {
    return "evidence: %s, %d of %d %s"
        .formatted(Untrusted.value(file.path()), found.about(file), found.of(file), found.fate());
  }

  private static String agentFix(Checkup.Fix fix) {
    var how =
        fix.command().isEmpty()
            ? fix.why()
            : "`%s`%s"
                .formatted(fix.command(), fix.why().isEmpty() ? "" : " (%s)".formatted(fix.why()));
    return (fix.person() ? "ask a person to run: " : "fix: ") + how;
  }

  // ── events ──

  /// A `doctor-finding` for each finding, then `doctor-finished` with the verdict.
  String events() {
    var out = new StringBuilder();
    checkup.found().forEach(found -> out.append(event("doctor-finding", finding(found))));
    var finished = new LinkedHashMap<String, Object>();
    finished.put("passed", checkup.passes());
    finished.put("broken", checkup.broken());
    finished.put("improve", checkup.toImprove());
    finished.put("fine", checkup.fine());
    finished.put("waiting", checkup.waiting().stream().map(Checkup.Check::id).toList());
    finished.put(
        "skipped",
        checkup.skipped().stream()
            .map(skipped -> fields("check", skipped.check(), "reason", skipped.reason()))
            .toList());
    checkup
        .ranAt()
        .ifPresent(at -> finished.put("ranAt", at.truncatedTo(ChronoUnit.SECONDS).toString()));
    return out.append(event("doctor-finished", finished)).toString();
  }

  private static String event(String reason, Map<String, Object> fields) {
    return Envelope.line(JsonEvents.SCHEMA, "java", reason, fields);
  }

  private static Map<String, Object> finding(Found found) {
    var fields = fields("check", found.check().id(), "level", level(found));
    fields.put("message", found.says());
    found.place().ifPresent(place -> fields.put("location", location(place)));
    if (!found.detail().isEmpty()) {
      fields.put("detail", found.detail());
    }
    if (!found.files().isEmpty()) {
      fields.put("files", found.files().stream().map(CheckupText::counts).toList());
    }
    if (!found.slow().tests().isEmpty()) {
      fields.put(
          "tests",
          found.slow().tests().stream()
              .map(test -> fields("test", test.test(), "durationMs", test.took().toMillis()))
              .toList());
    }
    found
        .fix()
        .filter(fix -> !fix.command().isEmpty())
        .ifPresent(fix -> fields.put("command", fix.command()));
    return fields;
  }

  private static Map<String, Object> location(Checkup.Place place) {
    var location = new LinkedHashMap<String, Object>();
    location.put("file", place.file());
    place.line().ifPresent(line -> location.put("line", line));
    return location;
  }

  private static Map<String, Object> counts(SourceFile file) {
    var counts = fields("file", file.path(), "caught", file.caught());
    counts.put("missed", file.missed());
    counts.put("notCovered", file.notCovered());
    return counts;
  }

  private static String level(Found found) {
    return found.check().broken ? "broken" : "improve";
  }

  private static Map<String, Object> fields(
      String first, Object value, String second, Object other) {
    var fields = new LinkedHashMap<String, Object>();
    fields.put(first, value);
    fields.put(second, other);
    return fields;
  }
}
