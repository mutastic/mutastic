package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// `mutastic doctor` as a person, an agent and a script run it (decision 87), on a project a run
/// has been through: [DoctorCommandTest] has each check.
class DoctorTest {
  private static final Path SAMPLE = Path.of(System.getProperty("mutastic.samples"), "pricing");

  @TempDir Path work;

  /// The run's own threshold decides: 95, which the pricing sample's one miss puts it below.
  @Test
  void aRunsMissesAreFoundInItsFilesAndNothingIsWritten() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("pricing"));
    var run = Samples.mutastic("run", project.toString(), "--threshold=95");
    assertThat(run.exit()).as(run.err()).isEqualTo(Main.FAILED);
    var before = files(project);

    var said = doctor(project, "--format=full");
    var agent = doctor(project, "--format=agent");
    var events = doctor(project, "--format=jsonl");

    assertThat(said.exit()).as(said.err()).isEqualTo(Main.PASSED);
    assertThat(said.out())
        .contains(" ! Your tests run this code but miss 1 of the ", "  weak-tests\n")
        .contains("     Pricing.java     1 of ", "fix  mutastic next " + project)
        .contains("From  the run on ")
        .endsWith("    Doctor  [PASS] 1 to improve · 10 fine\n");
    assertThat(agent.exit()).isEqualTo(Main.PASSED);
    assertThat(agent.out())
        .startsWith("mutastic doctor: PASS · 0 broken, 1 to improve, 10 fine\n")
        .contains("evidence: src/main/java/com/example/pricing/Pricing.java, 1 of ");
    assertThat(events.exit()).isEqualTo(Main.PASSED);
    assertThat(events.out().lines().toList())
        .hasSize(2)
        .satisfiesExactly(
            finding -> assertThat(finding).contains("\"check\":\"weak-tests\"", "\"missed\":1"),
            last -> assertThat(last).contains("\"passed\":true", "\"fine\":10"));
    assertThat(files(project)).isEqualTo(before);
  }

  @Test
  void whatsBrokenFailsTheCommand() throws Exception {
    Files.writeString(work.resolve("settings.gradle"), "");
    Files.writeString(work.resolve("mutastic.yaml"), "operators:\n  - stronger\nnonsense\n");

    var said = doctor(work);

    assertThat(said.exit()).isEqualTo(Main.FAILED);
    assertThat(said.out())
        .contains(" ✗ mutastic.yaml doesn't read, so every run stops  config-unreadable\n")
        .contains("mutastic.yaml:3\n     nonsense isn't a section; the sections are ")
        .endsWith("    Doctor  [FAIL] 1 broken · 1 to improve · 4 fine\n");
    assertThat(doctor(work, "--format=jsonl").out()).contains("\"passed\":false");
  }

  /// A format chosen for runs, in the environment, is no mistake; one typed is.
  @Test
  void itsFormatsAreItsOwn() throws Exception {
    Files.writeString(work.resolve("settings.gradle"), "");

    var typed = doctor(work, "--format=brief");
    var set = Samples.mutastic(Map.of("MUTASTIC_FORMAT", "brief"), "doctor", work.toString());
    var agents = Samples.mutastic(Map.of("MUTASTIC_AGENT", "1"), "doctor", work.toString());

    assertThat(typed.exit()).isEqualTo(Main.USAGE);
    assertThat(typed.err())
        .contains(
            "doctor takes --format=full, --format=agent or --format=jsonl, not --format=brief");
    assertThat(set.exit()).as(set.err()).isEqualTo(Main.PASSED);
    assertThat(set.out()).contains("Doctor  [PASS]");
    assertThat(agents.out()).startsWith("mutastic doctor: PASS · ");
  }

  private static Samples.Result doctor(Path project, String... options) {
    var args = new java.util.ArrayList<>(java.util.List.of("doctor", project.toString()));
    args.addAll(java.util.List.of(options));
    return Samples.mutastic(args.toArray(String[]::new));
  }

  /// Each file under `directory`, with when it was last written.
  private static Map<Path, FileTime> files(Path directory) throws IOException {
    var times = new TreeMap<Path, FileTime>();
    try (var walked = Files.walk(directory)) {
      for (var file : walked.filter(Files::isRegularFile).toList()) {
        times.put(file, Files.getLastModifiedTime(file));
      }
    }
    return times;
  }
}
