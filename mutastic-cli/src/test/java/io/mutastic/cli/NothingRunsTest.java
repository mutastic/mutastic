package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// When there are no tests to run, when the tests measure nothing, or the worker running them
/// stops: a module with code and no tests (an admin server) is every mutant not covered, the honest
/// score, rather than a worker that can't start; tests that pass and reach nothing stop the run; a
/// worker that stops is reported at once.
class NothingRunsTest {
  private static final Path SAMPLE = Path.of(System.getProperty("mutastic.samples"), "pricing");

  @TempDir Path work;

  @Test
  void everyMutantIsNotCovered() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("pricing"));
    delete(project.resolve("src/test"));

    var run = Samples.mutastic("run", project.toString(), "--format=brief", "--report=none");

    assertThat(run.exit()).isEqualTo(Main.FAILED);
    assertThat(run.out())
        .contains("     Tests  none found (mutastic runs JUnit Platform tests)")
        .contains("     Score  0.0%")
        .doesNotContain("internal error");
  }

  /// Test classes that are only helpers declare no test, so the module has none: a report with
  /// every mutant not covered, as with no test classes at all. Before, the run stopped as if tests
  /// had been there and not run.
  @Test
  void onlyHelpersInTheTestsIsEveryMutantNotCovered() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("pricing"));
    delete(project.resolve("src/test"));
    var fixtures = project.resolve("src/test/java/com/example/pricing/Fixtures.java");
    Files.createDirectories(fixtures.getParent());
    Files.writeString(
        fixtures,
        """
        package com.example.pricing;

        final class Fixtures {
          static Pricing pricing() {
            return new Pricing();
          }
        }
        """);

    var run = Samples.mutastic("run", project.toString(), "--format=brief");

    assertThat(run.exit()).isEqualTo(Main.FAILED);
    assertThat(run.out())
        .contains("     Tests  none found (mutastic runs JUnit Platform tests)")
        .contains("     Score  0.0%");
    assertThat(project.resolve("build/mutastic/mutation.json")).exists();
  }

  /// Tests that are there and don't run, here every one disabled, stop the run: scored, that would
  /// be a 0% that blames the tests, when it's mutastic that didn't run them.
  @Test
  void testsThatDontRunStopTheRun() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("pricing"));
    delete(project.resolve("src/test/java"));
    var disabled = project.resolve("src/test/java/com/example/pricing/PricingTest.java");
    Files.createDirectories(disabled.getParent());
    Files.writeString(
        disabled,
        """
        package com.example.pricing;

        import org.junit.jupiter.api.Disabled;
        import org.junit.jupiter.api.Test;

        class PricingTest {
          @Disabled
          @Test
          void prices() {}
        }
        """);

    var run = Samples.mutastic("run", project.toString(), "--format=brief", "--report=none");

    assertThat(run.exit()).isEqualTo(Main.USAGE);
    assertThat(run.err())
        .contains("mutastic: no test ran in pricing, so there's nothing to judge a mutant by.")
        .doesNotContain("internal error");
    assertThat(run.out()).doesNotContain("Score");
  }

  /// Tests left out, every one, by `--exclude-tests` stop the run as tests that didn't run, said as
  /// what left them out, not as tests the JUnit Platform couldn't run: a class left out whole, or
  /// each of its methods.
  @Test
  void everyTestLeftOutSaysSo() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("pricing"));
    var methods =
        "com.example.pricing.PricingTest#bigOrdersGetTenPercentOff,"
            + "com.example.pricing.PricingTest#smallOrdersPayFullPrice,"
            + "com.example.pricing.PricingTest#shippingIsFreeFromTheThreshold";

    for (var leftOut : List.of("com.example.pricing.PricingTest", methods)) {
      var run =
          Samples.mutastic(
              "run", project.toString(), "--report=none", "--exclude-tests=" + leftOut);

      assertThat(run.exit()).isEqualTo(Main.USAGE);
      assertThat(run.err())
          .contains(
              "mutastic: no test ran in pricing: every test it runs was left out by"
                  + " --exclude-tests or mutastic.yaml's exclude-tests:, so there's nothing to"
                  + " judge a mutant by. Leave out fewer than all of them. Left out: com.example")
          .doesNotContain("JUnit Platform");
    }
  }

  /// Tests that ran and passed while the coverage pass recorded nothing measured nothing: the run
  /// stops and says so, rather than scoring every mutant not covered. Seen with a coverage agent
  /// that kept mutastic's probes out of a Quarkus project; a suite that never calls the code is the
  /// same evidence, and the honest way to get it here.
  @Test
  void testsThatPassAndReachNothingStopTheRun() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("pricing"));
    delete(project.resolve("src/test"));
    Samples.writeTestReachingNothing(project);

    var run = Samples.mutastic("run", project.toString(), "--format=brief", "--report=none");

    assertThat(run.exit()).isEqualTo(Main.USAGE);
    assertThat(run.err())
        .contains("1 test ran and passed in pricing, but the coverage pass recorded no line")
        .contains("here the tests' JVM arguments load none")
        .doesNotContain("internal error");
    assertThat(run.out()).doesNotContain("Score");
  }

  /// A run of only some mutants may well be of a class no test reaches: there, not covered is the
  /// honest answer, and it's given.
  @Test
  void aRunOfSomeMutantsReachingNothingIsScored() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("pricing"));
    delete(project.resolve("src/test"));
    Samples.writeTestReachingNothing(project);

    var run =
        Samples.mutastic(
            "run", project.toString(), "--shard=1/2", "--format=brief", "--report=none");

    assertThat(run.exit()).isEqualTo(Main.FAILED);
    assertThat(run.out()).contains("     Score  0.0%");
  }

  /// A test that ends its JVM (`System.exit`, a native crash) takes the worker with it: the run
  /// says so at once. Before, it waited out the coverage pass's 10-minute limit and then called it
  /// a timeout, so the message alone shows which happened. The cause is a test, not mutastic: it
  /// names the test, and exits as tests failing with no mutant in do.
  @Test
  void aWorkerThatStopsIsReportedAtOnce() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("pricing"));
    Files.writeString(
        project.resolve("src/test/java/com/example/pricing/HaltsTest.java"),
        """
        package com.example.pricing;

        import org.junit.jupiter.api.Test;

        class HaltsTest {
          @Test
          void halts() {
            Runtime.getRuntime().halt(3);
          }
        }
        """);

    var run = Samples.mutastic("run", project.toString(), "--format=brief", "--report=none");

    assertThat(run.exit()).isEqualTo(Main.TESTS_FAIL);
    assertThat(run.err())
        .contains(
            "mutastic: the tests' JVM stopped during the coverage pass, with no mutant in, while"
                + " com.example.pricing.HaltsTest#halts ran.\n"
                + "A test that calls System.exit, or crashes the JVM, stops it. The end of its"
                + " output says which:\n  tail -n 40 ")
        .doesNotContain("internal error");
  }

  private static void delete(Path directory) throws IOException {
    try (Stream<Path> paths = Files.walk(directory)) {
      for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
        Files.delete(path);
      }
    }
  }
}
