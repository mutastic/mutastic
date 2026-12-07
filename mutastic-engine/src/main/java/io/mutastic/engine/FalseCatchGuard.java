package io.mutastic.engine;

import io.mutastic.api.LeftFiles;
import io.mutastic.api.Listener;
import io.mutastic.api.Mutant;
import io.mutastic.api.MutantResult;
import io.mutastic.api.Status;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/// After every mutant has its result, each test that caught one runs again, once, on the unmutated
/// code: on its own, in a new worker, as a worker started part-way through a run is, and after the
/// mutants, once the workers that ran them and what their tests started have gone, so what the run
/// left outside them (a file, a database row) is still there and nothing else is. A test that fails
/// there didn't need a mutant to fail, so its catches weren't the mutants' doing.
///
/// Its catches don't count: it's left out, as a flaky test is, and each mutant it reached runs
/// again on the same worker, where the other covering tests decide, so no result rests on it; one
/// no other test reaches names the tests it was left without (decision 80). A test those runs newly
/// find catching is checked the same way. A test's catch rests on that test alone, as a mutant's
/// tests stop at the first failure, so only the tests that caught are checked: a healthy run costs
/// one run of each.
///
/// A test that fails only in a worker that has run other mutants (a static a mutant left changed)
/// passes here, in a worker that hasn't; what [ClassesToWarm] does keeps the commonest of those, a
/// static initialiser run with a mutant in, from happening.
///
/// A test that fails only for what earlier runs left in the working directory (a file, a database's
/// row in one) runs once more in a clean copy of it, without those files (decision 79). Passing
/// there, it isn't one that fails on its own and doesn't stop the run passing, but its catches
/// still don't count: once the files made it fail, it failed with a mutant in as without one, and
/// those catches stood only for this guard to judge.
final class FalseCatchGuard {
  /// `[engine:junit-jupiter]/[class:com.example.ATest]/[nested-class:Inner]`: a class that failed
  /// as a whole, reported by its unique id.
  private static final Pattern CLASS_ID =
      Pattern.compile("\\[class:(?<outer>[^\\]]+)\\](?<nested>(/\\[nested-class:[^\\]]+\\])*)$");

  private static final Pattern NESTED = Pattern.compile("\\[nested-class:(?<name>[^\\]]+)\\]");

  /// What progress calls this, as it goes.
  static final String STEP = "running each catching test on the unmutated code";

  /// What progress calls running again what such a test reached, as it goes: a step of its own,
  /// counted, as it can take hours where the check of the tests took minutes.
  static final String AGAIN_STEP = "running again what each test that fails on its own reached";

  /// Runs a mutant again, against the tests coverage still has.
  @FunctionalInterface
  interface Rerun {
    MutantResult run(Mutant mutant, TestWorker worker);
  }

  /// A new worker started in a clean copy of the working directory, and the files the copy left
  /// out; closing it stops the worker and deletes the copy.
  record CleanCopy(TestWorker worker, List<String> leftOut, WorkerTemp directory)
      implements AutoCloseable {
    @Override
    public void close() {
      worker.close();
      directory.delete();
    }
  }

  /// The results, with each mutant a test that fails alone reached run again without it; each such
  /// test, by the exception it failed with on its own; the mutants run again, by test; and each
  /// test that failed only for the files earlier runs left, with them.
  record Guarded(
      List<MutantResult> results,
      Map<String, String> failingAlone,
      Map<String, List<String>> rerun,
      List<LeftFiles> leftFiles) {}

  private final Coverage coverage;
  private final Supplier<TestWorker> newWorker;
  private final Rerun rerun;
  private final Supplier<Optional<CleanCopy>> cleanCopies;

  /// `newWorker` makes the worker the tests run again on, used only once one has to; `rerun` runs a
  /// mutant whose catch was false again, on it; `cleanCopies` makes a clean copy of the working
  /// directory with a worker in it, none when nothing there changed since the run began.
  FalseCatchGuard(
      Coverage coverage,
      Supplier<TestWorker> newWorker,
      Rerun rerun,
      Supplier<Optional<CleanCopy>> cleanCopies) {
    this.coverage = coverage;
    this.newWorker = newWorker;
    this.rerun = rerun;
    this.cleanCopies = cleanCopies;
  }

  /// A guard that makes no clean copy: every test that fails on its own after the mutants does.
  FalseCatchGuard(Coverage coverage, Supplier<TestWorker> newWorker, Rerun rerun) {
    this(coverage, newWorker, rerun, Optional::empty);
  }

  Guarded check(List<MutantResult> results, Listener listener) {
    var current = new ArrayList<>(results);
    var found = new Batch();
    var checked = new HashSet<String>();
    var rerunBy = new LinkedHashMap<String, List<String>>();
    try (var worker = new LazyWorker(newWorker)) {
      for (var toCheck = unchecked(current, checked);
          !toCheck.isEmpty();
          toCheck = unchecked(current, checked)) {
        checked.addAll(toCheck);
        var batch = failingUnmutated(toCheck, worker.get(), listener);
        if (batch.isEmpty()) {
          break;
        }
        found.add(batch);
        rerunBy.putAll(runAgainWithout(batch, current, worker, listener));
      }
    }
    return new Guarded(current, found.failing(), rerunBy, leftFiles(found.left(), rerunBy));
  }

  /// Each mutant `batch`'s tests reached, run again without them in place in `results`: a catch one
  /// of them made is marked false, and a mutant no other test reaches names them (decision 80). The
  /// mutants run again, by test.
  private Map<String, List<String>> runAgainWithout(
      Batch batch, List<MutantResult> results, LazyWorker worker, Listener listener) {
    return new WithoutTests(
            coverage, mutant -> rerun.run(mutant, worker.get()), listener, AGAIN_STEP)
        .runAgain(
            batch.tests(),
            results,
            MutantResult::withFalseCatchBy,
            MutantResult::withCoveredOnlyBy);
  }

