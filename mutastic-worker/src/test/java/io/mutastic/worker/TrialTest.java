package io.mutastic.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;

import io.mutastic.worker.fixture.FailsAfterAll;
import io.mutastic.worker.fixture.PassesAndFails;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;

/// Tests run together say which plainly pass, and nothing else.
class TrialTest {
  private static final String MIXED = PassesAndFails.class.getName();
  private static final String PASSES = MIXED + "#passes";
  private static final String FAILS = MIXED + "#fails";
  private static final String ONE_CASE_FAILS = MIXED + "#oneCaseFails(int)";
  private static final String AFTER_ALL = FailsAfterAll.class.getName() + "#passes";
  private static final String NEVER_RUN = MIXED + "#neverRun";

  private final List<Integer> running = new ArrayList<>();

  @Test
  void onlyTestsThatRanAndDidntFailPassed() {
    var trial = tried(PassesAndFails.class, FAILS, PASSES, ONE_CASE_FAILS, NEVER_RUN);

    assertThat(trial.passed()).containsExactly(PASSES);
  }

  /// Which test a class's teardown failed for isn't known, so none passed.
  @Test
  void noneIsSaidToPassWhenItsClassFails() {
    assertThat(tried(FailsAfterAll.class, AFTER_ALL).passed()).isEmpty();
  }

  /// A failure outside the tests asked for says something else went wrong.
  @Test
  void noneIsSaidToPassWhenATestNotAskedForFails() {
    assertThat(tried(PassesAndFails.class, PASSES).passed()).isEmpty();
  }

  /// Each case of a parameterized test is its test, and between tests none is running.
  @Test
  void saysEachTestsPlaceAsItStartsAndNoneAsItEnds() {
    tried(PassesAndFails.class, FAILS, PASSES, ONE_CASE_FAILS);

    assertThat(running).hasSize(8).containsOnlyOnce(1, 2);
    assertThat(running.stream().filter(place -> place == 3)).hasSize(2);
    assertThat(IntStream.range(0, 8).filter(at -> at % 2 == 1).map(running::get)).containsOnly(0);
  }

  @Test
  void theFirstRunsOnItsOwnThenEachTrialIsLonger() {
    assertThat(IntStream.of(0, 1, 5, 21).map(Trial::next)).containsExactly(1, 4, 16, 64);
  }

  private Trial tried(Class<?> tests, String... asked) {
    var trial = new Trial(List.of(asked), Worker::id, running::add);
    LauncherFactory.create()
        .execute(
            LauncherDiscoveryRequestBuilder.request().selectors(selectClass(tests)).build(), trial);
    return trial;
  }
}
