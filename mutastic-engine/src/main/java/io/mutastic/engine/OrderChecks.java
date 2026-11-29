package io.mutastic.engine;

import io.mutastic.api.OrderDependent;
import io.mutastic.api.Status;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/// What a mutant's tests do with no mutant in, kept for the run by the selection, the tests in
/// order (decision 36). The covering tests a run picks for a mutant can fail together where the
/// full suite passes, as one leaves state behind (a static, a global) that another trips on. A
/// catch counts only if its test passes among the same tests, in the same order, with no mutant in:
/// each selection that catches anything runs that way once, in a class loader of its own, and a
/// selection checked already runs nothing more.
final class OrderChecks {
  /// By selection, its run with no mutant in, once one worker has started it.
  private final Map<List<String>, CompletableFuture<TestWorker.Run>> runs =
      new ConcurrentHashMap<>();

  /// By test, the tests listed before it where it first failed that way, and the mutants judged on
  /// the full suite because of it, by id.
  private final Map<String, Named> named = new ConcurrentHashMap<>();

  private record Named(List<String> after, Set<String> mutants) {}

  /// The test of `tests` that fails with no mutant in, run as `clean` runs them, when it's
  /// `catcher` or listed before it: then `catcher`'s catch isn't the mutant's doing. Empty when the
  /// catch stands: they pass, or fail only after it, or the run ran out of time.
  Optional<String> failingBy(List<String> tests, String catcher, Supplier<TestWorker.Run> clean) {
    var run = cleanRun(List.copyOf(tests), clean);
    if (run.status() != Status.CAUGHT || run.failedTest().isEmpty()) {
      return Optional.empty();
    }
    var failing = run.failedTest().get();
    int failed = tests.indexOf(failing);
    int caught = tests.indexOf(catcher);
    boolean byThen = failing.equals(catcher) || failed < 0 || caught < 0 || failed <= caught;
    return byThen ? Optional.of(failing) : Optional.empty();
  }

  /// Whether `test` passes among `tests`, the full suite, with no mutant in, run as `clean` runs
  /// them: they all pass, or stop at a test listed after it. Otherwise it fails whatever the order,
  /// and isn't order-dependent.
  boolean passesIn(List<String> tests, String test, Supplier<TestWorker.Run> clean) {
    var run = cleanRun(List.copyOf(tests), clean);
    if (run.status() == Status.MISSED) {
      return true;
    }
    if (run.status() != Status.CAUGHT || run.failedTest().isEmpty()) {
      return false;
    }
    int at = tests.indexOf(test);
    return at >= 0 && tests.indexOf(run.failedTest().get()) > at;
  }

  /// The selection's run with no mutant in: the first to ask runs it, and the others wait for it.
  private TestWorker.Run cleanRun(List<String> tests, Supplier<TestWorker.Run> clean) {
    var mine = new CompletableFuture<TestWorker.Run>();
    var theirs = runs.putIfAbsent(tests, mine);
    if (theirs != null) {
      return theirs.join();
    }
    try {
      mine.complete(clean.get());
    } catch (RuntimeException e) {
      mine.completeExceptionally(e);
      throw e;
    }
    return mine.join();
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
