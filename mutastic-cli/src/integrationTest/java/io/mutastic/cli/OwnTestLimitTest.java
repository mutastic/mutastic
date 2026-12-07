package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/// A test that hangs stops at its own limit, not at the run's (decision 26): the run's limit is
/// every covering test's added up, so a mutant forty fast tests reach, the first of which spins,
/// ran for over forty seconds before; it now stops at the 10s floor. Seen on jsoup, whose mutants
/// hundreds of tests reach ran to the ten-minute ceiling.
class OwnTestLimitTest {
  private static final Path SAMPLE = Path.of(System.getProperty("mutastic.samples"), "spin");

  /// `chunk` returns 0, so `writeAll` never gets further.
  private static final String SPINS = "m8bd6496a";

  private static final int TESTS = 40;

  @TempDir Path work;

  @Test
  void aHungTestStopsAtItsOwnLimit() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("spin"));
    Files.writeString(
        project.resolve("src/test/java/com/example/spin/ManyChunksTest.java"), manyTests());

    var run = Samples.mutastic("run", project.toString(), "--only=" + SPINS, "--format=jsonl");

    List<JsonNode> finished =
        run.out()
            .lines()
            .map(JsonMapper.shared()::readTree)
            .filter(event -> event.path("reason").asString("").equals("mutant-finished"))
            .toList();
    assertThat(finished).as(run.out() + run.err()).hasSize(1);
    var spun = finished.getFirst();
    assertThat(spun.path("status").asString("")).isEqualTo("Timeout");
    assertThat(spun.path("coveredBy").size()).isGreaterThan(TESTS);
    var took = Duration.ofMillis(spun.path("durationMs").asLong());
    assertThat(took).isBetween(Duration.ofSeconds(10), Duration.ofSeconds(30));
    // the spinning test's own limit is a fraction of a second, so the 10s floor stopped it
    assertThat(spun.path("limitMs").asLong()).as("%s", spun).isEqualTo(10_000);
  }

  /// Forty tests of the write loop, each as fast as `ChunksTest`'s.
  private static String manyTests() {
    var methods =
        IntStream.rangeClosed(1, TESTS)
            .mapToObj(
                at ->
                    """
                      @Test
                      void writes%d() {
                        assertEquals(1, Chunks.writeAll(%d));
                      }
                    """
                        .formatted(at, at))
            .collect(Collectors.joining("\n"));
    return """
        package com.example.spin;

        import static org.junit.jupiter.api.Assertions.assertEquals;

        import org.junit.jupiter.api.Test;

        class ManyChunksTest {
        %s}
        """
        .formatted(methods);
  }
}
