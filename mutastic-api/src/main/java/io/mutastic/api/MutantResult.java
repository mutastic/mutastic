package io.mutastic.api;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/// One mutant's outcome.
///
/// @param coveredBy the tests that reach the mutant's line, as they're listed: the mutant's own
///   test class's (`PricingTest`'s, and its nested classes', for `Pricing`) first, as the tests
///   most about its code, then the rest, each by name. Not the order they ran in, fastest first,
///   which is measured afresh each run and moves with the machine's load: a card is compared across
///   runs, kept in the docs and read by agents, so what it lists mustn't. The first is where a
///   suggested test goes.
/// @param caughtBy the test that failed, if one did
/// @param failure what it failed with: the exception's class, or `exit: 2` when the code it ran
///   ended the JVM with that status
/// @param failureOrigin where that came from: `assertion` (a check failed), `test` (the test's own
///   code threw), `code` (the code under test threw), `unknown` (no frame of the stack trace is in
///   the tests or the code: a framework or the JDK threw) or `exit` (the code it ran ended the JVM)
/// @param testsRun how many covering tests ran before the result was known
/// @param unconfirmed a test whose catch didn't repeat when run again, if catches were confirmed
/// @param inputs the whole numbers the covering tests passed to the mutant's method, by parameter
///   name: what the tests tried, so what they didn't is plain
/// @param suggestion a call whose result the mutant changes, for a missed mutant, if one was found
/// @param falseCatchBy a test that failed against the mutant, then failed on the unmutated code too
///   when run again after the mutants, so its catch wasn't the mutant's: the mutant ran again
///   without it, and this result is what the other covering tests made of it
/// @param caughtByAll with `--kill-matrix`, every covering test that catches it, in the order they
///   ran, the first being `caughtBy`; empty otherwise
/// @param caughtCase the case of `caughtBy` that failed, when it runs a table of cases: evidence of
///   this run, as its index moves when a case is added before it
/// @param caughtInput the input the property test `caughtBy` failed on, on one line as its
///   framework prints it (`Arg 0: 18`), when a property caught it and its framework names one:
///   evidence of this run, as another seed draws others
/// @param flakyCatchBy a test the run named likely flaky that had caught the mutant, so its catch
///   doesn't count: the mutant ran again without it, and this result is what the other covering
///   tests made of it (decision 27). [#falseCatchBy] instead when the test failed on its own.
/// @param duplicateClassBy a test that failed against the mutant only on a class the JVM refused as
///   defined twice, which the worker's class loaders cause and the build never sees: that failure
///   judged nothing, so it isn't a catch, and the mutant's other covering tests decide it (decision
///   30)
/// @param ceiling for a mutant timed out at the ceiling, the most one mutant's tests may take in
///   all (`timeout-ceiling:`, decision 26), that ceiling: its tests ran for it and were stopped,
///   rather than stopping finishing within their own limits. Empty otherwise.
/// @param limit for a timed-out mutant, the limit its tests were stopped at: the group's, a test's
///   own when they ran one at a time, or what was left under the ceiling. Beside [#took], it tells
///   a mutant stopped at its limit from one whose run went on far past it. Empty otherwise.
/// @param coveredOnlyBy for a mutant not covered only because the tests that reached it were left
///   out for failing with no mutant in, on their own or for the files earlier runs left: those
///   tests, sorted. Empty otherwise (decision 80).
/// @param caughtByDisplayName the name `caughtBy`'s framework shows for it, where the test's code
///   gives one: JUnit's `@DisplayName` on its method, or a TestNG `@Test`'s `description`, as the
///   code gives it. Empty for a name the framework makes itself, and when nothing caught it
///   (decision 83). `caughtBy` names the test as before, so what keys on it is unchanged.
@Internal
public record MutantResult(
    Mutant mutant,
    Status status,
    List<String> coveredBy,
    Optional<String> caughtBy,
    Optional<String> failure,
    Optional<String> failureOrigin,
    int testsRun,
    Optional<String> unconfirmed,
    java.util.Map<String, List<Long>> inputs,
    Optional<Suggestion> suggestion,
    Duration took,
    Optional<String> falseCatchBy,
    List<String> caughtByAll,
    Optional<TestCase> caughtCase,
    Optional<String> caughtInput,
    Optional<String> flakyCatchBy,
    Optional<String> duplicateClassBy,
    Optional<Duration> ceiling,
    Optional<Duration> limit,
    List<String> coveredOnlyBy,
    Optional<String> caughtByDisplayName) {

  /// Lists `coveredBy` with the mutant's own test class's tests first, then by name; copies
  /// `inputs` in its order and `caughtByAll`; sorts `coveredOnlyBy`.
  public MutantResult {
    coveredBy = listed(mutant, coveredBy);
    inputs = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(inputs));
    caughtByAll = List.copyOf(caughtByAll);
    coveredOnlyBy = coveredOnlyBy.stream().sorted().toList();
  }

  /// A result whose catcher, if it has one, has no display name its code gives it.
  public MutantResult(
      Mutant mutant,
      Status status,
      List<String> coveredBy,
      Optional<String> caughtBy,
      Optional<String> failure,
      Optional<String> failureOrigin,
      int testsRun,
      Optional<String> unconfirmed,
      java.util.Map<String, List<Long>> inputs,
      Optional<Suggestion> suggestion,
      Duration took,
      Optional<String> falseCatchBy,
      List<String> caughtByAll,
      Optional<TestCase> caughtCase,
      Optional<String> caughtInput,
      Optional<String> flakyCatchBy,
      Optional<String> duplicateClassBy,
      Optional<Duration> ceiling,
      Optional<Duration> limit,
      List<String> coveredOnlyBy) {
    this(
        mutant,
        status,
        coveredBy,
        caughtBy,
        failure,
        failureOrigin,
        testsRun,
        unconfirmed,
        inputs,
        suggestion,
        took,
        falseCatchBy,
        caughtByAll,
        caughtCase,
        caughtInput,
        flakyCatchBy,
        duplicateClassBy,
        ceiling,
        limit,
        coveredOnlyBy,
        Optional.empty());
  }

  /// A result not left without a covering test by tests that fail with no mutant in.
  public MutantResult(
      Mutant mutant,
      Status status,
      List<String> coveredBy,
      Optional<String> caughtBy,
      Optional<String> failure,
      Optional<String> failureOrigin,
      int testsRun,
      Optional<String> unconfirmed,
      java.util.Map<String, List<Long>> inputs,
      Optional<Suggestion> suggestion,
      Duration took,
      Optional<String> falseCatchBy,
      List<String> caughtByAll,
      Optional<TestCase> caughtCase,
      Optional<String> caughtInput,
      Optional<String> flakyCatchBy,
      Optional<String> duplicateClassBy,
      Optional<Duration> ceiling,
      Optional<Duration> limit) {
    this(
        mutant,
        status,
        coveredBy,
        caughtBy,
        failure,
        failureOrigin,
        testsRun,
        unconfirmed,
        inputs,
        suggestion,
        took,
        falseCatchBy,
        caughtByAll,
        caughtCase,
        caughtInput,
        flakyCatchBy,
        duplicateClassBy,
        ceiling,
        limit,
        List.of());
  }

  /// A result with no limit it was stopped at: not timed out, or from before limits were kept.
  public MutantResult(
      Mutant mutant,
      Status status,
      List<String> coveredBy,
      Optional<String> caughtBy,
      Optional<String> failure,
      Optional<String> failureOrigin,
      int testsRun,
      Optional<String> unconfirmed,
      java.util.Map<String, List<Long>> inputs,
      Optional<Suggestion> suggestion,
      Duration took,
      Optional<String> falseCatchBy,
      List<String> caughtByAll,
      Optional<TestCase> caughtCase,
      Optional<String> caughtInput,
      Optional<String> flakyCatchBy,
      Optional<String> duplicateClassBy,
      Optional<Duration> ceiling) {
    this(
        mutant,
        status,
        coveredBy,
        caughtBy,
        failure,
        failureOrigin,
        testsRun,
        unconfirmed,
        inputs,
        suggestion,
        took,
        falseCatchBy,
        caughtByAll,
        caughtCase,
        caughtInput,
        flakyCatchBy,
        duplicateClassBy,
        ceiling,
        Optional.empty());
  }

  /// A result not stopped at the ceiling.
  public MutantResult(
      Mutant mutant,
      Status status,
      List<String> coveredBy,
      Optional<String> caughtBy,
      Optional<String> failure,
      Optional<String> failureOrigin,
      int testsRun,
      Optional<String> unconfirmed,
      java.util.Map<String, List<Long>> inputs,
      Optional<Suggestion> suggestion,
      Duration took,
      Optional<String> falseCatchBy,
      List<String> caughtByAll,
      Optional<TestCase> caughtCase,
      Optional<String> caughtInput,
      Optional<String> flakyCatchBy,
      Optional<String> duplicateClassBy) {
    this(
        mutant,
        status,
        coveredBy,
        caughtBy,
        failure,
        failureOrigin,
        testsRun,
        unconfirmed,
        inputs,
        suggestion,
        took,
        falseCatchBy,
        caughtByAll,
        caughtCase,
        caughtInput,
        flakyCatchBy,
        duplicateClassBy,
        Optional.empty());
  }

  /// A result no test failed against only on a class defined twice.
  public MutantResult(
      Mutant mutant,
      Status status,
      List<String> coveredBy,
      Optional<String> caughtBy,
      Optional<String> failure,
      Optional<String> failureOrigin,
      int testsRun,
      Optional<String> unconfirmed,
      java.util.Map<String, List<Long>> inputs,
      Optional<Suggestion> suggestion,
      Duration took,
      Optional<String> falseCatchBy,
      List<String> caughtByAll,
      Optional<TestCase> caughtCase,
      Optional<String> caughtInput,
      Optional<String> flakyCatchBy) {
    this(
        mutant,
        status,
        coveredBy,
        caughtBy,
        failure,
        failureOrigin,
        testsRun,
        unconfirmed,
        inputs,
        suggestion,
        took,
        falseCatchBy,
        caughtByAll,
        caughtCase,
        caughtInput,
        flakyCatchBy,
        Optional.empty());
  }

  /// A result whose catch no test named likely flaky took away.
  public MutantResult(
      Mutant mutant,
      Status status,
      List<String> coveredBy,
      Optional<String> caughtBy,
      Optional<String> failure,
      Optional<String> failureOrigin,
      int testsRun,
      Optional<String> unconfirmed,
      java.util.Map<String, List<Long>> inputs,
      Optional<Suggestion> suggestion,
      Duration took,
      Optional<String> falseCatchBy,
      List<String> caughtByAll,
      Optional<TestCase> caughtCase,
      Optional<String> caughtInput) {
    this(
        mutant,
        status,
        coveredBy,
        caughtBy,
        failure,
        failureOrigin,
        testsRun,
        unconfirmed,
        inputs,
        suggestion,
        took,
        falseCatchBy,
        caughtByAll,
        caughtCase,
        caughtInput,
        Optional.empty());
  }

  /// A result that names no input: no property caught it, or its framework named none.
  public MutantResult(
      Mutant mutant,
      Status status,
      List<String> coveredBy,
      Optional<String> caughtBy,
      Optional<String> failure,
      Optional<String> failureOrigin,
      int testsRun,
      Optional<String> unconfirmed,
      java.util.Map<String, List<Long>> inputs,
      Optional<Suggestion> suggestion,
      Duration took,
      Optional<String> falseCatchBy,
      List<String> caughtByAll,
      Optional<TestCase> caughtCase) {
    this(
        mutant,
        status,
        coveredBy,
        caughtBy,
        failure,
        failureOrigin,
        testsRun,
        unconfirmed,
        inputs,
        suggestion,
        took,
        falseCatchBy,
        caughtByAll,
        caughtCase,
        Optional.empty());
  }

  /// A result that names no case: its catcher, if it has one, runs no table of them.
  public MutantResult(
      Mutant mutant,
      Status status,
      List<String> coveredBy,
      Optional<String> caughtBy,
      Optional<String> failure,
      Optional<String> failureOrigin,
      int testsRun,
      Optional<String> unconfirmed,
      java.util.Map<String, List<Long>> inputs,
      Optional<Suggestion> suggestion,
      Duration took,
      Optional<String> falseCatchBy,
      List<String> caughtByAll) {
    this(
        mutant,
        status,
        coveredBy,
        caughtBy,
        failure,
        failureOrigin,
        testsRun,
        unconfirmed,
        inputs,
        suggestion,
        took,
        falseCatchBy,
        caughtByAll,
        Optional.empty());
  }

  /// A result without every catcher: the run stopped at the first.
  public MutantResult(
      Mutant mutant,
      Status status,
      List<String> coveredBy,
      Optional<String> caughtBy,
      Optional<String> failure,
      Optional<String> failureOrigin,
      int testsRun,
      Optional<String> unconfirmed,
      java.util.Map<String, List<Long>> inputs,
      Optional<Suggestion> suggestion,
      Duration took,
      Optional<String> falseCatchBy) {
    this(
        mutant,
        status,
        coveredBy,
        caughtBy,
        failure,
        failureOrigin,
        testsRun,
        unconfirmed,
        inputs,
        suggestion,
        took,
        falseCatchBy,
        List.of());
  }

  /// A result whose catch, if it has one, stands.
  public MutantResult(
      Mutant mutant,
      Status status,
      List<String> coveredBy,
      Optional<String> caughtBy,
      Optional<String> failure,
      Optional<String> failureOrigin,
      int testsRun,
      Optional<String> unconfirmed,
      java.util.Map<String, List<Long>> inputs,
      Optional<Suggestion> suggestion,
      Duration took) {
    this(
        mutant,
        status,
        coveredBy,
        caughtBy,
        failure,
        failureOrigin,
        testsRun,
        unconfirmed,
        inputs,
        suggestion,
        took,
        Optional.empty());
  }

  /// `mutant`, which no test reaches: no tests ran.
  public static MutantResult notCovered(Mutant mutant) {
    return new MutantResult(
        mutant,
        Status.NOT_COVERED,
        List.of(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        0,
        Optional.empty(),
        java.util.Map.of(),
        Optional.empty(),
        Duration.ZERO);
  }

  /// `mutant`, skipped: it never ran.
  public static MutantResult skipped(Mutant mutant) {
    return new MutantResult(
        mutant,
        Status.SKIPPED,
        List.of(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        0,
        Optional.empty(),
        java.util.Map.of(),
        Optional.empty(),
        Duration.ZERO);
  }

  private static List<String> listed(Mutant mutant, List<String> tests) {
    var ownTestClass = mutant.binaryName() + "Test";
    return tests.stream()
        .sorted(
            java.util.Comparator.comparing((String test) ->
                    !test.startsWith(ownTestClass + "#") && !test.startsWith(ownTestClass + "$"))
                .thenComparing(java.util.Comparator.naturalOrder()))
        .toList();
  }

  /// The same result, reached by `tests` too: another run's, over the same mutant.
  public MutantResult alsoCoveredBy(List<String> tests) {
    var all = new java.util.LinkedHashSet<>(coveredBy);
    all.addAll(tests);
    return reachedBy(List.copyOf(all));
  }

  /// The same result, reached by `tests`.
  private MutantResult reachedBy(List<String> tests) {
    return new MutantResult(
        mutant,
        status,
        tests,
        caughtBy,
        failure,
        failureOrigin,
        testsRun,
        unconfirmed,
        inputs,
        suggestion,
        took,
        falseCatchBy,
        caughtByAll,
        caughtCase,
        caughtInput,
        flakyCatchBy,
        duplicateClassBy,
        ceiling,
        limit,
        coveredOnlyBy,
        caughtByDisplayName);
  }

  /// The same result with a suggested test.
  public MutantResult withSuggestion(Optional<Suggestion> found) {
    return new MutantResult(
        mutant,
        status,
        coveredBy,
        caughtBy,
        failure,
        failureOrigin,
        testsRun,
        unconfirmed,
        inputs,
        found,
        took,
        falseCatchBy,
        caughtByAll,
        caughtCase,
        caughtInput,
        flakyCatchBy,
        duplicateClassBy,
        ceiling,
        limit,
        coveredOnlyBy,
        caughtByDisplayName);
  }

  /// The same result, its catch by `test` found false: the mutant's result without that test.
  public MutantResult withFalseCatchBy(String test) {
    return new MutantResult(
        mutant,
        status,
        coveredBy,
        caughtBy,
        failure,
        failureOrigin,
        testsRun,
        unconfirmed,
        inputs,
        suggestion,
        took,
        Optional.of(test),
        caughtByAll,
        caughtCase,
        caughtInput,
        flakyCatchBy,
        duplicateClassBy,
        ceiling,
        limit,
        coveredOnlyBy,
        caughtByDisplayName);
  }

  /// The same result, with every covering test that catches it (`--kill-matrix`).
  public MutantResult withCaughtByAll(List<String> tests) {
    return new MutantResult(
        mutant,
        status,
        coveredBy,
        caughtBy,
        failure,
        failureOrigin,
        testsRun,
        unconfirmed,
        inputs,
        suggestion,
        took,
        falseCatchBy,
        tests,
        caughtCase,
        caughtInput,
        flakyCatchBy,
        duplicateClassBy,
        ceiling,
        limit,
        coveredOnlyBy,
        caughtByDisplayName);
  }

  /// The same result, naming the case of its catcher that failed.
  public MutantResult withCaughtCase(Optional<TestCase> failed) {
    return new MutantResult(
        mutant,
        status,
        coveredBy,
        caughtBy,
        failure,
        failureOrigin,
        testsRun,
        unconfirmed,
        inputs,
        suggestion,
        took,
        falseCatchBy,
        caughtByAll,
        failed,
        caughtInput,
        flakyCatchBy,
        duplicateClassBy,
        ceiling,
        limit,
        coveredOnlyBy,
        caughtByDisplayName);
  }

  /// The same result, naming the input its catcher, a property test, failed on.
  public MutantResult withCaughtInput(Optional<String> input) {
    return new MutantResult(
        mutant,
        status,
        coveredBy,
        caughtBy,
        failure,
        failureOrigin,
        testsRun,
        unconfirmed,
        inputs,
        suggestion,
        took,
        falseCatchBy,
        caughtByAll,
        caughtCase,
        input,
        flakyCatchBy,
        duplicateClassBy,
        ceiling,
        limit,
        coveredOnlyBy,
        caughtByDisplayName);
  }

  /// The same result, its catch by `test` not counted if a test is given: as a share's events say.
  public MutantResult withFlakyCatch(Optional<String> test) {
    return test.map(this::withFlakyCatchBy).orElse(this);
  }

  /// The same result, its catch by `test`, a test named likely flaky, not counted: the mutant's
  /// result without that test.
  public MutantResult withFlakyCatchBy(String test) {
    return new MutantResult(
        mutant,
        status,
        coveredBy,
        caughtBy,
        failure,
        failureOrigin,
        testsRun,
        unconfirmed,
        inputs,
        suggestion,
        took,
        falseCatchBy,
        caughtByAll,
        caughtCase,
        caughtInput,
        Optional.of(test),
        duplicateClassBy,
        ceiling,
        limit,
        coveredOnlyBy,
        caughtByDisplayName);
  }

  /// The same result, naming `test` as having failed against it only on a class defined twice, if a
  /// test is given: as a share's events say, or a run found.
  public MutantResult withDuplicateClass(Optional<String> test) {
    return test.map(this::withDuplicateClassBy).orElse(this);
  }

  private MutantResult withDuplicateClassBy(String test) {
    return new MutantResult(
        mutant,
        status,
        coveredBy,
        caughtBy,
        failure,
        failureOrigin,
        testsRun,
        unconfirmed,
        inputs,
        suggestion,
        took,
        falseCatchBy,
        caughtByAll,
        caughtCase,
        caughtInput,
        flakyCatchBy,
        Optional.of(test),
        ceiling,
        limit,
        coveredOnlyBy,
        caughtByDisplayName);
  }

  /// The same result, timed out at `ceiling`, the most one mutant's tests may take in all.
  public MutantResult withCeiling(Duration ceiling) {
    return new MutantResult(
        mutant,
        status,
        coveredBy,
        caughtBy,
        failure,
        failureOrigin,
        testsRun,
        unconfirmed,
        inputs,
        suggestion,
        took,
        falseCatchBy,
        caughtByAll,
        caughtCase,
        caughtInput,
        flakyCatchBy,
        duplicateClassBy,
        Optional.of(ceiling),
        limit,
        coveredOnlyBy,
        caughtByDisplayName);
  }

  /// The same result, timed out at `limit`, the limit its tests were stopped at.
  public MutantResult withLimit(Duration limit) {
    return new MutantResult(
        mutant,
        status,
        coveredBy,
        caughtBy,
        failure,
        failureOrigin,
        testsRun,
        unconfirmed,
        inputs,
        suggestion,
        took,
        falseCatchBy,
        caughtByAll,
        caughtCase,
        caughtInput,
        flakyCatchBy,
        duplicateClassBy,
        ceiling,
        Optional.of(limit),
        coveredOnlyBy,
        caughtByDisplayName);
  }

  /// The same result, not covered only because `tests`, which reached it, were left out for failing
  /// with no mutant in (decision 80).
  public MutantResult withCoveredOnlyBy(List<String> tests) {
    return new MutantResult(
        mutant,
        status,
        coveredBy,
        caughtBy,
        failure,
        failureOrigin,
        testsRun,
        unconfirmed,
        inputs,
        suggestion,
        took,
        falseCatchBy,
        caughtByAll,
        caughtCase,
        caughtInput,
        flakyCatchBy,
        duplicateClassBy,
        ceiling,
        limit,
        tests,
        caughtByDisplayName);
  }

  /// The same result, its catcher shown by `name` where the test's code gives one (decision 83).
  public MutantResult withCaughtByDisplayName(Optional<String> name) {
    return new MutantResult(
        mutant,
        status,
        coveredBy,
        caughtBy,
        failure,
        failureOrigin,
        testsRun,
        unconfirmed,
        inputs,
        suggestion,
        took,
        falseCatchBy,
        caughtByAll,
        caughtCase,
        caughtInput,
        flakyCatchBy,
        duplicateClassBy,
        ceiling,
        limit,
        coveredOnlyBy,
        name);
  }
}
