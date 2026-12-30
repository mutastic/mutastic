package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.Status;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/// A run whose tests were tried together: when the trial's end decides nothing, so that each test
/// runs on its own. The worker is faked: each run says what one would as it goes, and how it ends.
class TrialsTest {
  private static final TestWorker.Run MISSED = new TestWorker.Run(Status.MISSED, 5);
  private static final TestWorker.Run TIMED_OUT = new TestWorker.Run(Status.TIMED_OUT, 5);
  private static final TestWorker.Run EXITED = TestWorker.Run.exited("ATest#exits", 1, 3);
  private static final List<String> TESTS = List.of("ATest#first", "ATest#exits");
  private static final TestWorker.Budget BUDGET =
      new TestWorker.Budget(Duration.ofSeconds(40), List.of(), Duration.ofSeconds(2));

  private final Trials trials = new Trials();
  private final List<String> done = new ArrayList<>();
  private final ArrayDeque<Faked> runs = new ArrayDeque<>();

  /// A run that ends as `run`, its worker having said each of `said` in place of a test's start.
  private record Faked(TestWorker.Run run, List<String> said) {}

  @Test
  void aRunThatAnswersDecides() {
    faked(MISSED, "1", "together", "2", "0", "apart");

    assertThat(ofMutant()).isSameAs(MISSED);
    assertThat(done).containsExactly("RUN");
  }

  @Test
  void aHangAmongOthersRunsEachOnItsOwn() {
    faked(TIMED_OUT, "1", "together", "2");
    faked(MISSED, "1");

    assertThat(ofMutant()).isSameAs(MISSED);
    assertThat(done).containsExactly("RUN", "staged", "RUN-EACH");
  }

  @Test
  void anExitAmongOthersRunsEachOnItsOwn() {
    faked(EXITED, "1", "together", "2");
    faked(MISSED, "1");

    assertThat(ofMutant()).isSameAs(MISSED);
    assertThat(done).containsExactly("RUN", "staged", "RUN-EACH");
  }

  /// The trial may have left too little time for them.
  @Test
  void aHangAfterATrialRunsEachOnItsOwn() {
    faked(TIMED_OUT, "1", "together", "2", "0", "apart", "2");
    faked(EXITED, "1");

    assertThat(ofMutant()).isSameAs(EXITED);
    assertThat(done).containsExactly("RUN", "staged", "RUN-EACH");
  }

  @Test
  void anExitOnItsOwnDecides() {
    faked(EXITED, "1", "together", "2", "0", "apart", "2");

    assertThat(ofMutant()).isSameAs(EXITED);
    assertThat(done).containsExactly("RUN");
  }

  @Test
  void aHangWithNoTrialDecides() {
    faked(TIMED_OUT, "1");

    assertThat(ofMutant()).isSameAs(TIMED_OUT);
    assertThat(done).containsExactly("RUN");
  }

  /// It runs again once the others are done, so there's no need to here; an exit doesn't.
  @Test
  void aHangBesideOtherWorkersIsLeftForLater() {
    assertThat(Trials.sideBySide(List.of(trials, new Trials()), each -> each)).hasSize(2);
    faked(TIMED_OUT, "1", "together", "2");
    faked(EXITED, "1", "together", "2");
    faked(MISSED, "1");

    assertThat(ofMutant()).isSameAs(TIMED_OUT);
    assertThat(ofMutant()).isSameAs(MISSED);
    assertThat(done).containsExactly("RUN", "RUN", "staged", "RUN-EACH");
  }

  @Test
  void anOnlyWorkersHangDecides() {
    Trials.sideBySide(List.of(trials), each -> each);
    faked(TIMED_OUT, "1", "together", "2");
    faked(MISSED, "1");

    assertThat(ofMutant()).isSameAs(MISSED);
  }

  @Test
  void theRunAgainAloneTriesNoneTogether() {
    Trials.sideBySide(List.of(trials, new Trials()), each -> each);
    assertThat(Trials.alone(trials, each -> each)).isSameAs(trials);
    faked(TIMED_OUT, "1");

    assertThat(ofMutant()).isSameAs(TIMED_OUT);
    assertThat(done).containsExactly("RUN-EACH");
  }

  /// No one runs those again, side by side or not.
  @Test
  void aHangWithNoMutantInRunsEachOnItsOwn() {
    Trials.sideBySide(List.of(trials, new Trials()), each -> each);
    faked(TIMED_OUT, "1", "together", "2");
    faked(MISSED, "1");

    assertThat(trials.unmutated(new Trials.Asked("FRESH", TESTS, BUDGET), this::run))
        .isSameAs(MISSED);
    assertThat(done).containsExactly("FRESH", "FRESH-EACH");
  }

  @Test
  void aRunWithNoMutantInThatAnswersDecides() {
    faked(MISSED, "1", "together", "2", "0", "apart");

    assertThat(trials.unmutated(new Trials.Asked("FRESH", TESTS, BUDGET), this::run))
        .isSameAs(MISSED);
    assertThat(done).containsExactly("FRESH");
  }

  /// A test that hangs is waited out for the floor only by a run that decides.
  @Test
  void onlyARunThatDecidesWaitsTheFloor() {
    var own = new TestWorker.Budget(Duration.ofSeconds(40), List.of(Duration.ZERO), secs(2));
    assertThat(limitOf(own)).isEqualTo(Limits.FLOOR);

    Trials.sideBySide(List.of(trials, new Trials()), each -> each);
    assertThat(limitOf(own)).isEqualTo(secs(2));

    Trials.alone(trials, each -> each);
    assertThat(limitOf(own)).isEqualTo(Limits.FLOOR);
  }

  /// The limit of a run within `budget` whose first test is running.
  private Duration limitOf(TestWorker.Budget budget) {
    var deadline = trials.deadline(budget);
    deadline.started("1");
    return deadline.limit();
  }

  private void faked(TestWorker.Run run, String... said) {
    runs.add(new Faked(run, List.of(said)));
  }

  private TestWorker.Run ofMutant() {
    return trials.ofMutant(
        new Trials.Asked("RUN", TESTS, BUDGET), this::run, () -> done.add("staged"));
  }

  private TestWorker.Run run(String command, List<String> tests, TestWorker.Budget budget) {
    assertThat(tests).isSameAs(TESTS);
    done.add(command);
    var next = runs.removeFirst();
    var deadline = trials.deadline(budget);
    next.said().forEach(deadline::started);
    return next.run();
  }

  private static Duration secs(int seconds) {
    return Duration.ofSeconds(seconds);
  }
}
