package io.mutastic.cli;

import io.mutastic.api.ChangedLines;
import io.mutastic.api.Listener;
import io.mutastic.api.Mutant;
import io.mutastic.api.MutantResult;
import io.mutastic.api.Report;
import io.mutastic.api.Status;
import io.mutastic.report.Hint;
import io.mutastic.report.HumanText;
import io.mutastic.report.Invocation;
import io.mutastic.report.MutantCommand;
import io.mutastic.report.SourceView;
import io.mutastic.report.Vocabulary;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/// What to run next after `run`, each with every value filled in and why, only when its rule holds
/// (decision 74), in this order: a cheaper scope after a slow run of every mutant, or `doctor`
/// where a long one has none; `next` for two or more missed mutants; `explain` for one; `doctor`
/// where nothing is missed and the score is low all the same, for want of tests (decision 89).
/// Nothing is said when git or a count can't be read: never a guess. A run of every mutant that
/// will take a while also says the cheaper scope before the wait, as a progress note.
/// `MUTASTIC_HINTS=0` turns all of it off, as git's `advice.*` can be.
final class NextHints {
  private NextHints() {}

  /// A run of every mutant that takes this long or longer is worth a cheaper scope.
  static final Duration SLOW = Duration.ofMinutes(2);

  /// Whether hints are on: unless `MUTASTIC_HINTS=0`.
  static boolean on(Map<String, String> env) {
    return !"0".equals(env.get("MUTASTIC_HINTS"));
  }

  /// What the hints read of a run: its command line, its project as the commands name it, and the
  /// words its output uses.
  ///
  /// @param directory the project's directory, absolute, where git is asked
  /// @param skipped the checks `doctor` skips here: it isn't offered for what it wouldn't say
  record Asked(
      Main.Command command,
      Path directory,
      SourceView sources,
      Vocabulary words,
      List<Checkup.Skipped> skipped) {
    Asked {
      skipped = List.copyOf(skipped);
    }

    /// Whether `doctor` says what `check` finds of this run: a build plugin has no `doctor`, and it
    /// reads the default suite's run.
    boolean checks(Checkup.Check check) {
      return sources.invocation().form() == Invocation.Form.COMMAND_LINE
          && sources.invocation().equals(sources.invocation().withoutOptions())
          && skipped.stream().noneMatch(each -> each.check().equals(check.id()));
    }
  }

  /// What a run says to run next, from its report and how long its reports took to write.
  @FunctionalInterface
  interface Saying {
    List<Hint> after(Report report, Duration writing);

    /// Says nothing: `MUTASTIC_HINTS=0`.
    Saying NOTHING = (report, writing) -> List.of();
  }

  /// The hints after a run that took `took`, as its Duration row says, in the order given.
  static List<Hint> after(Asked asked, Report report, Duration took) {
    var hints = new ArrayList<Hint>();
    if (everyMutant(asked.command()) && took.compareTo(SLOW) >= 0) {
      cheaper(asked, report, took).or(() -> tooLong(asked, took)).ifPresent(hints::add);
    }
    long missed = report.count(Status.MISSED);
    if (missed >= 2 && !asked.command().partial()) {
      hints.add(next(asked, missed));
    } else if (missed == 1) {
      report.results().stream()
          .filter(result -> result.status() == Status.MISSED)
          .findFirst()
          .ifPresent(result -> hints.add(explain(asked, result.mutant().id())));
    } else if (missed == 0 && hints.isEmpty()) {
      untestedCode(asked, report).ifPresent(hints::add);
    }
    return List.copyOf(hints);
  }

  /// `mutastic run --since=origin/main .`, where that's at most half of the run's mutants.
  private static Optional<Hint> cheaper(Asked asked, Report report, Duration took) {
    var mutants =
        report.results().stream()
            .filter(result -> result.status() != Status.SKIPPED)
            .map(MutantResult::mutant)
            .toList();
    return Scope.of(asked.directory())
        .flatMap(scope -> scope.counted(mutants, asked))
        .map(counted -> counted.hint(took));
  }

