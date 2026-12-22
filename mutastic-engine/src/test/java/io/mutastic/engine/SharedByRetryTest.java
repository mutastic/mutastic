package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.Status;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/// A miss by tests of a class run by its own name since a copy broke it (#411): it runs again in a
/// fresh loader, where the class's static initialiser runs again, and the catch there counts only
/// if its catcher passes fresh with no mutant in.
class SharedByRetryTest {
  private static final List<String> COVERING =
      List.of("demo.PlainTest#adds", "demo.StyleTest$Nested#prints");

  private static SharedByRetry sharing(String... classes) {
    var shared = new SharedByRetry();
    shared.add(Set.of(classes));
    return shared;
  }

  private static TestWorker.Run caughtBy(String test) {
    return new TestWorker.Run(
        Status.CAUGHT,
        Optional.of(test),
        Optional.of("org.opentest4j.AssertionFailedError"),
        Optional.of("assertion"),
        2,
        false,
        Optional.empty(),
        Optional.empty());
  }

  /// A fresh run that answers `run`, counted in `runs`.
  private static Supplier<TestWorker.Run> counted(AtomicInteger runs, TestWorker.Run run) {
    return () -> {
      runs.incrementAndGet();
      return run;
    };
  }

  @Test
  void aMissASharedClassCoversIsCaughtWhereAFreshLoaderCatchesIt() {
    var runs = new AtomicInteger();
    var asked = new ArrayList<String>();
    var fresh =
        sharing("demo.StyleTest")
            .caughtFresh(
                COVERING,
                counted(runs, caughtBy("demo.StyleTest$Nested#prints")),
                test -> asked.add(test));
    assertThat(fresh)
        .map(run -> run.failedTest().orElseThrow())
        .contains("demo.StyleTest$Nested#prints");
    assertThat(runs).hasValue(1);
    assertThat(asked).containsExactly("demo.StyleTest$Nested#prints");
  }

  /// The equivalent mutant of #532's measurements: its catcher fails in a fresh loader with no
  /// mutant in too, so the fresh loader caught it, not the mutant.
  @Test
  void aCatcherThatFailsFreshWithNoMutantCatchesNothing() {
    var runs = new AtomicInteger();
    assertThat(
            sharing("demo.StyleTest")
                .caughtFresh(
                    COVERING,
                    counted(runs, caughtBy("demo.StyleTest$Nested#prints")),
                    test -> false))
        .isEmpty();
    assertThat(runs).hasValue(1);
  }

  @Test
  void aMissTheFreshLoaderMissesToo() {
    var runs = new AtomicInteger();
    assertThat(
            sharing("demo.StyleTest")
                .caughtFresh(
                    COVERING, counted(runs, new TestWorker.Run(Status.MISSED, 2)), test -> true))
        .isEmpty();
    assertThat(runs).hasValue(1);
  }

  /// A fresh run that ends otherwise than in a catch, as one that times out naming its test, is no
  /// catch here: the worker's miss stands.
  @Test
  void aFreshRunThatTimesOutCatchesNothing() {
    var timedOut =
        new TestWorker.Run(
            Status.TIMED_OUT,
            Optional.of("demo.StyleTest$Nested#prints"),
            Optional.empty(),
            Optional.empty(),
            1,
            false,
            Optional.empty(),
            Optional.empty());
    assertThat(
            sharing("demo.StyleTest")
                .caughtFresh(COVERING, counted(new AtomicInteger(), timedOut), test -> true))
        .isEmpty();
  }

  /// Only a shared class's static initialiser runs once in a worker: a miss no such class covers
  /// costs nothing more.
  @Test
  void aMissNoSharedClassCoversRunsNothingMore() {
    var runs = new AtomicInteger();
    assertThat(
            sharing("demo.OtherTest")
                .caughtFresh(
                    COVERING, counted(runs, caughtBy("demo.PlainTest#adds")), test -> true))
        .isEmpty();
    assertThat(runs).hasValue(0);
    assertThat(new SharedByRetry().reaches(COVERING)).isFalse();
  }
}
