package io.mutastic.engine;

import io.mutastic.api.Listener;
import io.mutastic.api.Project;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

/// Tests that fail the coverage pass every time as renamed copies, run again by their classes' own
/// names: a test that reads its class's name at run time, or hands a class nested in it to code
/// that prints its name, sees the copy's (`DiffResultTest__m1.EmptyClass`), which the class files
/// don't always show ([SharedTests]). One that passes by its own name was broken by the copy, so
/// its class runs by its own name for the rest of the run, as [SharedTests] would have chosen.
///
/// Only a test that failed the pass and its [Reruns] as a copy is tried: one that passes today sees
/// no change. A flaky test isn't taken for one a copy broke: it must pass [#TIMES] times by its own
/// name, its class's other tests with it, and every class shared with it must pass too.
final class OwnNameRetry {
  /// How many times in a row a test must pass by its own name.
  static final int TIMES = Reruns.TIMES;

  /// What the retry asks of the worker that ran the coverage pass, as [TestWorker] has it.
  interface Worker {
    /// The project whose tests it runs.
    Project project();

    /// The test classes it runs by their own names, shared with every worker of the run.
    SharedNames sharedNames();

    /// Ends the running worker JVM, so the next command starts one.
    void close();

    /// The coverage pass of `testClasses`, adding to what `coverage` recorded.
    TestWorker.Baseline cover(
        Map<String, byte[]> instrumented,
        List<String> testClasses,
        Coverage coverage,
        Listener listener);

    /// Whether `test` passes on its own with no mutant in, within `timeout`.
    boolean passes(String test, Duration timeout);
  }

  /// The coverage pass's failures, judged.
  ///
  /// @param flaky passed again as copies, so they're left out
  /// @param stillFailing failed again as copies and by their own names, so the baseline is red
  record Judged(List<String> flaky, List<String> stillFailing) {}

  private final Worker worker;
  private final Map<String, byte[]> instrumented;
  private final Coverage coverage;

  /// The top-level test classes a retry shared, for the mutants' runs.
  private final SharedByRetry shared;

  OwnNameRetry(
      Worker worker, Map<String, byte[]> instrumented, Coverage coverage, SharedByRetry shared) {
    this.worker = worker;
    this.instrumented = instrumented;
    this.coverage = coverage;
    this.shared = shared;
  }

  /// `baseline`'s failures, each run again as a copy (`passesAgain`): those that pass then are
  /// flaky, and of the rest, those that also fail by their own names still fail.
  Judged judged(TestWorker.Baseline baseline, Predicate<String> passesAgain) {
    if (baseline.passed()) {
      return new Judged(List.of(), List.of());
    }
    var failing = Reruns.withoutTheirClasses(baseline.failing());
    var failingAsCopies = failing.stream().filter(passesAgain.negate()).toList();
    var byOwnName = passingByOwnName(failingAsCopies);
    return new Judged(without(failing, byOwnName), without(failingAsCopies, byOwnName));
  }

  private static List<String> without(List<String> tests, List<String> left) {
    return tests.stream().filter(test -> !left.contains(test)).toList();
  }

  /// Of `failing`, the tests that pass once their classes run by their own names. Their classes,
  /// and what [SharedTests] adds with them, run so from then on, and the worker starts again told
  /// so; coverage of the classes shared is taken again, by their own names.
  List<String> passingByOwnName(List<String> failing) {
    var tops = new TreeSet<String>();
    failing.stream().map(OwnNameRetry::topLevel).forEach(tops::add);
    var added = worker.sharedNames().add(worker.project(), tops);
    if (added.isEmpty()) {
      return List.of();
    }
    worker.close();
    int ran = coverage.casesRan();
    int skipped = coverage.casesSkipped();
    var again = worker.cover(instrumented, List.copyOf(added), coverage, result -> {});
    coverage.recordCases(ran, skipped);
    shared.add(added);
    return again.failing().stream().anyMatch(test -> !failing.contains(test))
        ? List.of()
        : passing(failing, added, again.failing());
  }

  /// Of `failing`, those of a class `added` runs by its own name that didn't fail the pass again
  /// (`failingAgain`) and pass every run after it.
  private List<String> passing(List<String> failing, Set<String> added, List<String> failingAgain) {
    var passing = new ArrayList<String>();
    for (var test : failing) {
      if (added.contains(topLevel(test)) && !failingAgain.contains(test) && passesEveryTime(test)) {
        passing.add(test);
      }
    }
    return passing;
  }

  /// Whether `test` passes the rest of [#TIMES] runs by its own name, the coverage pass's being the
  /// first.
  private boolean passesEveryTime(String test) {
    var timeout = Engine.timeoutFor(coverage.timeOf(test));
    for (int attempt = 1; attempt < TIMES; attempt++) {
      if (!worker.passes(test, timeout)) {
        return false;
      }
    }
    return true;
  }

  /// `com.example.FooTest$Inner#bar()` → `com.example.FooTest`.
  static String topLevel(String test) {
    var className = test.split("#", 2)[0];
    int simpleNameStart = className.lastIndexOf('.') + 1;
    return className.substring(0, simpleNameStart)
        + className.substring(simpleNameStart).split("\\$", 2)[0];
  }
}
