package io.mutastic.cli;

import io.mutastic.report.ReportedRun.SourceFile;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/// What `mutastic doctor` found (decision 87): each finding, what it left out and why, and the run
/// it went by. [CheckupText] says it.
///
/// @param found what to fix, what's broken first
/// @param skipped the checks `mutastic.yaml` skips, each with its reason
/// @param waiting the checks that have nothing to go by yet
/// @param waitingFor what they need, `a run`, or the command that looks at a module of the build
/// @param ranAt when the run the findings about tests go by started; empty with none
record Checkup(
    List<Found> found,
    List<Skipped> skipped,
    List<Check> waiting,
    String waitingFor,
    Optional<Instant> ranAt) {

  Checkup {
    found = List.copyOf(found);
    skipped = List.copyOf(skipped);
    waiting = List.copyOf(waiting);
  }

  /// What doctor looks for, in the order it's said. An id is named in `mutastic.yaml`, scripts and
  /// the docs, so it never changes.
  enum Check {
    CONFIG_UNREADABLE(true),
    RECORDS_UNREADABLE(true),
    NO_RUN(false),
    WEAK_TESTS(false),
    UNTESTED_CODE(false),
    SLOW_TESTS(false),
    LONG_RUN(false),
    BASELINE_CAUGHT(false),
    PROPOSALS_WAITING(false),
    AGENT_NOTES_OLD(false),
    AGENT_NOTES_UNREAD(false);

    /// Whether it finds what stops mutastic doing what the project asks: that alone fails the
    /// command, and can't be skipped.
    final boolean broken;

    Check(boolean broken) {
      this.broken = broken;
    }

    /// As it's named: `weak-tests`.
    String id() {
      return name().toLowerCase(java.util.Locale.ROOT).replace('_', '-');
    }

    /// The ids of the checks a project can skip.
    static List<String> skippable() {
      return Arrays.stream(values()).filter(check -> !check.broken).map(Check::id).toList();
    }
  }

  /// A check `mutastic.yaml` skips, and why.
  record Skipped(String check, String reason) {}

  /// Where a finding is: a file as typed from here, and its line where one is known.
  record Place(String file, OptionalInt line) {
    Place(String file) {
      this(file, OptionalInt.empty());
    }

    @Override
    public String toString() {
      return line.isPresent() ? file + ":" + line.getAsInt() : file;
    }
  }

  /// What fixes a finding.
  ///
  /// @param command a command to run, whole; empty for an edit, which `why` says
  /// @param why what it does, or the edit to make
  /// @param person whether it's a person's to decide, not an agent's
  record Fix(String command, String why, boolean person) {
    static Fix run(String command) {
      return new Fix(command, "", false);
    }
  }

  /// The tests `slow-tests` is about.
  ///
  /// @param tests each, with how long it takes with no mutant in, the slowest first
  /// @param all what every test takes between them
  record Slow(List<SlowTest> tests, Duration all) {
    static final Slow NONE = new Slow(List.of(), Duration.ZERO);

    Slow {
      tests = List.copyOf(tests);
    }
  }

  /// A test, and how long it takes.
  record SlowTest(String test, Duration took) {}

  /// One finding.
  ///
  /// @param says it in a line
  /// @param detail more, a line each
  /// @param files the files it's about, the worst first, each with its mutants counted
  /// @param slow the tests it's about
  /// @param open a file to read about it, or a page of the docs
  record Found(
      Check check,
      String says,
      Optional<Place> place,
      List<String> detail,
      List<SourceFile> files,
      Slow slow,
      Optional<Fix> fix,
      Optional<String> open) {
    Found {
      detail = List.copyOf(detail);
      files = List.copyOf(files);
    }

    static Found of(Check check, String says) {
      return new Found(
          check,
          says,
          Optional.empty(),
          List.of(),
          List.of(),
          Slow.NONE,
          Optional.empty(),
          Optional.empty());
    }

    Found at(Place where) {
      return new Found(check, says, Optional.of(where), detail, files, slow, fix, open);
    }

    Found saying(List<String> more) {
      return new Found(check, says, place, more, files, slow, fix, open);
    }

    Found in(List<SourceFile> worst) {
      return new Found(check, says, place, detail, worst, slow, fix, open);
    }

    Found taking(Slow tests) {
      return new Found(check, says, place, detail, files, tests, fix, open);
    }

    Found fixedBy(Fix how) {
      return new Found(check, says, place, detail, files, slow, Optional.of(how), open);
    }

    /// With a file to read, where there's one.
    Found opening(Optional<String> file) {
      return new Found(check, says, place, detail, files, slow, fix, file);
    }

    /// How many of `file`'s mutants the finding is about: those missed, or those no test reaches.
    int about(SourceFile file) {
      return check == Check.WEAK_TESTS ? file.missed() : file.notCovered();
    }

    /// What they are: `missed` or `not covered`.
    String fate() {
      return check == Check.WEAK_TESTS ? "missed" : "not covered";
    }

    /// Of how many: the mutants tests reach, or all that count.
    int of(SourceFile file) {
      return file.caught() + file.missed() + (check == Check.WEAK_TESTS ? 0 : file.notCovered());
    }
  }

  long broken() {
    return found.stream().filter(each -> each.check().broken).count();
  }

  long toImprove() {
    return found.size() - broken();
  }

  /// How many checks found nothing.
  int fine() {
    return Check.values().length - found.size() - skipped.size() - waiting.size();
  }

  boolean passes() {
    return broken() == 0;
  }
}
