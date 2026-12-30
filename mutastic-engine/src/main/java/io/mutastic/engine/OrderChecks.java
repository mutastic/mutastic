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
import java.util.function.Function;
import java.util.function.Supplier;

/// What a mutant's tests do with no mutant in, kept for the run by the selection, the tests in
/// order (decision 39). The covering tests a run picks for a mutant can fail together where the
/// full suite passes, as one leaves state behind (a static, a global) that another trips on. A
/// catch counts only if its test passes among the same tests, in the same order, with no mutant in:
/// each selection that catches anything runs that way ([TestWorker#unmutatedRun]) once, or until
/// its test fails there or [#CLEAN_RUNS] times in all in a run with a likely flaky test
/// ([#sampleFlaky]), and a selection run that often runs no more.
final class OrderChecks {
  /// How many times, at most, a selection runs with no mutant in, in a run with a likely flaky
  /// test, before its test counts as passing there: such a test fails some runs and passes others,
  /// so one run is a coin flip. Without one, a run's order is the same each time, and one run says.
  static final int CLEAN_RUNS = 3;

  /// How many times a selection runs with no mutant in, at most: once, until [#sampleFlaky].
  private volatile int samples = 1;

  /// From now on, each selection runs up to [#CLEAN_RUNS] times: the run has a likely flaky test,
  /// one the coverage pass found flaky or one an earlier run named and the run watches.
  void sampleFlaky() {
    samples = CLEAN_RUNS;
  }

  /// By selection, its runs with no mutant in so far, in the order they ran.
  private final Map<List<String>, List<TestWorker.Run>> runs = new ConcurrentHashMap<>();

  /// By a mutant's selection, its runs with no mutant in up to a catcher, the furthest kept.
  private final Map<List<String>, List<Prefix>> prefixes = new ConcurrentHashMap<>();

  /// By their first test, the tests of each run with no mutant in that passed, in order: they say
  /// the same of any selection that starts with them, whichever mutant's it is.
  private final Map<String, List<List<String>>> passed = new ConcurrentHashMap<>();

  /// By test, the tests listed before it where it first failed that way, and the mutants judged on
  /// the full suite because of it, by id.
  private final Map<String, Named> named = new ConcurrentHashMap<>();

  private record Named(List<String> after, Set<String> mutants) {}

  /// The test of `tests` that fails with no mutant in, run as `clean` runs the tests it's given,
  /// when it's `catcher` or listed before it: then `catcher`'s catch isn't the mutant's doing. Only
  /// the tests up to `catcher` decide that, so only they run, as many times as the run samples, and
  /// a run kept for the selection that went as far, or stopped at a failure, answers without
  /// another. Empty when the catch stands: they pass each time, or a run ran out of time.
  Optional<String> failingBy(
      List<String> tests, String catcher, Function<List<String>, TestWorker.Run> clean) {
    int caught = tests.indexOf(catcher);
    int upTo = caught < 0 ? tests.size() : caught + 1;
    for (int sample = 0; sample < samples; sample++) {
      var run = cleanUpTo(tests, upTo, sample, clean);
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

  /// The selection `tests`' run with no mutant in at `sample`, the first counting as 0, that says
  /// how its first `upTo` tests went: a kept run that went that far, or stopped before, a run of
  /// another selection that starts with them and passed, or else one of those tests, run now and
  /// kept in its place.
  private TestWorker.Run cleanUpTo(
      List<String> tests, int upTo, int sample, Function<List<String>, TestWorker.Run> clean) {
    var those = List.copyOf(tests.subList(0, upTo));
    if (timesPassed(those) > sample) {
      return new TestWorker.Run(Status.MISSED, upTo);
    }
    var samples = prefixes.computeIfAbsent(List.copyOf(tests), key -> new ArrayList<>());
    synchronized (samples) {
      if (sample < samples.size() && samples.get(sample).answers(upTo)) {
        return samples.get(sample).run();
      }
      var ran = new Prefix(upTo, clean.apply(those));
      if (ran.run().status() == Status.MISSED) {
        passed
            .computeIfAbsent(
                those.getFirst(), key -> new java.util.concurrent.CopyOnWriteArrayList<>())
            .add(those);
      }
      if (sample < samples.size()) {
        samples.set(sample, ran);
      } else {
        samples.add(ran);
      }
      return ran.run();
    }
  }

  /// How many runs with no mutant in have passed that started with `tests`, in order.
  private long timesPassed(List<String> tests) {
    return passed.getOrDefault(tests.getFirst(), List.of()).stream()
        .filter(ran -> ran.size() >= tests.size())
        .filter(ran -> ran.subList(0, tests.size()).equals(tests))
        .count();
  }

  /// A run with no mutant in of a selection's first `ran` tests. One that passed says how any of
  /// them went; one that stopped at a failure, or ran out of time, says all it ever will.
  private record Prefix(int ran, TestWorker.Run run) {
    boolean answers(int upTo) {
      return run.status() != Status.MISSED || ran >= upTo;
    }
  }

  /// Whether `test` passes among `tests`, the full suite, with no mutant in, run as `clean` runs
  /// them, each time the run samples: they all pass, or stop at a test listed after it. Otherwise,
  /// or when a run says nothing of it, it fails whatever the order, and isn't order-dependent.
  boolean passesIn(List<String> tests, String test, Supplier<TestWorker.Run> clean) {
    int at = tests.indexOf(test);
    for (int sample = 0; sample < samples; sample++) {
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

  /// Whether `test`, run on its own with no mutant in as `alone` runs it, passes each time the run
  /// samples. One that fails among the others in the full suite too, but passes on its own, fails
  /// only beside them, mutant or not: no catch.
  boolean passesAlone(String test, Supplier<TestWorker.Run> alone) {
    var tests = List.of(test);
    for (int sample = 0; sample < samples; sample++) {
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
          .forEach(entry ->
              all.add(
                  new OrderDependent(
                      entry.getKey(),
                      entry.getValue().after(),
                      order.stream().filter(entry.getValue().mutants()::contains).toList())));
    }
    return List.copyOf(all);
  }
}