  /// `mutastic doctor .`, after a long run with no cheaper one to offer, as on the default branch.
  private static Optional<Hint> tooLong(Asked asked, Duration took) {
    return took.compareTo(RunLength.LONG_RUN) < 0 || !asked.checks(Checkup.Check.LONG_RUN)
        ? Optional.empty()
        : Optional.of(
            new Hint(
                List.of("doctor"),
                "this run took %s: which tests are slow, and how often to run it all"
                    .formatted(RunLength.hours(took))));
  }

  /// `mutastic doctor .`, where the tests miss nothing they reach and the score is low all the
  /// same: a run lists every line no test reaches, and not where to start.
  private static Optional<Hint> untestedCode(Asked asked, Report report) {
    long untested = report.count(Status.NOT_COVERED);
    boolean low = report.score().orElse(100) < asked.command().threshold();
    return !everyMutant(asked.command())
            || untested == 0
            || !low
            || !asked.checks(Checkup.Check.UNTESTED_CODE)
        ? Optional.empty()
        : Optional.of(
            new Hint(
                List.of("doctor"),
                "no test reaches %d of the %d changes: which to test first"
                    .formatted(untested, report.scored())));
  }

  /// A run of every mutant: no `--since`, `--only`, `--at`, `--shard` or `--from-shards`.
  static boolean everyMutant(Main.Command command) {
    return command.subcommand() == Main.Subcommand.RUN
        && command.since().isEmpty()
        && !command.partial()
        && command.shard().isEmpty()
        && command.fromShards().isEmpty();
  }

  /// `mutastic next .`, with the run's `--since` and `--operators` as typed: the misses one at a
  /// time, under the operators that made them.
  private static Hint next(Asked asked, long missed) {
    var words = new ArrayList<>(List.of("next"));
    asked
        .command()
        .since()
        .ifPresent(since -> words.add(since.isEmpty() ? "--since" : "--since=" + since));
    words.addAll(operators(asked.command()));
    return new Hint(
        words,
        "the %d %s mutants one at a time, the one most worth a test first"
            .formatted(missed, asked.words().undetected()));
  }

  /// `--operators=stronger,-stream`, the run's words joined as given, or nothing for a run without
  /// it: a command the run offers runs the operators it ran, as `mutastic.yaml`'s `operators:`
  /// applies to that command too (mutastic#440).
  static List<String> operators(Main.Command command) {
    return command.operators().isEmpty()
        ? List.of()
        : List.of("--operators=" + String.join(",", command.operators()));
  }

  /// `mutastic explain m855c8e3c .`: why no test catches the one miss, and how a fix is proved.
  private static Hint explain(Asked asked, String id) {
    var verify = MutantCommand.DONE_WHEN.command(id, asked.sources().invocation());
    return new Hint(
        MutantCommand.EXPLAIN.arguments(id),
        "why no test catches it; then %s once one does".formatted(verify));
  }

  /// The cheaper scope: the branch's changes, when `HEAD` has commits since the remote's default
  /// branch, else the uncommitted ones, as `--since` reads them.
  ///
  /// @param ref what `--since` takes for it: `origin/main`, or `HEAD`
  /// @param branch whether it's the branch's changes, not the uncommitted ones
  /// @param lines the lines `--since=<ref>` would read
  record Scope(String ref, boolean branch, ChangedLines lines) {
    /// The scope for a run in `directory`, or none when git can't say: it isn't there, the
    /// directory isn't a repository with a commit, or the branch's merge-base can't be found.
    static Optional<Scope> of(Path directory) {
      try {
        var git = new Git(directory);
        var base = git.remoteDefault();
        boolean branch = false;
        if (base.isPresent()) {
          var ahead = git.aheadOf(base.get());
          if (ahead.isEmpty()) {
            return Optional.empty(); // the branch's merge-base can't be read
          }
          branch = ahead.get();
        }
        var ref = branch ? base.orElseThrow() : "HEAD";
        return Optional.of(new Scope(ref, branch, git.changedSince(ref)));
      } catch (RuntimeException e) {
        return Optional.empty(); // git can't say: nothing is said
      }
    }

