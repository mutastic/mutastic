package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// Test classes that pass only in the order the build runs them, in the `order-dependent` sample
/// (decision 36): `ABootstrapTest` sets a static of `Loggers` for the whole JVM, `BResetTest` puts
/// it back, and `CLocalLoggerTest` needs it as it was. A mutant only A and C reach runs them as A,
/// then C, the slowest, and C fails whatever the mutant does. `sorted()`'s `<` becoming `<=` is
/// equivalent, its names never equal: counted as C's catch, it was caught by no test. Now the two
/// run once more with no mutant in, C fails there too, and the mutant is judged on the full suite,
/// which passes with it.
class OrderDependentTest {
  private static final Path SAMPLE =
      Path.of(System.getProperty("mutastic.samples"), "order-dependent");

  private static final String C = "demo.CLocalLoggerTest#aLocalLoggerStartsWithLoggingUnset";

  @TempDir static Path work;

  private static Path project;
  private static List<String> events;

  @BeforeAll
  static void runTheSample() throws Exception {
    project = Samples.copy(SAMPLE, work.resolve("order-dependent"));
    var run =
        Samples.mutastic(
            "run", project.toString(), "--workers=1", "--format=jsonl", "--report=json");
    events = run.out().lines().toList();
  }

  @Test
  void anEquivalentMutantOnlyAnOrderDependentTestFailedAgainstIsMissed() {
    assertThat(mutant("`<` becomes `<=`")).contains("\"status\":\"Survived\"");
    assertThat(events).noneMatch(line -> line.contains("\"reason\":\"mutant-revised\""));
  }

  /// C's catch of the condition always true holds on the full suite: its other catches count, and
  /// the false-catch guard, running it on its own in a loader of its own, finds it passes there.
  /// Run after A in the worker's loader, it failed, so it was named flaky and the run failed.
  @Test
  void itsOtherCatchesCountAndTheRunPasses() {
    assertThat(mutant("`a.compareTo(b) < 0` is always true"))
        .contains("\"status\":\"Killed\"")
        .contains("\"caughtBy\":\"" + C + "\"");
    assertThat(events.getLast()).contains("\"passed\":true").contains("\"score\":83.3");
  }

  @Test
  void theTestIsNamedOrderDependentNotFlaky() throws Exception {
    var finished =
        events.stream().filter(line -> line.contains("\"reason\":\"run-finished\"")).findFirst();
    assertThat(finished)
        .hasValueSatisfying(
            line ->
                assertThat(line)
                    .contains(
                        "\"orderDependent\":[{\"test\":\""
                            + C
                            + "\",\"after\":[\"demo.ABootstrapTest#bootstrapSetsLoggingUp\"],")
                    .contains("\"flaky\":[]")
                    .contains("\"likelyFlaky\":[]"));
    assertThat(Files.readString(project.resolve("build/mutastic/mutation.json")))
        .contains("\"orderDependent\":[{\"test\":\"" + C + "\"");
  }

  @Test
  void everyFormatSaysIt() {
    var said =
        "order-dependent: CLocalLoggerTest#aLocalLoggerStartsWithLoggingUnset fails after"
            + " ABootstrapTest#bootstrapSetsLoggingUp when run without the full suite, with no"
            + " mutant in;";
    var agent = Samples.mutastic("run", project.toString(), "--workers=1", "--format=agent").out();
    assertThat(agent).contains("\n" + said);
    var full = Samples.mutastic("run", project.toString(), "--workers=1", "--format=full").out();
    assertThat(full).contains(" ! " + said);
  }

  /// The one mutant of `Loggers` with `description`.
  private static String mutant(String description) {
    var found =
        events.stream()
            .filter(line -> line.contains("\"reason\":\"mutant-finished\""))
            .filter(line -> line.contains("\"description\":\"" + description + "\""))
            .toList();
    assertThat(found).as(description).hasSize(1);
    return found.getFirst();
  }
}
