package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/// A mutant's time limit, from each test's own time (decision 26). The Rust edition's `limits.rs`
/// has the same cases, but for its tests side by side.
class LimitsTest {
  private static Duration secs(long seconds) {
    return Duration.ofSeconds(seconds);
  }

  /// A test's limit is its own time five times over and a second, so a test of a millisecond still
  /// has a second.
  @Test
  void aTestsLimitIsFiveTimesItsOwnAndASecond() {
    assertThat(Limits.ofTest(Duration.ZERO)).isEqualTo(secs(1));
    assertThat(Limits.ofTest(secs(2))).isEqualTo(secs(11));
    assertThat(Limits.ofTest(Duration.ofMillis(10))).isEqualTo(Duration.ofMillis(1050));
  }

  /// A worker runs a mutant's tests one at a time, so their limits add up; never under ten seconds.
  @Test
  void oneAtATimeTheLimitsAddUp() {
    var twentySlow = new java.util.ArrayList<>(Collections.nCopies(20, secs(1)));
    twentySlow.add(Duration.ZERO);
    // Twenty tests of a second and one of none: 20 × 6s + 1s.
    assertThat(Limits.of(twentySlow)).isEqualTo(secs(121));
    assertThat(Limits.of(List.of(Duration.ZERO))).isEqualTo(Limits.FLOOR);
    assertThat(Limits.of(List.of())).isEqualTo(Limits.FLOOR);
    assertThat(Limits.of(List.of(secs(4)))).isEqualTo(secs(21));
  }

  /// A test tried with others gets the longest limit any test has, and never over ten seconds.
  @Test
  void aTestTriedWithOthersHasTheLongestLimit() {
    var coverage = new Coverage(java.lang.classfile.ClassFile.of());
    var limits = new Limits(coverage, java.util.Optional.empty());
    assertThat(limits.together()).isEqualTo(Limits.FLOOR);
    coverage.recordTest("ATest#quick", Duration.ZERO);
    coverage.recordTest("ATest#slow", secs(1));
    coverage.recordTest("BTest#quick", Duration.ofMillis(10));
    assertThat(limits.together()).isEqualTo(secs(6));
    coverage.recordTest("BTest#slowest", secs(3));
    assertThat(limits.together()).isEqualTo(Limits.FLOOR);
  }

  /// The ceiling is ten minutes, or twenty times the suite's own time when that's longer.
  @Test
  void theCeilingIsTenMinutesOrTwentySuites() {
    assertThat(Limits.ceiling(secs(3))).isEqualTo(secs(600));
    assertThat(Limits.ceiling(secs(60))).isEqualTo(secs(1200));
  }

  @Test
  void aCeilingIsAWholeNumberWithItsUnit() {
    assertThat(Limits.parse("90s")).isEqualTo(secs(90));
    assertThat(Limits.parse("10m")).isEqualTo(secs(600));
    assertThat(Limits.parse("2h")).isEqualTo(secs(7200));
    for (String wrong :
        List.of(
            "10", "0m", "m", "1.5m", "-1s", "10 m", "ten minutes", "", "99999999999999999999h")) {
      assertThatThrownBy(() -> Limits.parse(wrong))
          .as(wrong)
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("such as 10m, 90s or 2h");
    }
  }
}
