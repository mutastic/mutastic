package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// A project's own security provider, in the `providers` sample: its tests register it with the
/// JVM's provider list and ask for its digest by name. They keep their message in a static, so a
/// catch runs again in a fresh class loader before it counts. That list outlasts a loader, and
/// `Security.addProvider` ignores a name already there, so the fresh run got the worker's loader's
/// provider, never the mutant, and every catch was taken for stale state: all seven were reported
/// missed, though every test fails against each of them.
class ProvidersTest {
  private static final Path SAMPLE = Path.of(System.getProperty("mutastic.samples"), "providers");

  @TempDir static Path work;

  private static List<String> mutants;

  @BeforeAll
  static void runTheSample() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("providers"));
    var run = Samples.mutastic("run", project.toString(), "--workers=1", "--format=jsonl");
    mutants =
        run.out().lines().filter(line -> line.contains("\"reason\":\"mutant-finished\"")).toList();
  }

  @Test
  void aMutantOfAClassTheJdkMakesFromAProviderIsCaught() {
    assertThat(mutants).hasSize(7).allMatch(line -> line.contains("\"status\":\"Killed\""));
  }

  /// With the worker's own fix for the provider list turned off, a fresh run gets the worker's
  /// loader's provider, never the mutant, and the tests pass without running its code: each mutant
  /// a catch was run again for is not reached, out of the score, not missed (decision 71).
  @Test
  void aMutantItsTestsPassWithoutRunningIsNotReached() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("providers-kept"));
    java.nio.file.Files.writeString(
        project.resolve("build.gradle.kts"),
        "\ntasks.test { jvmArgs(\"-Dmutastic.keepProviders=true\") }\n",
        java.nio.file.StandardOpenOption.APPEND);
    var run = Samples.mutastic("run", project.toString(), "--workers=1", "--format=jsonl");
    var finished =
        run.out().lines().filter(line -> line.contains("\"reason\":\"mutant-finished\"")).toList();
    assertThat(finished).as(run.out() + run.err()).hasSize(7);
    assertThat(finished).noneMatch(line -> line.contains("\"status\":\"Survived\""));
    assertThat(finished).anyMatch(line -> line.contains("\"status\":\"NotReached\""));
    assertThat(run.out()).contains("\"notReached\":");
  }
}
