package io.mutastic.worker;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.IntConsumer;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;

/// Some of a run's tests run together, in one start of the JUnit Platform, to find which plainly
/// pass there. Starting it takes longer than most tests do: on jcommander a test took 8 ms on its
/// own and 0.6 ms among the others.
///
/// It decides nothing but a pass. JUnit runs the tests in its own order, in one class loader, so a
/// failure here may be another test's doing, and isn't the first the run's order would find: each
/// test that didn't plainly pass runs again on its own, in the run's order, and that says.
final class Trial implements TestExecutionListener {
  private final List<String> tests;
  private final Function<TestIdentifier, String> id;
  private final IntConsumer running;
  private final Set<String> started = new HashSet<>();
  private final Set<String> failed = new HashSet<>();

  /// @param tests the tests that run together, by id
  /// @param id a test's id, the same for each of its cases; a class's is its name
  /// @param running hears each test's place in `tests`, from 1, as it starts, and 0 as it ends, so
  ///   that one that hangs is known, and what JUnit does between tests isn't taken for one
  Trial(List<String> tests, Function<TestIdentifier, String> id, IntConsumer running) {
    this.tests = tests;
    this.id = id;
    this.running = running;
  }

  /// How many tests to run next once `ran` have run: the first on its own, as it often catches the
  /// mutant, then about three times as many as have run, so a catch early in the run's order is
  /// found early and a miss takes few starts.
  static int next(int ran) {
    return 3 * ran + 1;
  }

  @Override
  public void executionStarted(TestIdentifier test) {
    if (test.isTest()) {
      var name = id.apply(test);
      started.add(name);
      running.accept(tests.indexOf(name) + 1);
    }
  }

  @Override
  public void executionFinished(TestIdentifier test, TestExecutionResult result) {
    if (result.getStatus() == TestExecutionResult.Status.FAILED) {
      failed.add(id.apply(test));
    }
    if (test.isTest()) {
      running.accept(0);
    }
  }

  /// The tests that ran and didn't fail; none if anything else did, as a class's teardown does.
  Set<String> passed() {
    if (!tests.containsAll(failed)) {
      return Set.of();
    }
    var passed = new HashSet<>(tests);
    passed.retainAll(started);
    passed.removeAll(failed);
    return passed;
  }
}
