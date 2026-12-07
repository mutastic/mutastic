package io.mutastic.engine;

import io.mutastic.api.Listener;
import io.mutastic.api.Mutant;
import io.mutastic.api.MutantResult;
import io.mutastic.api.Status;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/// Mutants run again without some tests whose catches don't count, in place in a run's results:
/// what [FalseCatchGuard] does with a test that fails on its own, and [LikelyFlakyGuard] with one
/// named likely flaky. The tests are left out of coverage first, so no mutant runs them again, and
/// each mutant one of them reached, caught or missed, runs again, where the other covering tests
/// decide: a miss may rest on what such a test leaves behind as much as a catch on its failing.
/// Progress shows it as `step`, counting the mutants as they run again.
///
/// `rerun` runs a mutant again, against the tests coverage still has.
record WithoutTests(
    Coverage coverage, Function<Mutant, MutantResult> rerun, Listener listener, String step) {

  /// Each mutant one of `tests` reached, run again without them; a result one of them had caught is
  /// `marked` with that test. The mutants run again, by the tests that reached them.
  Map<String, List<String>> runAgain(
      Collection<String> tests,
      List<MutantResult> results,
      BiFunction<MutantResult, String, MutantResult> marked) {
    return runAgain(tests, results, marked, (result, reached) -> result);
  }

  /// As [#runAgain(Collection, List, BiFunction)], and a mutant no other test reaches is
  /// `uncovered`, given the tests of `tests` that had reached it.
  Map<String, List<String>> runAgain(
      Collection<String> tests,
      List<MutantResult> results,
      BiFunction<MutantResult, String, MutantResult> marked,
      BiFunction<MutantResult, List<String>, MutantResult> uncovered) {
    var leftOut = Set.copyOf(tests);
    coverage.exclude(List.copyOf(leftOut));
    var rerunBy = new LinkedHashMap<String, List<String>>();
    var reachedAt = reachedAt(results, leftOut);
    for (int done = 0; done < reachedAt.size(); done++) {
      listener.checking(step, done, reachedAt.size());
      int at = reachedAt.get(done);
      var result = results.get(at);
      result.coveredBy().stream()
          .filter(leftOut::contains)
          .forEach(
              test ->
                  rerunBy
                      .computeIfAbsent(test, ignored -> new ArrayList<>())
                      .add(result.mutant().id()));
      results.set(at, again(result, leftOut, marked, uncovered));
    }
    listener.checking(step, reachedAt.size(), reachedAt.size());
    return rerunBy;
  }

  /// Where in `results` each mutant one of `tests` reached is, counted before any runs again.
  private static List<Integer> reachedAt(List<MutantResult> results, Set<String> tests) {
    var at = new ArrayList<Integer>();
    for (int index = 0; index < results.size(); index++) {
      if (reached(results.get(index), tests)) {
        at.add(index);
      }
    }
    return at;
  }

  /// `result`'s mutant, run again without `leftOut`, and said again.
  private MutantResult again(
      MutantResult result,
      Set<String> leftOut,
      BiFunction<MutantResult, String, MutantResult> marked,
      BiFunction<MutantResult, List<String>, MutantResult> uncovered) {
    var again = rerun.apply(result.mutant());
    if (again.status() == Status.NOT_COVERED) {
      again =
          uncovered.apply(again, result.coveredBy().stream().filter(leftOut::contains).toList());
    }
    var catcher = caughtByOneOf(result, leftOut);
    var revised = catcher == null ? again : marked.apply(again, catcher);
    listener.mutantRevised(revised);
    return revised;
  }

  /// Whether one of `tests` reached the mutant, so its result may rest on it.
  private static boolean reached(MutantResult result, Set<String> tests) {
    return result.status() != Status.SKIPPED
        && result.coveredBy().stream().anyMatch(tests::contains);
  }

  /// The test that caught the mutant, if it's one of `tests`: one whose catch counted, or one whose
  /// catch didn't repeat, which failed against it all the same.
  private static @Nullable String caughtByOneOf(MutantResult result, Set<String> tests) {
    if (result.status() == Status.CAUGHT && result.caughtBy().filter(tests::contains).isPresent()) {
      return result.caughtBy().get();
    }
    return result.unconfirmed().filter(tests::contains).orElse(null);
  }
}
