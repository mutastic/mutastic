package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.OrderDependent;
import io.mutastic.api.Status;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/// What a mutant's tests do with no mutant in, by selection (decision 39).
class OrderChecksTest {
  private static TestWorker.Run passed() {
    return new TestWorker.Run(Status.MISSED, 3);
  }

  private static TestWorker.Run failedAt(String test) {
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

  /// Runs that go as `script` says, one after another, counted in `runs`.
  private static Supplier<TestWorker.Run> scripted(AtomicInteger runs, TestWorker.Run... script) {
    return () -> script[runs.getAndIncrement()];
  }

  /// Checks for a run with a likely flaky test, which run each selection up to 3 times.
  private static OrderChecks sampling() {
    var checks = new OrderChecks();
    checks.sampleFlaky();
    return checks;
  }

  /// In a run with no likely flaky test, a selection runs once with no mutant in: its order is the
  /// same each time, so a second run would say the same (decision 39, as amended in #307).
  @Test
  void aSelectionRunsOnceInARunWithNoFlakyTest() {
    var checks = new OrderChecks();
    var runs = new AtomicInteger();
    var alone = new AtomicInteger();
    var tests = List.of("A#a", "C#c");
    assertThat(checks.failingBy(tests, "C#c", anyTests(scripted(runs, passed(), failedAt("C#c")))))
        .isEmpty();
    assertThat(checks.passesAlone("C#c", scripted(alone, passed(), failedAt("C#c")))).isTrue();
    assertThat(runs).hasValue(1);
    assertThat(alone).hasValue(1);
  }

  /// Only the tests up to the catcher decide its catch, so only they run with no mutant in, and a
  /// run kept for the selection that went as far, or stopped at a failure, answers for a later
  /// catcher without another.
  @Test
  void aSelectionRunsOnlyUpToItsCatcherAndAFurtherRunAnswers() {
    var checks = new OrderChecks();
    var ran = new ArrayList<List<String>>();
    Function<List<String>, TestWorker.Run> clean =
        tests -> {
          ran.add(tests);
          return passed();
        };
    var tests = List.of("A#a", "B#b", "C#c");
    assertThat(checks.failingBy(tests, "B#b", clean)).isEmpty();
    assertThat(checks.failingBy(tests, "A#a", clean)).isEmpty();
    assertThat(checks.failingBy(tests, "C#c", clean)).isEmpty();
    assertThat(checks.failingBy(tests, "B#b", clean)).isEmpty();
    assertThat(ran).containsExactly(List.of("A#a", "B#b"), tests);
    var stopped = new OrderChecks();
    assertThat(stopped.failingBy(tests, "A#a", anyTests(() -> failedAt("A#a")))).hasValue("A#a");
    assertThat(stopped.failingBy(tests, "C#c", anyTests(() -> passed()))).hasValue("A#a");
  }

  /// Tests that passed in order with no mutant in pass so for any selection that starts with them;
  /// one with other tests, or the same in another order, still runs.
  @Test
  void aRunThatPassedAnswersForAnySelectionThatStartsWithItsTests() {
    var checks = new OrderChecks();
    var ran = new ArrayList<List<String>>();
    Function<List<String>, TestWorker.Run> clean =
        tests -> {
          ran.add(tests);
          return passed();
        };
    assertThat(checks.failingBy(List.of("A#a", "B#b", "C#c"), "C#c", clean)).isEmpty();
    assertThat(checks.failingBy(List.of("A#a", "B#b", "C#c", "D#d"), "C#c", clean)).isEmpty();
    assertThat(checks.failingBy(List.of("A#a", "B#b", "D#d"), "B#b", clean)).isEmpty();
    assertThat(ran).hasSize(1);
    assertThat(checks.failingBy(List.of("A#a", "C#c"), "C#c", clean)).isEmpty();
    assertThat(checks.failingBy(List.of("B#b", "A#a"), "A#a", clean)).isEmpty();
    assertThat(checks.failingBy(List.of("A#a", "B#b", "C#c", "D#d"), "D#d", clean)).isEmpty();
    assertThat(ran).hasSize(4);
  }

  /// A run that failed says nothing of another selection, which may not list the test that did.
  @Test
  void aRunThatFailedAnswersOnlyForItsOwnSelection() {
    var checks = new OrderChecks();
    var tests = List.of("A#a", "B#b", "C#c");
    assertThat(checks.failingBy(tests, "C#c", anyTests(() -> failedAt("B#b")))).hasValue("B#b");
    assertThat(checks.failingBy(List.of("A#a", "C#c"), "A#a", anyTests(() -> passed()))).isEmpty();
  }

  /// With a likely flaky test, each run that passed counts once towards the number a selection
  /// needs, whichever selection it was.
  @Test
  void aSelectionSampledRunsOnlyWhatOthersHaveNot() {
    var checks = sampling();
    var runs = new AtomicInteger();
    var script = scripted(runs, passed(), passed(), passed());
    assertThat(checks.failingBy(List.of("A#a", "B#b"), "B#b", anyTests(script))).isEmpty();
    assertThat(checks.failingBy(List.of("A#a", "C#c"), "A#a", anyTests(script))).isEmpty();
    assertThat(runs).hasValue(OrderChecks.CLEAN_RUNS);
  }

  /// `run`, whatever tests it's given.
  private static Function<List<String>, TestWorker.Run> anyTests(Supplier<TestWorker.Run> run) {
    return tests -> run.get();
  }

  @Test
  void aTestThatFailsThereOnlySometimesIsRunAgainUntilItDoes() {
    var checks = sampling();
    var runs = new AtomicInteger();
    assertThat(
            checks.failingBy(
                List.of("A#a", "B#b", "C#c"),
                "C#c",
                anyTests(scripted(runs, passed(), passed(), failedAt("C#c")))))
        .contains("C#c");
    assertThat(runs).hasValue(OrderChecks.CLEAN_RUNS);
  }

  @Test
  void aSelectionThatPassesEachTimeIsRunThatOftenAndNoMore() {
    var checks = sampling();
    var runs = new AtomicInteger();
    var tests = List.of("A#a", "C#c");
    var script = scripted(runs, passed(), passed(), passed());
    assertThat(checks.failingBy(tests, "C#c", anyTests(script))).isEmpty();
    assertThat(checks.failingBy(tests, "C#c", anyTests(script))).isEmpty();
    assertThat(runs).hasValue(OrderChecks.CLEAN_RUNS);
  }

  @Test
  void aTestPassesInTheSuiteOnlyIfItPassesThereEachTime() {
    var checks = sampling();
    var runs = new AtomicInteger();
    assertThat(
            checks.passesIn(
                List.of("A#a", "C#c"), "C#c", scripted(runs, passed(), failedAt("C#c"))))
        .isFalse();
    assertThat(runs).hasValue(2);
  }

  @Test
  void aTestPassesAloneOnlyIfItPassesEachTime() {
    var checks = sampling();
    var runs = new AtomicInteger();
    assertThat(checks.passesAlone("C#c", scripted(runs, passed(), passed(), passed()))).isTrue();
    assertThat(runs).hasValue(OrderChecks.CLEAN_RUNS);
    assertThat(checks.passesAlone("D#d", () -> failedAt("D#d"))).isFalse();
  }

  @Test
  void aSelectionRunsOnceWithNoMutantInHoweverManyAsk() {
    var checks = new OrderChecks();
    var runs = new AtomicInteger();
    var tests = List.of("A#a", "C#c");
    for (int i = 0; i < 3; i++) {
      assertThat(
              checks.failingBy(
                  tests,
                  "C#c",
                  anyTests(() -> {
                    runs.incrementAndGet();
                    return failedAt("C#c");
                  })))
          .contains("C#c");
    }
    assertThat(runs).hasValue(1);
  }

  @Test
  void aCatchStandsWhenTheSelectionPassesOrFailsOnlyAfterIt() {
    var checks = new OrderChecks();
    assertThat(checks.failingBy(List.of("A#a", "C#c"), "C#c", anyTests(OrderChecksTest::passed)))
        .isEmpty();
    assertThat(checks.failingBy(List.of("A#a", "B#b"), "A#a", anyTests(() -> failedAt("B#b"))))
        .isEmpty();
    assertThat(
            checks.failingBy(
                List.of("D#d", "E#e"),
                "D#d",
                anyTests(() -> new TestWorker.Run(Status.TIMED_OUT, 2))))
        .isEmpty();
  }

  @Test
  void aTestFailingBeforeTheCatchOrUnlistedTakesItBack() {
    var checks = new OrderChecks();
    assertThat(checks.failingBy(List.of("A#a", "C#c"), "C#c", anyTests(() -> failedAt("A#a"))))
        .contains("A#a");
    assertThat(
            checks.failingBy(List.of("A#a", "B#b"), "B#b", anyTests(() -> failedAt("demo.Whole"))))
        .contains("demo.Whole");
  }

  @Test
  void aTestPassesInTheSuiteUnlessItFailsThereOrBeforeIt() {
    var checks = new OrderChecks();
    assertThat(checks.passesIn(List.of("A#a", "B#b", "C#c"), "C#c", OrderChecksTest::passed))
        .isTrue();
    assertThat(checks.passesIn(List.of("C#c", "D#d"), "C#c", () -> failedAt("D#d"))).isTrue();
    assertThat(checks.passesIn(List.of("C#c", "E#e"), "C#c", () -> failedAt("C#c"))).isFalse();
    assertThat(checks.passesIn(List.of("F#f", "C#c"), "C#c", () -> failedAt("F#f"))).isFalse();
    assertThat(
            checks.passesIn(
                List.of("G#g", "C#c"), "C#c", () -> new TestWorker.Run(Status.TIMED_OUT, 2)))
        .isFalse();
  }

  @Test
  void eachTestIsNamedOnceWithTheTestsBeforeItAndItsMutantsInOrder() {
    var checks = new OrderChecks();
    checks.name("C#c", List.of("A#a", "B#b", "C#c"), "m2");
    checks.name("C#c", List.of("A#a", "C#c"), "m1");
    checks.name("A#a", List.of("A#a", "C#c"), "m3");
    assertThat(checks.named(List.of("m1", "m2", "m3")))
        .containsExactly(
            new OrderDependent("A#a", List.of("C#c"), List.of("m3")),
            new OrderDependent("C#c", List.of("A#a", "B#b"), List.of("m1", "m2")));
  }
}
