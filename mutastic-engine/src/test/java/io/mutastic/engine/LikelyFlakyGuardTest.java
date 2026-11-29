package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.Status;
import org.junit.jupiter.api.Test;

/// When a mutant's result changed since the last run with the same code (decision 27): only between
/// two runs that both ran its tests.
class LikelyFlakyGuardTest {
  /// A record whose mutants were all not covered, as after two runs raced, made every test that
  /// caught one now likely flaky, and its catches were lost.
  @Test
  void notCoveredThenCaughtIsNoChange() {
    assertThat(LikelyFlakyGuard.flipped(Status.NOT_COVERED, Status.CAUGHT)).isFalse();
    assertThat(LikelyFlakyGuard.flipped(Status.CAUGHT, Status.NOT_COVERED)).isFalse();
    assertThat(LikelyFlakyGuard.flipped(Status.NOT_COVERED, Status.TIMED_OUT)).isFalse();
    assertThat(LikelyFlakyGuard.flipped(Status.SKIPPED, Status.CAUGHT)).isFalse();
    assertThat(LikelyFlakyGuard.flipped(Status.MISSED, Status.SKIPPED)).isFalse();
  }

  @Test
  void caughtThenMissedIsAChange() {
    assertThat(LikelyFlakyGuard.flipped(Status.CAUGHT, Status.MISSED)).isTrue();
    assertThat(LikelyFlakyGuard.flipped(Status.MISSED, Status.CAUGHT)).isTrue();
    assertThat(LikelyFlakyGuard.flipped(Status.TIMED_OUT, Status.MISSED)).isTrue();
    assertThat(LikelyFlakyGuard.flipped(Status.CAUGHT, Status.TIMED_OUT)).isFalse();
    assertThat(LikelyFlakyGuard.flipped(Status.MISSED, Status.MISSED)).isFalse();
  }
}
