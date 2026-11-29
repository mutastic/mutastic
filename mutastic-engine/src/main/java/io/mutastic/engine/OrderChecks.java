package io.mutastic.engine;

import io.mutastic.api.OrderDependent;
import io.mutastic.api.Status;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/// What a mutant's tests do with no mutant in, kept for the run by the selection, the tests in
/// order (decision 36). The covering tests a run picks for a mutant can fail together where the
/// full suite passes, as one leaves state behind (a static, a global) that another trips on. A
/// catch counts only if its test passes among the same tests, in the same order, with no mutant in:
/// each selection that catches anything runs that way, in a class loader of its own, until its test
/// fails there or [#CLEAN_RUNS] times in all, and a selection run that often runs no more.
final class OrderChecks {
  /// How many times, at most, a selection runs with no mutant in before its test counts as passing
  /// there: a runner that runs tests side by side orders them differently each time, so one run is
  /// a coin flip for a test that fails after another only sometimes.
  static final int CLEAN_RUNS = 3;

  /// By selection, its runs with no mutant in so far, in the order they ran.
  private final Map<List<String>, List<TestWorker.Run>> runs = new ConcurrentHashMap<>();

  /// By test, the tests listed before it where it first failed that way, and the mutants judged on
  /// the full suite because of it, by id.
  private final Map<String, Named> named = new ConcurrentHashMap<>();

  private record Named(List<String> after, Set<String> mutants) {}

  /// The test of `tests` that fails with no mutant in, run as `clean` runs them, when it's
  /// `catcher` or listed before it: then `catcher`'s catch isn't the mutant's doing. They run until
  /// one does, or [#CLEAN_RUNS] times. Empty when the catch stands: they pass each time, or fail
  /// only after it, or a run ran out of time.
  Optional<String> failingBy(List<String> tests, String catcher, Supplier<TestWorker.Run> clean) {
    int caught = tests.indexOf(catcher);
    for (int sample = 0; sample < CLEAN_RUNS; sample++) {
      var run = cleanRun(tests, sample, clean);
      if (run.status() == Status.MISSED) {
        continue;
      }
      if (run.status() != Status.CAUGHT || run.failedTest().isEmpty()) {
        return Optional.empty();
      }
      var failing = run.failedTest().get();
      int failed = tests.indexOf(failing);
      if (failing.equals(catcher) || failed < 0 || caught < 0 || failed <= caught) {
        return Optional.of(failing);
      }
    }
    return Optional.empty();
  }

  /// Whether `test` passes among `tests`, the full suite, with no mutant in, run as `clean` runs
  /// them, each of [#CLEAN_RUNS] times: they all pass, or stop at a test listed after it.
  /// Otherwise, or when a run says nothing of it, it fails whatever the order, and isn't
  /// order-dependent.
  boolean passesIn(List<String> tests, String test, Supplier<TestWorker.Run> clean) {
    int at = tests.indexOf(test);
    for (int sample = 0; sample < CLEAN_RUNS; sample++) {
      var run = cleanRun(tests, sample, clean);
      if (run.status() == Status.MISSED) {
        continue;
      }
      boolean after =
          run.status() == Status.CAUGHT
              && run.failedTest().isPresent()
              && at >= 0
              && tests.indexOf(run.failedTest().get()) > at;
      if (!after) {
        return false;
      }
    }
    return true;
  }

  /// Whether `test`, run on its own with no mutant in as `alone` runs it, passes each of
  /// [#CLEAN_RUNS] times. One that fails among the others in the full suite too, but passes on its
  /// own, fails only beside them, mutant or not: no catch.
  boolean passesAlone(String test, Supplier<TestWorker.Run> alone) {
    var tests = List.of(test);
    for (int sample = 0; sample < CLEAN_RUNS; sample++) {
      var run = cleanRun(tests, sample, alone);
      if (run.status() != Status.MISSED) {
        return false;
      }
    }
    return true;
  }

  /// The selection's run with no mutant in at `sample`, the first run counting as 0: the first to
  /// ask for it runs it, and the others wait for it and keep it.
  private TestWorker.Run cleanRun(List<String> tests, int sample, Supplier<TestWorker.Run> clean) {
    var samples = runs.computeIfAbsent(List.copyOf(tests), key -> new ArrayList<>());
    synchronized (samples) {
      while (samples.size() <= sample) {
        samples.add(clean.get());
      }
      return samples.get(sample);
    }
  }

  /// Names `test` order-dependent, failing among `tests`, for the mutant `id`, judged on the full
  /// suite instead.
  void name(String test, List<String> tests, String id) {
    named.computeIfAbsent(test, first -> new Named(before(test, tests), new LinkedHashSet<>()));
    synchronized (named) {
      named.get(test).mutants().add(id);
    }
  }

  /// The tests listed before `test` in `tests`; when it's listed first, or not at all, the others.
  private static List<String> before(String test, List<String> tests) {
    int at = tests.indexOf(test);
    if (at > 0) {
      return List.copyOf(tests.subList(0, at));
    }
    return tests.stream().filter(other -> !other.equals(test)).toList();
  }

  /// Every test named order-dependent, by name, each with its mutants in the order `order` has
  /// them.
  List<OrderDependent> named(List<String> order) {
    var all = new ArrayList<OrderDependent>();
    synchronized (named) {
      named.entrySet().stream()
          .sorted(Map.Entry.comparingByKey())
          .forEach(
              entry ->
                  all.add(
                      new OrderDependent(
                          entry.getKey(),
                          entry.getValue().after(),
                          order.stream().filter(entry.getValue().mutants()::contains).toList())));
    }
    return List.copyOf(all);
  }
}
