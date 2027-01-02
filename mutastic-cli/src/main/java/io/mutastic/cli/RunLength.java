package io.mutastic.cli;

import io.mutastic.cli.Checkup.Check;
import io.mutastic.cli.Checkup.Fix;
import io.mutastic.cli.Checkup.Found;
import io.mutastic.cli.Checkup.Slow;
import io.mutastic.cli.Checkup.SlowTest;
import io.mutastic.engine.RunTimes;
import io.mutastic.report.HumanText;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

/// What `mutastic doctor` says of how long the last full run took (decision 88): the few tests that
/// take most of the time, and a run nobody waits for on each change.
///
/// @param on a command on the project, `run`, as it's typed
/// @param version this mutastic's, whose docs it names
record RunLength(RunTimes times, UnaryOperator<String> on, String version) {
  /// The least a slow test takes.
  private static final Duration SLOW_TEST = Duration.ofSeconds(1);

  /// The least a suite takes for its slow tests to matter.
  private static final Duration SLOW_SUITE = Duration.ofSeconds(10);

  /// The shortest run too long for every pull request.
  private static final Duration LONG_RUN = Duration.ofMinutes(10);

  /// The shortest run too long for every night.
  private static final Duration WEEKLY_RUN = Duration.ofHours(1);

  List<Found> found() {
    return Stream.of(slowTests(), longRun()).flatMap(Optional::stream).toList();
  }

  /// The few tests that take most of the tests' time: each takes a second and ten times what half
  /// the tests do, and between them they take half the time. Under ten seconds in all, making them
  /// faster saves too little to say.
  private Optional<Found> slowTests() {
    var slowest =
        times.tests().entrySet().stream()
            .map(test -> new SlowTest(test.getKey(), test.getValue()))
            .sorted(Comparator.comparing(SlowTest::took).reversed().thenComparing(SlowTest::test))
            .toList();
    if (slowest.isEmpty()) {
      return Optional.empty();
    }
    // Of an even number, the faster of the two in the middle.
    var least = longer(SLOW_TEST, slowest.get(slowest.size() / 2).took().multipliedBy(10));
    var slow = slowest.stream().filter(test -> test.took().compareTo(least) >= 0).toList();
    var all = between(slowest);
    if (all.compareTo(SLOW_SUITE) < 0 || between(slow).multipliedBy(2).compareTo(all) < 0) {
      return Optional.empty();
    }
    return Optional.of(
        Found.of(Check.SLOW_TESTS, share(slow, slowest.size(), all))
            .taking(new Slow(slow, all))
            .fixedBy(
                new Fix("", "make them faster: every mutant they reach runs them again", false))
            .opening(Optional.of(Help.docs(version) + "guides/troubleshooting/#a-few-slow-tests")));
  }

  /// `12 of 640 tests take 91% of the test time, 3m02s of 3m20s`.
  private static String share(List<SlowTest> slow, int tests, Duration all) {
    var took = between(slow);
    return "%d of %d tests take%s %d%% of the test time, %s of %s"
        .formatted(
            slow.size(),
            tests,
            slow.size() == 1 ? "s" : "",
            took.toMillis() * 100 / all.toMillis(),
            HumanText.seconds(took),
            HumanText.seconds(all));
  }

  private static Duration between(List<SlowTest> tests) {
    return tests.stream().map(SlowTest::took).reduce(Duration.ZERO, Duration::plus);
  }

  private static Duration longer(Duration one, Duration other) {
    return one.compareTo(other) > 0 ? one : other;
  }

  /// A full run nobody waits for on each change, and where it goes instead.
  private Optional<Found> longRun() {
    var took = times.took();
    if (took.compareTo(LONG_RUN) < 0) {
      return Optional.empty();
    }
    var full = took.compareTo(WEEKLY_RUN) < 0 ? "every night" : "once a week or before a release";
    return Optional.of(
        Found.of(
                Check.LONG_RUN,
                "The last full run took %s, too long for every pull request".formatted(hours(took)))
            .fixedBy(
                new Fix(
                    on.apply("run --since=origin/main"),
                    "on pull requests; the full run " + full,
                    false)));
  }

  /// `42m`, `3h10m`: a long time, to the minute.
  private static String hours(Duration took) {
    return took.toHours() == 0
        ? took.toMinutes() + "m"
        : "%dh%02dm".formatted(took.toHours(), took.toMinutesPart());
  }
}
