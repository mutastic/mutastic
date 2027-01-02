package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.Report;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/// A run's times (decision 88), kept and read back for the run on record alone.
class RunTimesTest {
  private static final Map<String, Duration> TESTS =
      Map.of("a.T#adds()", Duration.ofMillis(12), "a.T#tab\tand\nline", Duration.ofSeconds(3));

  /// With the build: longer than the report's own time.
  private static final Duration TOOK = Duration.ofMillis(61_005);

  @TempDir Path work;

  private static RunRecord record(String operators, String code) {
    return new RunRecord("p", operators, code, "t", OptionalDouble.empty(), Map.of());
  }

  private static Report report(Map<String, Duration> tests) {
    return new Report(
            "p",
            25,
            List.of(),
            tests.size(),
            List.of(),
            Duration.ZERO,
            1,
            1,
            Duration.ofSeconds(60),
            List.of(),
            Optional.empty(),
            List.of(),
            List.of(),
            Optional.empty(),
            Duration.ZERO)
        .withTestTimes(tests);
  }

  @Test
  void areReadBackForTheirRecordAlone() {
    RunTimes.keep(work, record("o", "c"), report(TESTS), TOOK);

    assertThat(RunTimes.read(work, record("o", "c"))).contains(new RunTimes("o", "c", TOOK, TESTS));
    assertThat(RunTimes.read(work, record("other", "c"))).isEmpty();
    assertThat(RunTimes.read(work, record("o", "other"))).isEmpty();
  }

  /// Shares put together ran no test here: the times of a run before them aren't theirs.
  @Test
  void aRunWithNoTestsTimesLeavesNone() {
    RunTimes.keep(work, record("o", "c"), report(TESTS), TOOK);
    RunTimes.keep(work, record("o", "c"), report(Map.of()), TOOK);

    assertThat(work.resolve(RunTimes.FILE)).doesNotExist();
    assertThat(RunTimes.read(work, record("o", "c"))).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "operators\to\ncode\tc\n", "operators\to\ncode\tc\ntook\tlong\n"})
  void unreadableTimesAreNone(String text) throws IOException {
    Files.writeString(work.resolve(RunTimes.FILE), text);

    assertThat(RunTimes.read(work, record("o", "c"))).isEmpty();
  }
}
