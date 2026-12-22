package io.mutastic.engine;

import io.mutastic.api.Status;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.Supplier;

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

  /// Adds `topLevels`, by binary name.
  void add(Collection<String> topLevels) {
    classes.addAll(topLevels);
  }

  /// Whether a test of `covering` is of one of the classes.
  boolean reaches(List<String> covering) {
    return covering.stream().map(OwnNameRetry::topLevel).anyMatch(classes::contains);
  }

  /// For a mutant `covering` missed in the worker: the run of `covering` in a fresh loader
  /// (`fresh`), when they reach one of the classes and it catches the mutant, and its catcher
  /// passes in a fresh loader with no mutant in (`passesWithout`). Empty when the miss stands.
  Optional<TestWorker.Run> caughtFresh(
      List<String> covering, Supplier<TestWorker.Run> fresh, Predicate<String> passesWithout) {
    if (!reaches(covering)) {
      return Optional.empty();
    }
    var run = fresh.get();
    return run.status() == Status.CAUGHT && run.failedTest().filter(passesWithout).isPresent()
        ? Optional.of(run)
        : Optional.empty();
  }
}
