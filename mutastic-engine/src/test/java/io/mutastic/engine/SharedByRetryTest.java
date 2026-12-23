package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.Status;
import java.lang.classfile.ClassFile;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/// A miss by tests of a class run by its own name since a copy broke it (#411): it runs again in a
/// fresh loader, where the class's static initialiser runs again, and the catch there counts only
/// if its catcher passes fresh with no mutant in.
class SharedByRetryTest {
  private static final String CATCHER = "demo.StyleTest$Nested#prints";
  private static final List<String> COVERING = List.of("demo.PlainTest#adds", CATCHER);
  private static final TestWorker.Run MISSED = new TestWorker.Run(Status.MISSED, 2);
  private static final Tested MISS = new Tested(MISSED, Optional.of("demo.FlakyTest#once"));

  /// The fresh loader's runs, as they were asked for.
  private final List<String> ran = new ArrayList<>();

  private static SharedByRetry sharing(String... classes) {
    var coverage = new Coverage(ClassFile.of());
    coverage.recordTest(CATCHER, Duration.ofSeconds(4));
    coverage.recordTest("demo.PlainTest#adds", Duration.ofSeconds(60));
    var shared = new SharedByRetry(coverage);
    shared.add(Set.of(classes));
    return shared;
  }

  private static TestWorker.Run ended(Status status, String test) {
    return new TestWorker.Run(
        status,
        Optional.of(test),
        Optional.of("org.opentest4j.AssertionFailedError"),
        Optional.of("assertion"),
        2,
        false,
        Optional.empty(),
        Optional.empty());
  }

  /// What `classes` shared make of `tested`, where a fresh loader's run against the mutant ends as
  /// `run`, and its run of a test with no mutant in as `without`; each run noted in [#ran].
  private Tested judged(
      Tested tested, TestWorker.Run run, TestWorker.Run without, String... classes) {
    return sharing(classes)
        .judged(
            tested,
            COVERING,
            tests -> {
              ran.add("mutant " + tests);
              return run;
            },
            (test, timeout) -> {
              ran.add("unmutated " + test + " " + timeout);
              return without;
            });
  }

  @Test
  void aMissASharedClassCoversIsCaughtWhereAFreshLoaderCatchesIt() {
    var caught = ended(Status.CAUGHT, CATCHER);
    var tested = judged(MISS, caught, MISSED, "demo.StyleTest");
    assertThat(tested.run()).isSameAs(caught);
    assertThat(tested.unconfirmed()).isEqualTo(MISS.unconfirmed());
    assertThat(ran)
        .containsExactly(
            "mutant " + COVERING,
            "unmutated " + CATCHER + " " + Limits.of(List.of(Duration.ofSeconds(4))));
  }

  /// The equivalent mutant of #532's measurements: its catcher fails in a fresh loader with no
  /// mutant in too, so the fresh loader caught it, not the mutant.
  @Test
  void aCatcherThatFailsFreshWithNoMutantCatchesNothing() {
    var caught = ended(Status.CAUGHT, CATCHER);
    assertThat(judged(MISS, caught, caught, "demo.StyleTest")).isSameAs(MISS);
  }

  @Test
  void aMissTheFreshLoaderMissesToo() {
    assertThat(judged(MISS, MISSED, MISSED, "demo.StyleTest")).isSameAs(MISS);
    assertThat(ran).containsExactly("mutant " + COVERING);
  }

  /// A fresh run that ends otherwise than in a catch, as one that times out naming its test, is no
  /// catch here: the worker's miss stands.
  @Test
  void aFreshRunThatTimesOutCatchesNothing() {
    assertThat(judged(MISS, ended(Status.TIMED_OUT, CATCHER), MISSED, "demo.StyleTest"))
        .isSameAs(MISS);
  }

  /// Only a shared class's static initialiser runs once in a worker: a miss no such class covers
  /// costs nothing more, and neither does a catch.
  @Test
  void onlyAMissASharedClassCoversRunsAgain() {
    var caught = ended(Status.CAUGHT, CATCHER);
    assertThat(judged(MISS, caught, MISSED, "demo.OtherTest")).isSameAs(MISS);
    var aCatch = new Tested(caught, Optional.empty());
    assertThat(judged(aCatch, caught, MISSED, "demo.StyleTest")).isSameAs(aCatch);
    assertThat(ran).isEmpty();
    assertThat(new SharedByRetry(new Coverage(ClassFile.of())).reaches(COVERING)).isFalse();
  }
}
