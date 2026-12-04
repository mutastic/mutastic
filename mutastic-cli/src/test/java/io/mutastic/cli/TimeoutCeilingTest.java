package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/// `timeout-ceiling:` caps what one mutant's tests may take, under the floor of ten seconds too
/// (decision 26): `samples/spin`'s write loop never ends when a chunk takes nothing, and the mutant
/// is stopped at the ceiling, timed out with a note that says so, in the card, `verify` and the
/// report; the events keep their schema's `Timeout`. The Rust edition's `samples.rs` has the same.
class TimeoutCeilingTest {
  private static final Path SAMPLE = Path.of(System.getProperty("mutastic.samples"), "spin");

  /// `chunk` returns 0, so `writeAll` never gets further.
  private static final String SPINS = "m8bd6496a";

  private static final String NOTE =
      "its tests ran for the most a mutant's tests may, 2.0s (timeout-ceiling:)";

  @TempDir Path work;

  @Test
  void aMutantStoppedAtTheCeilingSaysSo() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("spin"));
    Files.writeString(project.resolve("mutastic.yaml"), "timeout-ceiling: 2s\n");

    var card = Samples.mutastic("run", project.toString(), "--only=" + SPINS, "--format=full");
    assertThat(card.exit()).as(card.err()).isEqualTo(Main.PASSED);
    assertThat(card.out() + card.err()).contains(SPINS + " is caught: " + NOTE);

    var verified = Samples.mutastic("verify", SPINS, project.toString());
    assertThat(verified.exit()).as(verified.err()).isEqualTo(Main.PASSED);
    assertThat(verified.out() + verified.err())
        .contains(SPINS + " is caught by a timeout: " + NOTE);

    var run = Samples.mutastic("run", project.toString(), "--format=jsonl");
    List<JsonNode> finished =
        run.out()
            .lines()
            .map(JsonMapper.shared()::readTree)
            .filter(event -> event.path("reason").asString("").equals("mutant-finished"))
            .filter(event -> event.path("id").asString("").equals(SPINS))
            .toList();
    assertThat(finished).as(run.out()).hasSize(1);
    assertThat(finished.getFirst().path("status").asString("")).isEqualTo("Timeout");
    assertThat(finished.getFirst().has("statusReason")).as("%s", finished.getFirst()).isFalse();
    // The mutant's own time, not the run's: the run builds the project first, which on a slow
    // runner can take most of ten seconds by itself. Stopped at the 2s ceiling, the mutant's tests
    // ran at least that long and far short of the 10s floor the ceiling goes under.
    var took = Duration.ofMillis(finished.getFirst().path("durationMs").asLong());
    assertThat(took).isBetween(Duration.ofSeconds(2), Duration.ofMillis(9_999));
    // stopped at what was left under the 2s ceiling, which the run's own limit was past
    var limit = finished.getFirst().path("limitMs").asLong(-1);
    assertThat(limit).as("%s", finished.getFirst()).isBetween(1L, 2_000L);
    assertThat(
            run.out()
                .lines()
                .map(JsonMapper.shared()::readTree)
                .filter(event -> event.path("reason").asString("").equals("mutant-finished"))
                .filter(event -> !event.path("status").asString("").equals("Timeout")))
        .as("only a timed-out mutant has a limit")
        .noneMatch(event -> event.has("limitMs"));

    var report =
        JsonMapper.shared()
            .readTree(Files.readString(project.resolve("build/mutastic/mutation.json")));
    var reasons =
        report.path("files").properties().stream()
            .flatMap(file -> file.getValue().path("mutants").valueStream())
            .filter(mutant -> mutant.path("id").asString("").equals(SPINS))
            .map(mutant -> mutant.path("statusReason").asString(""))
            .toList();
    assertThat(reasons)
        .containsExactly(
            "the tests ran for the most a mutant's tests may, 2.0s (timeout-ceiling:)");
  }
}
