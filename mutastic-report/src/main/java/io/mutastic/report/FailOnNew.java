package io.mutastic.report;

import io.mutastic.api.MutantResult;
import io.mutastic.api.Report;
import io.mutastic.api.Status;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;

/// `run --fail-on-new`: a run judged on the misses a committed baseline doesn't hold, not on its
/// score, for a project whose score can't reach the threshold yet. A mutant no test catches, missed
/// or reached by none, is what a baseline holds ([#uncaught]); one the baseline doesn't hold is
/// new, and the run passes while there are none. As with a score, a test that caught mutants and
/// fails on its own fails the run: its catches can't be trusted.
///
/// With a `--threshold` given too, the score must also reach it (decision 72): both must hold.
///
/// @param baseline the ids in the project's baseline
/// @param floor the threshold given with `--fail-on-new`, which the score must reach too; empty
///   when none was given, and the score isn't judged
public record FailOnNew(Set<String> baseline, OptionalInt floor) {
  public FailOnNew {
    baseline = Set.copyOf(baseline);
  }

  /// Judged on new misses alone, the score set aside.
  public FailOnNew(Set<String> baseline) {
    this(baseline, OptionalInt.empty());
  }

  /// Whether a floor was given and the score didn't reach it.
  public boolean belowFloor(Report report) {
    return floor.isPresent() && !report.passes(floor.getAsInt());
  }

  /// `score 72.5% below the threshold of 80`, for a FAIL the floor decided.
  public String belowFloorSaid(Report report) {
    return "score %s below the threshold of %d"
        .formatted(
            report.score().isPresent() ? "%.1f%%".formatted(report.score().getAsDouble()) : "none",
            floor.orElse(0));
  }

  /// A mutant no test catches, missed or reached by none: what a baseline holds.
  public static boolean uncaught(MutantResult result) {
    return result.status() == Status.MISSED || result.status() == Status.NOT_COVERED;
  }

  /// The ids of the mutants no test catches that the baseline doesn't hold, in the run's order.
  public List<String> newMisses(Report report) {
    var held = held(report);
    return report.results().stream()
        .filter(FailOnNew::uncaught)
        .map(result -> result.mutant().id())
        .filter(id -> !held.contains(id))
        .toList();
  }

  /// The ids the baseline holds in this run: its own, and for each twin in it the mutant that runs
  /// for the twin, whose result the twin's is.
  private Set<String> held(Report report) {
    var held = new java.util.HashSet<>(baseline);
    report.results().stream()
        .map(MutantResult::mutant)
        .filter(mutant -> baseline.contains(mutant.id()))
        .forEach(mutant -> mutant.sameAs().ifPresent(held::add));
    return held;
  }

  /// How many of the mutants no test catches the baseline holds: missed before, and still missed.
  public int inBaseline(Report report) {
    var held = held(report);
    return (int)
        report.results().stream()
            .filter(FailOnNew::uncaught)
            .filter(result -> held.contains(result.mutant().id()))
            .count();
  }

  /// `PASS · no new misses, 12 in the baseline`, or `FAIL · 2 new misses, not in the baseline (12
  /// in it): m1, m2`: the verdict as a line that leads with it says it. A test that caught mutants
  /// and fails on its own fails it first.
  public String verdict(Report report) {
    if (!report.failingAlone().isEmpty()) {
      return "FAIL (a test that caught mutants fails on its own, with no mutant in)";
    }
    var added = newMisses(report);
    int known = inBaseline(report);
    var below = belowFloor(report);
    if (added.isEmpty() && !below) {
      return "PASS · no new misses, %d in the baseline".formatted(known);
    }
    var failed = new java.util.ArrayList<String>();
    if (!added.isEmpty()) {
      failed.add(
          "%d new %s, not in the baseline (%d in it): %s"
              .formatted(
                  added.size(),
                  added.size() == 1 ? "miss" : "misses",
                  known,
                  String.join(", ", added)));
    }
    if (below) {
      failed.add(belowFloorSaid(report));
    }
    return "FAIL · " + String.join("; ", failed);
  }

  /// No new miss, no test that caught mutants failing on its own, and the score at the floor when
  /// one was given.
  public boolean passes(Report report) {
    return report.failingAlone().isEmpty() && newMisses(report).isEmpty() && !belowFloor(report);
  }
}
