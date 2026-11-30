package io.mutastic.report;

import io.mutastic.api.Report;
import io.mutastic.api.Status;

/// A run whose tests ran and reached none of the mutants it scored: every one is not covered, so
/// the score says nothing of the tests. A whole run whose coverage recorded nothing at all is
/// refused (`nothing-covered`); a part of one, a share, a change or some mutants by id, may rightly
/// reach none of its code, so it's said, loudly, in place of a refusal. Its likeliest cause is a
/// coverage that didn't record: the tests ran the code, and nothing saw it.
public final class NoneReached {
  private NoneReached() {}

  /// Whether `report`'s tests ran and reached none of the mutants it scores: it has a score, and
  /// none where tests reach. Skipped mutants aren't scored, so they don't count either way.
  public static boolean in(Report report) {
    return report.tests() > 0 && report.score().isPresent() && report.coveredScore().isEmpty();
  }

  /// `no test reached any of the 102 mutants: …`, the warning's words, every format's.
  public static String text(Report report) {
    long mutants = report.count(Status.NOT_COVERED);
    return ("no test reached any of the %d mutant%s, so the score says nothing of the tests. If"
            + " the tests do run this code, mutastic's coverage didn't record it: see"
            + " nothing-covered.")
        .formatted(mutants, mutants == 1 ? "" : "s");
  }
}