  /// Each test that failed only for the files earlier runs left, with them and the mutants run
  /// again without it.
  private static List<LeftFiles> leftFiles(
      Map<String, Left> left, Map<String, List<String>> rerunBy) {
    return left.entrySet().stream()
        .map(
            each ->
                new LeftFiles(
                    each.getKey(),
                    each.getValue().files(),
                    each.getValue().failure(),
                    rerunBy.getOrDefault(each.getKey(), List.of())))
        .toList();
  }

  /// What a test that passed in a clean copy failed with in the working directory, and the files
  /// the copy left out.
  private record Left(List<String> files, String failure) {}

  /// Tests found failing on the unmutated code, each with the exception it failed with, and those
  /// among them that passed in a clean copy of the working directory (decision 79), in the order
  /// they were checked.
  private record Batch(Map<String, String> failing, Map<String, Left> left) {
    Batch() {
      this(new LinkedHashMap<>(), new LinkedHashMap<>());
    }

    boolean isEmpty() {
      return failing.isEmpty() && left.isEmpty();
    }

    void add(Batch other) {
      failing.putAll(other.failing);
      left.putAll(other.left);
    }

    /// Every test in it, to run the mutants they reached again without.
    Set<String> tests() {
      var tests = new LinkedHashSet<>(failing.keySet());
      tests.addAll(left.keySet());
      return tests;
    }
  }

  /// The tests that caught a mutant and haven't been checked, fastest first, as a mutant's run
  /// orders them.
  private List<String> unchecked(List<MutantResult> results, Set<String> checked) {
    return results.stream()
        .filter(result -> result.status() == Status.CAUGHT)
        .flatMap(result -> result.caughtBy().stream())
        .filter(test -> !checked.contains(test))
        .distinct()
        .sorted(
            Comparator.comparing((String test) -> coverage.timeOf(test))
                .thenComparing(Comparator.naturalOrder()))
        .toList();
  }

  /// Each of `tests` that fails on the unmutated code, with the exception it failed with, and those
  /// that pass in a clean copy of the working directory (decision 79).
  private Batch failingUnmutated(List<String> tests, TestWorker worker, Listener listener) {
    var batch = new Batch();
    for (int index = 0; index < tests.size(); index++) {
      listener.checking(STEP, index, tests.size());
      var test = tests.get(index);
      // Without a runnable, nothing can run it again: no evidence either way.
      runnable(test).ifPresent(runnable -> judge(test, runnable, worker, batch));
    }
    listener.checking(STEP, tests.size(), tests.size());
    return batch;
  }

  /// Runs `test`, selected as `runnable`, on the unmutated code, and puts it in `batch` if it fails
  /// there: as failing, or as left when it passes in a clean copy.
  private void judge(String test, String runnable, TestWorker worker, Batch batch) {
    var timeout =
        Engine.timeoutFor(test.contains("#") ? coverage.timeOf(test) : coverage.timeOfEveryTest());
    var run = worker.unmutated(runnable, timeout);
    // In the worker's loader a static another test set is still set, so a failure there is
    // checked again in a loader of its own (decision 39), and only a second failure counts. The
    // fresh run can't stand alone: there Spring's cached context holds the old loader's beans,
    // and every test that injects one fails.
    if (failed(run)) {
      run = worker.unmutatedFresh(runnable, timeout);
    }
    if (!failed(run)) {
      return;
    }
    var failure = run.failure();
    var cleanly = passesInACleanCopy(runnable, timeout);
    if (cleanly.isPresent()) {
      batch
          .left()
          .put(test, new Left(cleanly.get(), failure.map(FalseCatchGuard::outermost).orElse("")));
    } else {
      batch.failing().put(test, failure.orElse("an unknown exception"));
    }
  }

  /// The files a clean copy of the working directory left out, when `test` passes there, run as the
  /// guard runs it: in the worker's loader, then in one of its own if that fails. Empty when it
  /// fails there too, runs out of time, or there's no clean copy to make.
  private Optional<List<String>> passesInACleanCopy(String test, java.time.Duration timeout) {
    var made = cleanCopies.get();
    if (made.isEmpty()) {
      return Optional.empty();
    }
    try (var copy = made.get()) {
      var run = copy.worker().unmutated(test, timeout);
      if (run.status() != Status.MISSED) {
        run = copy.worker().unmutatedFresh(test, timeout);
      }
      return run.status() == Status.MISSED ? Optional.of(copy.leftOut()) : Optional.empty();
    }
  }

  /// The exception a failure chain, `a.B>c.D`, starts with.
  private static String outermost(String chain) {
    int cause = chain.indexOf('>');
    return cause < 0 ? chain : chain.substring(0, cause);
  }

  /// Whether a run on the unmutated code is evidence that the test fails there: a failure. Running
  /// out of time isn't, as load can do that, and nor is a port in use, which something else may
  /// hold.
  private static boolean failed(TestWorker.Run run) {
    return run.status() == Status.CAUGHT && !run.portClash();
  }

  /// How the worker selects `test`: a method as it is, a class that failed as a whole by its name.
  static Optional<String> runnable(String test) {
    if (test.contains("#") || !test.contains("[")) {
      return Optional.of(test);
    }
    var matcher = CLASS_ID.matcher(test);
    if (!matcher.find()) {
      return Optional.empty();
    }
    var name = new StringBuilder(matcher.group("outer"));
    var nested = NESTED.matcher(matcher.group("nested"));
    while (nested.find()) {
      name.append('$').append(nested.group("name"));
    }
    return Optional.of(name.toString());
  }
}
