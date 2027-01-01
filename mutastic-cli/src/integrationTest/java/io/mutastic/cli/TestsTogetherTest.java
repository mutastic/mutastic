package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/// A mutant's tests are tried together once the first has passed, to find those that pass without
/// starting JUnit for each. What they do there decides nothing else: here one test hangs among
/// them, and the mutant is what its tests make it when each runs on its own, in order.
class TestsTogetherTest {
  private static final Path SAMPLE = Path.of(System.getProperty("mutastic.samples"), "spin");

  /// `chunk` returns 0, so `writeAll` never gets further.
  private static final String SPINS = "m8bd6496a";

  @TempDir Path work;

  @Test
  void aTestThatFailsBeforeTheOneThatHangsCatchesTheMutant() throws Exception {
    var mutant =
        ran(
            """
              @Test
              void takesFive() throws Exception {
                Thread.sleep(150);
                assertEquals(5, Chunks.chunk(5));
              }
            """);

    assertThat(mutant.path("status").asString("")).as("%s", mutant).isEqualTo("Killed");
    assertThat(mutant.path("caughtBy").asString(""))
        .isEqualTo("com.example.spin.ChunksTest#takesFive");
    assertThat(mutant.path("testsRun").asInt()).isEqualTo(2);
  }

  @Test
  void aTestThatHangsAmongOthersTimesOutAtItsOwnLimit() throws Exception {
    var mutant = ran("");

    assertThat(mutant.path("status").asString("")).as("%s", mutant).isEqualTo("Timeout");
    assertThat(mutant.path("limitMs").asLong()).isEqualTo(10_000);
  }

  /// The mutant's result with three tests, slower one by one: one that passes, `second`, and one
  /// that hangs; and one more after them, as a trial takes four.
  private JsonNode ran(String second) throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("spin"));
    Files.writeString(
        project.resolve("src/test/java/com/example/spin/ChunksTest.java"),
        """
        package com.example.spin;

        import static org.junit.jupiter.api.Assertions.assertEquals;

        import org.junit.jupiter.api.Test;

        class ChunksTest {
          @Test
          void takesNothingOfNothing() {
            assertEquals(0, Chunks.chunk(0));
          }

        %s
          @Test
          void writes() throws Exception {
            Thread.sleep(400);
            assertEquals(1, Chunks.writeAll(5));
          }

          @Test
          void takesNothingLater() throws Exception {
            Thread.sleep(700);
            assertEquals(0, Chunks.chunk(0));
          }
        }
        """
            .formatted(second));
    var run = Samples.mutastic("run", project.toString(), "--only=" + SPINS, "--format=jsonl");
    var finished =
        run.out()
            .lines()
            .map(JsonMapper.shared()::readTree)
            .filter(event -> event.path("reason").asString("").equals("mutant-finished"))
            .toList();
    assertThat(finished).as(run.out() + run.err()).hasSize(1);
    return finished.getFirst();
  }
}
