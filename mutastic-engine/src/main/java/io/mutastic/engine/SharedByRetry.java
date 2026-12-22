package io.mutastic.engine;

import io.mutastic.api.Status;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Function;

/// The top-level test classes [OwnNameRetry] runs by their own names since the coverage pass saw a
/// copy break them, and what a miss their tests cover takes to count as caught.
///
/// Such a class is loaded once in each worker, so its static initialiser runs before any mutant,
/// where a copy's ran again for every run. A mutant that only the initialiser reaches is never seen
/// there, as `LifecycleTest` shows, so a miss their tests cover runs again in a fresh loader, where
/// it runs as it ran in a copy. A catch there counts only if the catching test passes in a fresh
/// loader with no mutant in: one that fails there anyway caught nothing.
final class SharedByRetry {
  /// By binary name, added to by the run's first worker and read by them all.
  private final Set<String> classes = ConcurrentHashMap.newKeySet();

  /// The tests' own times, which say how long a test may take.
  private final Coverage coverage;

  SharedByRetry(Coverage coverage) {
    this.coverage = coverage;
  }

  /// Adds `topLevels`, by binary name.
  void add(Collection<String> topLevels) {
    classes.addAll(topLevels);
  }

  /// Whether a test of `covering` is of one of the classes.
  boolean reaches(List<String> covering) {
    return covering.stream().map(OwnNameRetry::topLevel).anyMatch(classes::contains);
  }

  /// What a mutant is judged by: `tested`, its covering tests' run in the worker, unless that
  /// missed it, `covering` reach one of the classes, and their run in a fresh loader (`fresh`)
  /// catches it with a test that passes there with no mutant in (`unmutated`, within a time). Then
  /// that run.
  Tested judged(
      Tested tested,
      List<String> covering,
      Function<List<String>, TestWorker.Run> fresh,
      BiFunction<String, Duration, TestWorker.Run> unmutated) {
    if (tested.run().status() != Status.MISSED || !reaches(covering)) {
      return tested;
    }
    var again = fresh.apply(covering);
    var catcher = again.failedTest().filter(test -> again.status() == Status.CAUGHT);
    return catcher.isPresent() && passesWithout(catcher.get(), unmutated)
        ? new Tested(again, tested.unconfirmed())
        : tested;
  }

  /// Whether `test` passes in a fresh loader with no mutant in.
  private boolean passesWithout(
      String test, BiFunction<String, Duration, TestWorker.Run> unmutated) {
    var timeout = Limits.of(List.of(coverage.timeOf(test)));
    return unmutated.apply(test, timeout).status() == Status.MISSED;
  }
}
