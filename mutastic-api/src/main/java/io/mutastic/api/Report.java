package io.mutastic.api;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import org.jspecify.annotations.Nullable;

/// A finished run: every mutant's result, in the order they were found.
///
/// @param jdk the feature version the tests ran on
/// @param flaky tests that failed in the coverage pass and passed when run again, and tests that
///   caught mutants and then failed on their own with no mutant in: left out, so their catches
///   don't count
/// @param coverage how long the coverage pass took, of `took`
/// @param workers how many workers ran side by side
/// @param started how many worker JVMs started: one per worker, plus one after each kill
/// @param audited in an audit of the arid filters, each arid mutant's result when run anyway; the
///   mutant itself is in `results` as skipped, as in any run
/// @param scope the change the run was scoped to, when it was: only mutants on its lines ran
/// @param staleIgnores the ignores whose line has changed since: they no longer hold, and their
///   mutants ran
/// @param flakyEvidence for each of the `flaky` tests the run found out about, what it failed with
///   and what it reaches that changes from run to run
/// @param ghosts with `--experimental=ghosts`, each ghost and what its run found, none if it found
///   none; never in the score, the counts or `results`. Empty when the run didn't look for ghosts.
/// @param checking how long what follows the mutants took, of `took`: the ghosts, and each catch
///   checked on the unmutated code
/// @param likelyFlaky the tests the run named likely flaky: none of their catches count, as each
///   mutant one reached ran again without it
/// @param watched the tests an earlier run named, whose catches this run confirmed
///   [WatchedTest#CONFIRMATIONS] more times each
/// @param unmatched each test the run was told to leave out that names none of its tests, so it
///   left nothing out
/// @param orderDependent the tests that failed with no mutant in among a mutant's tests, in their
///   order, so the mutant was judged on the full suite (decision 39)
/// @param leftFiles the tests that failed on their own after the mutants only for the files earlier
///   runs left in the working directory, as a clean copy of it showed (decision 79)
/// @param folded the methods with code javac or kotlinc works out as it compiles, a constant
///   expression, each with the mutants the run's operators would have made of it, which aren't
///   made, the most first (decision 82): out of the score
/// @param testTimes each test the mutants were tried against, with how long it takes with no mutant
///   in; empty when no test ran, as for a run put together from shares
@Internal
public record Report(
    String project,
    int jdk,
    List<MutantResult> results,
    int tests,
    List<String> flaky,
    Duration coverage,
    int workers,
    int started,
    Duration took,
    List<MutantResult> audited,
    Optional<ChangedLines> scope,
    List<Ignore> staleIgnores,
    List<FlakyTest> flakyEvidence,
    Optional<List<Ghost>> ghosts,
    Duration checking,
    List<LikelyFlaky> likelyFlaky,
    List<WatchedTest> watched,
    List<UnmatchedExclusion> unmatched,
    List<OrderDependent> orderDependent,
    List<LeftFiles> leftFiles,
    List<FoldedConstant> folded,
    Map<String, Duration> testTimes) {

  /// Copies every list, and the list in `ghosts`, so ones changed later don't change the report.
  public Report {
    testTimes = Map.copyOf(testTimes);
    folded = List.copyOf(folded);
    leftFiles = List.copyOf(leftFiles);
    orderDependent = List.copyOf(orderDependent);
    unmatched = List.copyOf(unmatched);
    likelyFlaky = List.copyOf(likelyFlaky);
    watched = List.copyOf(watched);
    ghosts = ghosts.map(List::copyOf);
    staleIgnores = List.copyOf(staleIgnores);
    flakyEvidence = List.copyOf(flakyEvidence);
    results = List.copyOf(results);
    flaky = List.copyOf(flaky);
    audited = List.copyOf(audited);
  }

  /// A run whose tests' times aren't known.
  public Report(
      String project,
      int jdk,
      List<MutantResult> results,
      int tests,
      List<String> flaky,
      Duration coverage,
      int workers,
      int started,
      Duration took,
      List<MutantResult> audited,
      Optional<ChangedLines> scope,
      List<Ignore> staleIgnores,
      List<FlakyTest> flakyEvidence,
      Optional<List<Ghost>> ghosts,
      Duration checking,
      List<LikelyFlaky> likelyFlaky,
      List<WatchedTest> watched,
      List<UnmatchedExclusion> unmatched,
      List<OrderDependent> orderDependent,
      List<LeftFiles> leftFiles,
      List<FoldedConstant> folded) {
    this(
        project,
        jdk,
        results,
        tests,
        flaky,
        coverage,
        workers,
        started,
        took,
        audited,
        scope,
        staleIgnores,
        flakyEvidence,
        ghosts,
        checking,
        likelyFlaky,
        watched,
        unmatched,
        orderDependent,
        leftFiles,
        folded,
        Map.of());
  }

  /// A run that found nothing javac or kotlinc works out in the code it mutates.
  public Report(
      String project,
      int jdk,
      List<MutantResult> results,
      int tests,
      List<String> flaky,
      Duration coverage,
      int workers,
      int started,
      Duration took,
      List<MutantResult> audited,
      Optional<ChangedLines> scope,
      List<Ignore> staleIgnores,
      List<FlakyTest> flakyEvidence,
      Optional<List<Ghost>> ghosts,
      Duration checking,
      List<LikelyFlaky> likelyFlaky,
      List<WatchedTest> watched,
      List<UnmatchedExclusion> unmatched,
      List<OrderDependent> orderDependent,
      List<LeftFiles> leftFiles) {
    this(
        project,
        jdk,
        results,
        tests,
        flaky,
        coverage,
        workers,
        started,
        took,
        audited,
        scope,
        staleIgnores,
        flakyEvidence,
        ghosts,
        checking,
        likelyFlaky,
        watched,
        unmatched,
        orderDependent,
        leftFiles,
        List.of());
  }

  /// A run that found no test failing only for the files earlier runs left.
  public Report(
      String project,
      int jdk,
      List<MutantResult> results,
      int tests,
      List<String> flaky,
      Duration coverage,
      int workers,
      int started,
      Duration took,
      List<MutantResult> audited,
      Optional<ChangedLines> scope,
      List<Ignore> staleIgnores,
      List<FlakyTest> flakyEvidence,
      Optional<List<Ghost>> ghosts,
      Duration checking,
      List<LikelyFlaky> likelyFlaky,
      List<WatchedTest> watched,
      List<UnmatchedExclusion> unmatched,
      List<OrderDependent> orderDependent) {
    this(
        project,
        jdk,
        results,
        tests,
        flaky,
        coverage,
        workers,
        started,
        took,
        audited,
        scope,
        staleIgnores,
        flakyEvidence,
        ghosts,
        checking,
        likelyFlaky,
        watched,
        unmatched,
        orderDependent,
        List.of());
  }

  /// A run that named no test order-dependent.
  public Report(
      String project,
      int jdk,
      List<MutantResult> results,
      int tests,
      List<String> flaky,
      Duration coverage,
      int workers,
      int started,
      Duration took,
      List<MutantResult> audited,
      Optional<ChangedLines> scope,
      List<Ignore> staleIgnores,
      List<FlakyTest> flakyEvidence,
      Optional<List<Ghost>> ghosts,
      Duration checking,
      List<LikelyFlaky> likelyFlaky,
      List<WatchedTest> watched,
      List<UnmatchedExclusion> unmatched) {
    this(
        project,
        jdk,
        results,
        tests,
        flaky,
        coverage,
        workers,
        started,
        took,
        audited,
        scope,
        staleIgnores,
        flakyEvidence,
        ghosts,
        checking,
        likelyFlaky,
        watched,
        unmatched,
        List.of());
  }

  /// A run where every test it was told to leave out named one of its tests.
  public Report(
      String project,
      int jdk,
      List<MutantResult> results,
      int tests,
      List<String> flaky,
      Duration coverage,
      int workers,
      int started,
      Duration took,
      List<MutantResult> audited,
      Optional<ChangedLines> scope,
      List<Ignore> staleIgnores,
      List<FlakyTest> flakyEvidence,
      Optional<List<Ghost>> ghosts,
      Duration checking,
      List<LikelyFlaky> likelyFlaky,
      List<WatchedTest> watched) {
    this(
        project,
        jdk,
        results,
        tests,
        flaky,
        coverage,
        workers,
        started,
        took,
        audited,
        scope,
        staleIgnores,
        flakyEvidence,
        ghosts,
        checking,
        likelyFlaky,
        watched,
        List.of());
  }

  /// A run that named no test likely flaky and watched none.
  public Report(
      String project,
      int jdk,
      List<MutantResult> results,
      int tests,
      List<String> flaky,
      Duration coverage,
      int workers,
      int started,
      Duration took,
      List<MutantResult> audited,
      Optional<ChangedLines> scope,
      List<Ignore> staleIgnores,
      List<FlakyTest> flakyEvidence,
      Optional<List<Ghost>> ghosts,
      Duration checking) {
    this(
        project,
        jdk,
        results,
        tests,
        flaky,
        coverage,
        workers,
        started,
        took,
        audited,
        scope,
        staleIgnores,
        flakyEvidence,
        ghosts,
        checking,
        List.of(),
        List.of());
  }

  /// A run whose checking after the mutants wasn't timed: one put together from shares, say.
  public Report(
      String project,
      int jdk,
      List<MutantResult> results,
      int tests,
      List<String> flaky,
      Duration coverage,
      int workers,
      int started,
      Duration took,
      List<MutantResult> audited,
      Optional<ChangedLines> scope,
      List<Ignore> staleIgnores,
      List<FlakyTest> flakyEvidence,
      Optional<List<Ghost>> ghosts) {
    this(
        project,
        jdk,
        results,
        tests,
        flaky,
        coverage,
        workers,
        started,
        took,
        audited,
        scope,
        staleIgnores,
        flakyEvidence,
        ghosts,
        Duration.ZERO);
  }

  /// A run without ghosts.
  public Report(
      String project,
      int jdk,
      List<MutantResult> results,
      int tests,
      List<String> flaky,
      Duration coverage,
      int workers,
      int started,
      Duration took,
      List<MutantResult> audited,
      Optional<ChangedLines> scope,
      List<Ignore> staleIgnores,
      List<FlakyTest> flakyEvidence) {
    this(
        project,
        jdk,
        results,
        tests,
        flaky,
        coverage,
        workers,
        started,
        took,
        audited,
        scope,
        staleIgnores,
        flakyEvidence,
        Optional.empty());
  }

  /// A run with nothing known of why its flaky tests are flaky.
  public Report(
      String project,
      int jdk,
      List<MutantResult> results,
      int tests,
      List<String> flaky,
      Duration coverage,
      int workers,
      int started,
      Duration took,
      List<MutantResult> audited,
      Optional<ChangedLines> scope,
      List<Ignore> staleIgnores) {
    this(
        project,
        jdk,
        results,
        tests,
        flaky,
        coverage,
        workers,
        started,
        took,
        audited,
        scope,
        staleIgnores,
        List.of());
  }

  /// What's known of why the flaky test `test` is flaky, if anything is.
  public Optional<FlakyTest> whyFlaky(String test) {
    return flakyEvidence.stream().filter(evidence -> evidence.test().equals(test)).findFirst();
  }

  /// A run without an audit.
  public Report(
      String project,
      int jdk,
      List<MutantResult> results,
      int tests,
      List<String> flaky,
      Duration coverage,
      int workers,
      int started,
      Duration took) {
    this(
        project,
        jdk,
        results,
        tests,
        flaky,
        coverage,
        workers,
        started,
        took,
        List.of(),
        Optional.empty(),
        List.of());
  }

  /// The same run, with only these of its results: what's shown when the rest aren't asked about.
  public Report withResults(List<MutantResult> kept) {
    return new Report(
        project,
        jdk,
        kept,
        tests,
        flaky,
        coverage,
        workers,
        started,
        took,
        audited,
        scope,
        staleIgnores,
        flakyEvidence,
        ghosts,
        checking,
        likelyFlaky,
        watched,
        unmatched,
        orderDependent,
        leftFiles,
        folded,
        testTimes);
  }

  /// The same run, naming these tests likely flaky.
  public Report withLikelyFlaky(List<LikelyFlaky> named) {
    return new Report(
        project,
        jdk,
        results,
        tests,
        flaky,
        coverage,
        workers,
        started,
        took,
        audited,
        scope,
        staleIgnores,
        flakyEvidence,
        ghosts,
        checking,
        named,
        watched,
        unmatched,
        orderDependent,
        leftFiles,
        folded,
        testTimes);
  }

  /// The same run, naming these tests order-dependent.
  public Report withOrderDependent(List<OrderDependent> named) {
    return new Report(
        project,
        jdk,
        results,
        tests,
        flaky,
        coverage,
        workers,
        started,
        took,
        audited,
        scope,
        staleIgnores,
        flakyEvidence,
        ghosts,
        checking,
        likelyFlaky,
        watched,
        unmatched,
        named,
        leftFiles,
        folded,
        testTimes);
  }

  /// The same run, naming these tests as failing only for the files earlier runs left.
  public Report withLeftFiles(List<LeftFiles> named) {
    return new Report(
        project,
        jdk,
        results,
        tests,
        flaky,
        coverage,
        workers,
        started,
        took,
        audited,
        scope,
        staleIgnores,
        flakyEvidence,
        ghosts,
        checking,
        likelyFlaky,
        watched,
        unmatched,
        orderDependent,
        named,
        folded,
        testTimes);
  }

  /// The same run, with how long each of its tests takes with no mutant in.
  public Report withTestTimes(Map<String, Duration> times) {
    return new Report(
        project,
        jdk,
        results,
        tests,
        flaky,
        coverage,
        workers,
        started,
        took,
        audited,
        scope,
        staleIgnores,
        flakyEvidence,
        ghosts,
        checking,
        likelyFlaky,
        watched,
        unmatched,
        orderDependent,
        leftFiles,
        folded,
        times);
  }

  /// The same run, with what javac and kotlinc worked out in the code it mutates.
  public Report withFolded(List<FoldedConstant> found) {
    return new Report(
        project,
        jdk,
        results,
        tests,
        flaky,
        coverage,
        workers,
        started,
        took,
        audited,
        scope,
        staleIgnores,
        flakyEvidence,
        ghosts,
        checking,
        likelyFlaky,
        watched,
        unmatched,
        orderDependent,
        leftFiles,
        found,
        testTimes);
  }

  /// The same run, saying what became of the tests it watched.
  public Report withWatched(List<WatchedTest> watching) {
    return new Report(
        project,
        jdk,
        results,
        tests,
        flaky,
        coverage,
        workers,
        started,
        took,
        audited,
        scope,
        staleIgnores,
        flakyEvidence,
        ghosts,
        checking,
        likelyFlaky,
        watching,
        unmatched,
        orderDependent,
        leftFiles,
        folded,
        testTimes);
  }

  /// The tests named likely flaky that reached the mutant `id` and were left out of its run again.
  public List<String> likelyFlakyReaching(String id) {
    return likelyFlaky.stream()
        .filter(named -> named.rerun().contains(id))
        .map(LikelyFlaky::test)
        .toList();
  }

  /// The test named likely flaky as `test`, if the run named it.
  public java.util.Optional<LikelyFlaky> likelyFlaky(String test) {
    return likelyFlaky.stream().filter(named -> named.test().equals(test)).findFirst();
  }

  /// This run's results with `other`'s, a run of other tests (another module's) over the same
  /// mutants: a mutant is caught if either caught it, missed rather than not covered if either
  /// reached it, and covered by the tests of both.
  public Report merge(Report other) {
    return new Report(
        project,
        jdk,
        resultsWith(other),
        tests + other.tests(),
        both(flaky, other.flaky()),
        coverage.plus(other.coverage()),
        Math.max(workers, other.workers()),
        started + other.started(),
        took.plus(other.took()),
        audited,
        scope,
        staleIgnores,
        both(flakyEvidence, other.flakyEvidence()),
        ghosts,
        checking.plus(other.checking()),
        both(likelyFlaky, other.likelyFlaky()),
        both(watched, other.watched()),
        unmatchedByBoth(other),
        both(orderDependent, other.orderDependent()),
        both(leftFiles, other.leftFiles()),
        folded,
        timesWith(other));
  }

  /// Each test's time, this run's and `other`'s.
  private Map<String, Duration> timesWith(Report other) {
    var times = new java.util.HashMap<>(testTimes);
    times.putAll(other.testTimes);
    return times;
  }

  /// Each of this run's results combined with `other`'s for the same mutant.
  private List<MutantResult> resultsWith(Report other) {
    var theirs = new java.util.HashMap<String, MutantResult>();
    other.results().forEach(result -> theirs.put(result.mutant().id(), result));
    return results.stream().map(mine -> combined(mine, theirs.get(mine.mutant().id()))).toList();
  }

  /// The tests left out that named none of this run's tests nor `other`'s: one that named another
  /// module's left those out.
  private List<UnmatchedExclusion> unmatchedByBoth(Report other) {
    var theirs = other.unmatched().stream().map(UnmatchedExclusion::test).toList();
    return unmatched.stream().filter(mine -> theirs.contains(mine.test())).toList();
  }

  /// `mine`, then `theirs`.
  private static <T> List<T> both(List<T> mine, List<T> theirs) {
    var all = new java.util.ArrayList<>(mine);
    all.addAll(theirs);
    return all;
  }

  private static MutantResult combined(MutantResult mine, @Nullable MutantResult theirs) {
    if (theirs == null || mine.status() == Status.SKIPPED || mine.status().detected()) {
      return mine;
    }
    boolean theirsTells =
        theirs.status().detected()
            || (theirs.status() == Status.MISSED && mine.status() == Status.NOT_COVERED);
    return theirsTells
        ? theirs.alsoCoveredBy(mine.coveredBy())
        : mine.alsoCoveredBy(theirs.coveredBy());
  }

  /// Whether any test ran: none does in a run with no mutant to run, where no worker starts.
  public boolean testsRan() {
    return started > 0;
  }

  /// Workers started again after one was killed for taking too long: never fewer than none.
  public int replaced() {
    return Math.max(0, started - workers);
  }

  /// How many results have `status`.
  public long count(Status status) {
    return results.stream().filter(result -> result.status() == status).count();
  }

  /// The mutants that ran or could have: all but the skipped ones, and those whose tests passed
  /// without running them, which said nothing of them (decision 71).
  public long scored() {
    return results.size() - count(Status.SKIPPED) - count(Status.NOT_REACHED);
  }

  /// Detected mutants as a share of the scored ones, from 0 to 100; none when nothing was scored,
  /// which is no evidence either way, not a perfect score.
  public OptionalDouble score() {
    return scored() == 0
        ? OptionalDouble.empty()
        : OptionalDouble.of(
            100.0
                * results.stream().filter(result -> result.status().detected()).count()
                / scored());
  }

  /// Detected mutants as a share of those some test reached: how well the tests check the code they
  /// run, apart from the code they don't. None when no test reached any; the threshold is still on
  /// [#score].
  public OptionalDouble coveredScore() {
    long detected = results.stream().filter(result -> result.status().detected()).count();
    long reached = detected + count(Status.MISSED);
    return reached == 0 ? OptionalDouble.empty() : OptionalDouble.of(100.0 * detected / reached);
  }

  /// At or above `threshold`, or nothing to score: with no mutants there is nothing to fail. Never
  /// with a test that caught mutants and fails on its own with no mutant in: the tests aren't
  /// sound, and a score made with them isn't trusted to pass.
  public boolean passes(int threshold) {
    return failingAlone().isEmpty() && score().orElse(100) >= threshold;
  }

  /// The flaky tests that caught mutants, then failed on their own with no mutant in, run again
  /// after the mutants: their catches weren't the mutants', and while there are any the run doesn't
  /// pass.
  public List<FlakyTest> failingAlone() {
    return flakyEvidence.stream().filter(FlakyTest::failsAlone).toList();
  }
}