    /// `this branch's changes`, or `your uncommitted changes`.
    String changes() {
      return branch ? "this branch's changes" : "your uncommitted changes";
    }

    /// How many of `mutants`, skipped ones aside, it would check: none to say when that's none, or
    /// more than half, as then the cheaper scope saves little. Its command runs the operators
    /// `asked` ran.
    Optional<Counted> counted(List<Mutant> mutants, Asked asked) {
      var sources = asked.sources();
      var run = mutants.stream().filter(mutant -> mutant.skipped().isEmpty()).toList();
      long within =
          run.stream()
              .filter(mutant ->
                  sources
                      .path(mutant)
                      .filter(file -> lines.covers(file, mutant.line()))
                      .isPresent())
              .count();
      return within >= 1 && within * 2 <= run.size()
          ? Optional.of(new Counted(this, within, run.size(), sources, operators(asked.command())))
          : Optional.empty();
    }
  }

  /// A scope, with how many of the run's mutants it would check.
  ///
  /// @param within the mutants on its lines
  /// @param of the run's mutants, skipped ones aside
  /// @param operators the run's `--operators`, as typed, or none
  record Counted(Scope scope, long within, long of, SourceView sources, List<String> operators) {
    /// `mutastic run --since=origin/main .`, with the run's `--operators`.
    Hint hint(Duration took) {
      var words = new ArrayList<>(List.of("run", "--since=" + scope.ref()));
      words.addAll(operators);
      return new Hint(
          words,
          "only the %d %s on %s, of the %d this run checked in %s"
              .formatted(
                  within,
                  within == 1 ? "mutant" : "mutants",
                  scope.changes(),
                  of,
                  HumanText.seconds(took)));
    }

    /// `about 2m30s for 400 mutants; mutastic run --since=origin/main . would check 12 of them
    /// (this branch's changes)`.
    String note(Duration expected) {
      return "about %s for %d mutants; %s would check %d of them (%s)"
          .formatted(
              HumanText.seconds(expected),
              of,
              hint(expected).command(sources.invocation()),
              within,
              scope.changes());
    }
  }

  /// How a note under the coverage line starts, as the pass's own notes do.
  private static final String NOTE = "note      ";

  /// `listener`, and once the mutants are planned, when they should take [#SLOW] or longer on their
  /// workers, a progress note on `progress` naming the cheaper scope.
  static Listener planning(Asked asked, Progress progress, Listener listener) {
    return new Planning(asked, progress, listener);
  }

  /// Hears the mutants found, then says the cheaper scope once their expected time is known.
  private static final class Planning extends ForwardingListener {
    private final Asked asked;
    private final Progress progress;
    private List<Mutant> mutants = List.of();
    private boolean said;

    Planning(Asked asked, Progress progress, Listener listener) {
      super(listener);
      this.asked = asked;
      this.progress = progress;
    }

    @Override
    public void mutantsChosen(List<Mutant> chosen) {
      super.mutantsChosen(chosen);
      mutants = List.copyOf(chosen);
    }

    @Override
    public void mutantsPlanned(int workers, Duration expected) {
      super.mutantsPlanned(workers, expected);
      if (said) {
        return; // another module's tests, run after: the note was the first pass's
      }
      said = true;
      var each = expected.dividedBy(Math.max(1, workers));
      if (each.compareTo(SLOW) < 0) {
        return;
      }
      Scope.of(asked.directory())
          .flatMap(scope -> scope.counted(mutants, asked))
          .ifPresent(counted -> progress.note(NOTE + counted.note(each)));
    }
  }
}
