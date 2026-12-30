package io.mutastic.engine;

import io.mutastic.api.Status;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/// A worker's trials: before it runs a mutant's tests one by one, it tries some together, as
/// starting the JUnit Platform takes longer than most tests do. Those that pass there have passed,
/// and what else they do there decides nothing. So when the worker hangs or ends in a trial, each
/// test runs on its own, on a new worker.
final class Trials {
  /// What makes `RUN` and `FRESH` run each test on its own, with no trial.
  private static final String EACH = "-EACH";

  /// What becomes of a mutant whose tests hang.
  private enum Hang {
    /// It's timed out.
    DECIDES,
    /// The caller runs the mutant again, which decides, so there's no need to wait a hang out here:
    /// it's one as soon as a test has run for [TestWorker.Budget#together].
    RUNS_AGAIN,
    /// This is that run again: it decides, and there are no trials first.
    DECIDED_ALONE
  }

  /// Runs tests as a command says and says how they went, on a new worker if the last was stopped.
  interface Runs {
    TestWorker.Run result(String command, List<String> tests, TestWorker.Budget budget);
  }

  /// `tests` to run by `command`, within `budget`.
  record Asked(String command, List<String> tests, TestWorker.Budget budget) {
    private TestWorker.Run tried(Runs runs) {
      return runs.result(command, tests, budget);
    }

    private TestWorker.Run each(Runs runs) {
      return runs.result(command + EACH, tests, budget);
    }
  }

  private Hang hang = Hang.DECIDES;

  /// The last run's.
  private TestWorker.@Nullable Deadline deadline;

  /// `workers`, about to run mutants side by side: with more than one, a mutant that hangs runs
  /// again afterwards, [#alone].
  static <W> List<W> sideBySide(List<W> workers, Function<W, Trials> trials) {
    if (workers.size() > 1) {
      workers.forEach(worker -> trials.apply(worker).hang = Hang.RUNS_AGAIN);
    }
    return List.copyOf(workers);
  }

  /// `worker`, about to run again, alone, the mutants that hung side by side.
  static <W> W alone(W worker, Function<W, Trials> trials) {
    trials.apply(worker).hang = Hang.DECIDED_ALONE;
    return worker;
  }

  /// When the wait for the next run ends.
  TestWorker.Deadline deadline(TestWorker.Budget budget) {
    var floor = hang == Hang.RUNS_AGAIN ? budget.together() : Limits.FLOOR;
    var next = new TestWorker.Deadline(budget, floor, System::nanoTime);
    deadline = next;
    return next;
  }

  /// How a mutant's tests go as `runs` runs them; `stage` gives a new worker the mutant.
  TestWorker.Run ofMutant(Asked asked, Runs runs, Runnable stage) {
    if (hang == Hang.DECIDED_ALONE) {
      return asked.each(runs);
    }
    var tried = asked.tried(runs);
    if (!decidesNothing(tried) || (hang == Hang.RUNS_AGAIN && tried.status() == Status.TIMED_OUT)) {
      return tried;
    }
    stage.run();
    return asked.each(runs);
  }

  /// The same with no mutant in, and no trials: it says whether a test that failed among others
  /// fails there without the mutant too, so they run in the order given, one by one. Those tried
  /// together run in JUnit's order, where one that needs another's leavings may find them.
  TestWorker.Run unmutated(Asked asked, Runs runs) {
    return asked.each(runs);
  }

  /// Whether the last run, `ran`, was ended by a trial: in one, or out of time after one, which may
  /// have left too little for the tests on their own.
  private boolean decidesNothing(TestWorker.Run ran) {
    var last = Objects.requireNonNull(deadline);
    return last.trying() || (last.tried() && ran.status() == Status.TIMED_OUT);
  }
}
