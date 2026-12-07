package io.mutastic.cli;

import static io.mutastic.cli.Samples.mutastic;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// A build of modules keeps one baseline, at its root, and takes each module into it once, in the
/// `modules` sample: `:app`, whose test catches everything it reaches, and `:core`, whose tests
/// leave out a fee of 10. Taking `:core` after `:app` once stopped with "there's a baseline
/// already", and at the build's root the commands offered were `mutastic run`'s.
class ModuleBaselineTest {
  private static final Path SAMPLE = Path.of(System.getProperty("mutastic.samples"), "modules");

  @TempDir Path work;

  /// Each module goes in once, beside the others, whose entries stay as they were: `:app` with
  /// none, so only `modules:` says it was taken. Pruning `:core` drops only `:core`'s.
  @Test
  void eachModuleIsTakenOnceAndPrunedAlone() throws Exception {
    var build = Samples.copy(SAMPLE, work.resolve("modules"));
    var file = build.resolve(Baseline.FILE);

    var app = mutastic("baseline", build.toString(), ":app");
    var withApp = Files.readString(file);
    var core = mutastic("baseline", build.toString(), ":core");
    var withBoth = Files.readString(file);
    var appAgain = mutastic("baseline", build.toString(), ":app");
    var coreAgain = mutastic("baseline", build.toString(), ":core");

    assertThat(app.exit()).as(app.err()).isEqualTo(Main.PASSED);
    assertThat(core.exit()).as(core.err()).isEqualTo(Main.PASSED);
    assertThat(core.out())
        .startsWith(
            "mutastic: 1 mutant of :core no test catches is added to .mutastic/baseline.yaml");
    assertThat(withBoth).contains("modules: [':app', ':core']").contains("    module: ':core'");
    assertThat(entries(withBoth)).startsWith(entries(withApp));
    assertThat(Baseline.idsOf(build, ":core")).hasSize(1);
    assertThat(Baseline.idsOf(build, ":app")).isEmpty();
    for (var again : java.util.List.of(appAgain, coreAgain)) {
      assertThat(again.exit()).isEqualTo(Main.FAILED);
    }
    assertThat(coreAgain.err())
        .endsWith(
            "mutastic: the baseline in .mutastic/baseline.yaml has :core's mutants already."
                + " `mutastic baseline :core --prune` drops its mutants the tests catch now; it's"
                + " never rewritten to take in new misses, which would hide them\n");
    assertThat(Files.readString(file)).isEqualTo(withBoth);

    var test = build.resolve("core/src/test/java/com/example/core/FeesTest.java");
    Files.writeString(
        test,
        Files.readString(test)
            .replace(
                "assertEquals(0, ", "assertEquals(1, new Fees().fee(10));\n    assertEquals(0, "));
    var pruned = mutastic("baseline", build.toString(), ":core", "--prune");

    assertThat(pruned.out())
        .as(pruned.err())
        .startsWith("mutastic: 1 of the baseline's mutants is caught now");
    assertThat(Baseline.idsOf(build, ":core")).isEmpty();
    assertThat(Files.readString(file)).contains("modules: [':app', ':core']");
  }

  /// A baseline from before modules were listed, of `:core`: taking `:core` into it again is
  /// refused, by its mutants, and `:app` is added. Its entries count as the build's own.
  @Test
  void aBaselineFromBeforeModulesTakesAModuleItHasNot() throws Exception {
    var build = Samples.copy(SAMPLE, work.resolve("modules"));
    var file = build.resolve(Baseline.FILE);
    assertThat(mutastic("baseline", build.toString(), ":core").exit()).isEqualTo(Main.PASSED);
    var before =
        Files.readString(file)
            .replace("modules: [':core']\n", "")
            .replace("    module: ':core'\n", "");
    Files.writeString(file, before);

    var core = mutastic("baseline", build.toString(), ":core");
    var app = mutastic("baseline", build.toString(), ":app");

    assertThat(core.exit()).isEqualTo(Main.FAILED);
    // After what progress said: refused once the run shows the baseline holds its mutants.
    assertThat(core.err())
        .contains("\nmutastic: the baseline in .mutastic/baseline.yaml has :core's");
    assertThat(app.exit()).as(app.err()).isEqualTo(Main.PASSED);
    assertThat(Files.readString(file))
        .contains("modules: [':', ':app']")
        .contains(before.substring(before.indexOf("baseline:\n")));
  }

  /// At the build's root, the commands offered for its modules are the one typed, with its options,
  /// and they work as printed.
  @Test
  void atTheRootTheCommandsOfferedAreTheOneTyped() throws Exception {
    var build = Samples.copy(SAMPLE, work.resolve("modules"));

    var root = mutastic("baseline", build.toString(), "--workers=1");

    assertThat(root.exit()).isEqualTo(Main.USAGE);
    assertThat(root.err())
        .endsWith(
            """
            Its modules with Java code are :app and :core. To test one:
              mutastic baseline %1$s :app --workers=1
              mutastic baseline %1$s :core --workers=1
            """
                .formatted(build));
    assertThat(mutastic("baseline", build.toString(), ":app", "--workers=1").exit())
        .isEqualTo(Main.PASSED);
  }

  /// A baseline's text after `baseline:`.
  private static String entries(String baseline) {
    return baseline.substring(baseline.indexOf("baseline:\n") + "baseline:\n".length());
  }
}
