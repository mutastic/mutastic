package io.mutastic.engine;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/// How long a mutant's tests may run before it's timed out, from each test's own time (decision
/// 26).
///
/// A test's own time is how long it took in the coverage pass. Each test may take five times that
/// and a second ([#ofTest]), and a worker runs a mutant's tests one at a time, so a run's limit is
/// its tests' limits added up, never under [#FLOOR]; and once a run is past the floor, a test that
/// runs past its own limit stops it, so one that hangs times out at its own limit, not the run's.
/// Above them all is the ceiling, the most one mutant's tests may take in all: `timeout-ceiling:`
/// in `mutastic.yaml`, else ten minutes or twenty times the whole suite's own time, whichever is
/// longer. A mutant stopped there is timed out with a note that says so
/// ([io.mutastic.api.MutantResult#ceiling()]).
public final class Limits {
  /// No run of a mutant's tests is stopped sooner, unless the ceiling is lower.
  static final Duration FLOOR = Duration.ofSeconds(10);

  /// The least the ceiling is, unless `timeout-ceiling:` sets it.
  private static final Duration CEILING_LEAST = Duration.ofMinutes(10);

  /// The ceiling is at least this many times the whole suite's own time.
  private static final int CEILING_TIMES = 20;

  private final Coverage coverage;
  private final Optional<Duration> set;

  /// The ceiling [#fromSuite] worked out, and for how many tests.
  private @Nullable Duration suiteCeiling;

  private int suiteTests = -1;

  /// The limits of a run whose tests' own times `coverage` has, under the ceiling `set` gives, if
  /// it gives one.
  Limits(Coverage coverage, Optional<Duration> set) {
    this.coverage = coverage;
    this.set = set;
  }

  /// The tests' own times, which the limits come from.
  Coverage coverage() {
    return coverage;
  }

  /// One test's limit: five times its own time, and a second.
  static Duration ofTest(Duration own) {
    return own.multipliedBy(5).plusSeconds(1);
  }

  /// How long tests whose own times are `owns` may take, one after another: their limits added up,
  /// never under [#FLOOR]. Uncapped: [#ceiling] is the mutant's, over all its runs.
  static Duration of(List<Duration> owns) {
    var sum = owns.stream().map(Limits::ofTest).reduce(Duration.ZERO, Duration::plus);
    return sum.compareTo(FLOOR) < 0 ? FLOOR : sum;
  }

  /// The limit of a run of `tests`.
  Duration forTests(Iterable<String> tests) {
    var owns = new java.util.ArrayList<Duration>();
    tests.forEach(test -> owns.add(coverage.timeOf(test)));
    return of(owns);
  }

  /// Each of `tests`' own limits, in order: a test that runs past its own stops the run, once it's
  /// past [#FLOOR] (decision 26).
  List<Duration> ownLimits(List<String> tests) {
    return tests.stream().map(test -> ofTest(coverage.timeOf(test))).toList();
  }

  /// How long a test tried with others may run before it has hung there, which only sends them to
  /// run on their own: the longest limit any test has, as one may set up there what another did in
  /// the coverage pass, and no more than [#FLOOR].
  Duration together() {
    return coverage.tests().stream()
        .map(test -> ofTest(coverage.timeOf(test)))
        .max(java.util.Comparator.naturalOrder())
        .map(longest -> java.util.Collections.min(List.of(longest, FLOOR)))
        .orElse(FLOOR);
  }

  /// The limit of a run of every test, as a mutant of a whole class has.
  Duration ofEveryTest() {
    return forTests(coverage.tests());
  }

  /// The most one mutant's tests may take in all.
  Duration ceiling() {
    return set.orElseGet(this::fromSuite);
  }

  /// The ceiling the suite's own time gives, worked out once for as many tests as it has: every
  /// mutant's every run asks, and adding up a large suite's times each time would cost more than
  /// its tests.
  private synchronized Duration fromSuite() {
    int tests = coverage.testCount();
    if (suiteCeiling == null || suiteTests != tests) {
      suiteCeiling = ceiling(coverage.timeOfEveryTest());
      suiteTests = tests;
    }
    return suiteCeiling;
  }

  /// The ceiling for a suite whose tests' own times add up to `suite`.
  static Duration ceiling(Duration suite) {
    var times = suite.multipliedBy(CEILING_TIMES);
    return times.compareTo(CEILING_LEAST) > 0 ? times : CEILING_LEAST;
  }

  /// `timeout-ceiling:`'s value, a whole number above 0 with its unit: `90s`, `10m` or `2h`.
  ///
  /// @throws IllegalArgumentException naming what it takes, for any other
  public static Duration parse(String text) {
    var unit = text.isEmpty() ? ' ' : text.charAt(text.length() - 1);
    var number = text.isEmpty() ? "" : text.substring(0, text.length() - 1);
    long seconds =
        switch (unit) {
          case 's' -> 1;
          case 'm' -> 60;
          case 'h' -> 3600;
          default -> 0;
        };
    if (seconds > 0
        && !number.isEmpty()
        && number.chars().allMatch(digit -> digit >= '0' && digit <= '9')) {
      try {
        var whole = Math.multiplyExact(Long.parseLong(number), seconds);
        if (whole > 0) {
          return Duration.ofSeconds(whole);
        }
      } catch (ArithmeticException | NumberFormatException e) {
        // too many digits: refused below, as any other
      }
    }
    throw new IllegalArgumentException(
        "`timeout-ceiling:` takes a time above 0 with its unit, such as 10m, 90s or 2h, not "
            + text);
  }
}
