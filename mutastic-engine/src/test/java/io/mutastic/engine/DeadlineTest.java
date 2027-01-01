package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

/// When a run's wait ends, by a clock the tests move: 40 seconds in all, a floor of 10, a first
/// test that may take 3 and a second that may take 15, and 2 for any tried with others.
class DeadlineTest {
  private static final Duration RUN = Duration.ofSeconds(40);

  private long now = 1_000;

  private final TestWorker.Deadline deadline =
      deadline(new TestWorker.Budget(RUN, List.of(secs(3), secs(15)), secs(2)));

  @Test
  void withNoTestRunningTheRunsLimitEndsIt() {
    assertThat(deadline.left()).isEqualTo(RUN.toNanos());
    assertThat(deadline.limit()).isEqualTo(RUN);
    assertThat(deadline.trying()).isFalse();
    assertThat(deadline.tried()).isFalse();
  }

  @Test
  void aTestWithinTheFloorHasTheFloor() {
    after(5);
    deadline.started("1");
    assertThat(deadline.left()).isEqualTo(secs(5).toNanos());
    assertThat(deadline.limit()).isEqualTo(Limits.FLOOR);
  }

  @Test
  void aTestPastTheFloorHasItsOwnLimit() {
    after(8);
    deadline.started("2");
    after(1);
    assertThat(deadline.left()).isEqualTo(secs(14).toNanos());
    assertThat(deadline.limit()).isEqualTo(secs(15));
  }

  @Test
  void aTestThatStartsLateHasWhatsLeftOfTheRun() {
    after(30);
    deadline.started("2");
    assertThat(deadline.left()).isEqualTo(secs(10).toNanos());
    assertThat(deadline.limit()).isEqualTo(RUN);
  }

  @Test
  void whereTwoEndTogetherTheLimitSaidIsTheRunsThenTheTests() {
    after(7);
    deadline.started("1");
    assertThat(deadline.limit()).isEqualTo(secs(3));
    after(18);
    deadline.started("2");
    assertThat(deadline.limit()).isEqualTo(RUN);
  }

  @Test
  void aTestWithNoLimitOfItsOwnHasTheRuns() {
    for (var place : List.of("3", "0", "first")) {
      deadline.started(place);
      assertThat(deadline.left()).as(place).isEqualTo(RUN.toNanos());
    }
  }

  @Test
  void whatIsntAPlaceLeavesTheTestRunning() {
    deadline.started("1");
    deadline.started("first");
    assertThat(deadline.left()).isEqualTo(Limits.FLOOR.toNanos());
  }

  /// There a hang decides nothing, so it isn't waited out for the floor.
  @Test
  void aTestTriedWithOthersHasTheTimeForThat() {
    deadline.started("1");
    deadline.started("together");
    assertThat(deadline.trying()).isTrue();
    assertThat(deadline.left()).isEqualTo(RUN.toNanos());

    deadline.started("2");
    after(1);
    assertThat(deadline.left()).isEqualTo(secs(1).toNanos());
    deadline.started("0");
    assertThat(deadline.left()).isEqualTo(secs(39).toNanos());
    deadline.started("5");
    assertThat(deadline.left()).isEqualTo(secs(2).toNanos());
  }

  @Test
  void onceTriedEachHasItsOwnLimitAgain() {
    deadline.started("together");
    deadline.started("0");
    deadline.started("apart");
    assertThat(deadline.trying()).isFalse();
    assertThat(deadline.tried()).isTrue();
    deadline.started("2");
    assertThat(deadline.left()).isEqualTo(secs(15).toNanos());
  }

  @Test
  void aRunWithNoEndNeverComesToIt() {
    var endless = deadline(new TestWorker.Budget(Duration.ofNanos(Long.MAX_VALUE), List.of()));
    assertThat(endless.left()).isEqualTo(Long.MAX_VALUE - now);
  }

  @Test
  void theTestsAfterAnExitKeepTheirLimits() {
    var budget = new TestWorker.Budget(RUN, List.of(secs(3), secs(15)), secs(2));
    assertThat(budget.after(1)).isEqualTo(new TestWorker.Budget(RUN, List.of(secs(15)), secs(2)));
    assertThat(budget.after(3)).isEqualTo(new TestWorker.Budget(RUN, List.of(), secs(2)));
    assertThat(new TestWorker.Budget(RUN, List.of()).together()).isEqualTo(RUN);
  }

  private TestWorker.Deadline deadline(TestWorker.Budget budget) {
    return new TestWorker.Deadline(budget, Limits.FLOOR, () -> now);
  }

  private void after(int seconds) {
    now += secs(seconds).toNanos();
  }

  private static Duration secs(int seconds) {
    return Duration.ofSeconds(seconds);
  }
}
