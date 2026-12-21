package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// `.mutastic/baseline.yaml` of a build of modules: each module's entries are added once beside the
/// others', which stay exactly as they were, and pruning one module drops none of another's.
class BaselineFileTest {
  @TempDir Path project;

  private static final Baseline.Entry APP =
      new Baseline.Entry("m00000a01", "com.example.app.Checkout#total, line 9", "`+` becomes `-`");
  private static final Baseline.Entry CORE =
      new Baseline.Entry("m00000c01", "com.example.core.Fees#fee, line 6", "`<` becomes `<=`");
  private static final Baseline.Entry CORE_TOO =
      new Baseline.Entry("m00000c02", "com.example.core.Fees#fee, line 9", "`/` becomes `*`");

  @Test
  void aProjectOfOneModuleIsWrittenAsBefore() throws Exception {
    Baseline.write(project, "defaults", List.of(CORE));

    assertThat(Files.readString(project.resolve(Baseline.FILE)))
        .doesNotContain("modules:", "module:")
        .endsWith(
            """
            operators: defaults
            baseline:
              - id: m00000c01
                at: 'com.example.core.Fees#fee, line 6'
                change: '`<` becomes `<=`'
            """);
    assertThat(Baseline.modules(project)).containsExactly(":");
    assertThat(Baseline.idsOf(project, ":")).containsExactly("m00000c01");
  }

  @Test
  void aSecondModuleIsAddedAndTheFirstStaysAsItWas() throws Exception {
    Baseline.write(project, "defaults", ":core", List.of(CORE, CORE_TOO));
    var file = project.resolve(Baseline.FILE);
    var first = Files.readString(file);

    Baseline.write(project, "defaults", ":app", List.of(APP));
    var both = Files.readString(file);

    assertThat(both)
        .contains("modules: [':core', ':app']\n")
        .contains(first.substring(first.indexOf("  - id:")))
        .endsWith(
            """
              - id: m00000a01
                at: 'com.example.app.Checkout#total, line 9'
                change: '`+` becomes `-`'
                module: ':app'
            """);
    assertThat(Baseline.modules(project)).containsExactly(":core", ":app");
    assertThat(Baseline.idsOf(project, ":core")).containsExactly("m00000c01", "m00000c02");
    assertThat(Baseline.idsOf(project, ":app")).containsExactly("m00000a01");
    assertThat(Baseline.ids(project)).containsExactly("m00000c01", "m00000c02", "m00000a01");
  }

  @Test
  void pruningOneModulesMutantLeavesTheOthersWhole() throws Exception {
    Baseline.write(project, "defaults", ":core", List.of(CORE, CORE_TOO));
    Baseline.write(project, "defaults", ":app", List.of(APP));

    int dropped = Baseline.prune(project, Set.of("m00000c01"));

    assertThat(dropped).isEqualTo(1);
    assertThat(Baseline.idsOf(project, ":core")).containsExactly("m00000c02");
    assertThat(Baseline.idsOf(project, ":app")).containsExactly("m00000a01");
    assertThat(Baseline.modules(project)).containsExactly(":core", ":app");
    assertThat(Files.readString(project.resolve(Baseline.FILE))).doesNotContain("Fees#fee, line 6");
  }

  /// A baseline from before modules were listed: its entries are the build's own, `:`'s, and stay.
  @Test
  void aBaselineFromBeforeModulesKeepsItsEntriesAsTheBuildsOwn() throws Exception {
    Baseline.write(project, "defaults", List.of(CORE));
    var file = project.resolve(Baseline.FILE);
    var before = Files.readString(file);

    Baseline.write(project, "defaults", ":app", List.of(APP));

    assertThat(Files.readString(file))
        .contains("modules: [':', ':app']\n")
        .contains(before.substring(before.indexOf("  - id:")));
    assertThat(Baseline.idsOf(project, ":")).containsExactly("m00000c01");
    assertThat(Baseline.idsOf(project, ":app")).containsExactly("m00000a01");
  }

  /// The mutants that timed out follow the misses, under `timeouts:`, and are read apart from them
  /// (decision 85): `ids` is the misses alone, as `gate` and `next` read it.
  @Test
  void theTimeoutsFollowTheMissesAndAreReadApart() throws Exception {
    Baseline.write(project, "defaults", ":", new Baseline.Taken(List.of(CORE), List.of(CORE_TOO)));

    assertThat(Files.readString(project.resolve(Baseline.FILE)))
        .endsWith(
            """
            baseline:
              - id: m00000c01
                at: 'com.example.core.Fees#fee, line 6'
                change: '`<` becomes `<=`'
            # These timed out when the baseline was taken, which counts as caught: one missed now \
            isn't new.
            timeouts:
              - id: m00000c02
                at: 'com.example.core.Fees#fee, line 9'
                change: '`/` becomes `*`'
            """);
    assertThat(Baseline.ids(project)).containsExactly("m00000c01");
    assertThat(Baseline.timeouts(project)).containsExactly("m00000c02");
    assertThat(Baseline.idsOf(project, ":")).containsExactly("m00000c01");
  }

  /// A second module's misses and timeouts each join their own list, the first's as they were.
  @Test
  void aSecondModulesTimeoutsJoinTheTimeouts() throws Exception {
    Baseline.write(
        project, "defaults", ":core", new Baseline.Taken(List.of(CORE), List.of(CORE_TOO)));
    Baseline.write(project, "defaults", ":app", new Baseline.Taken(List.of(), List.of(APP)));

    assertThat(Baseline.ids(project)).containsExactly("m00000c01");
    assertThat(Baseline.timeouts(project)).containsExactly("m00000c02", "m00000a01");
    assertThat(Baseline.idsOf(project, ":core")).containsExactly("m00000c01");
    assertThat(Baseline.idsOf(project, ":app")).isEmpty();
    assertThat(Files.readString(project.resolve(Baseline.FILE)))
        .containsOnlyOnce("timeouts:")
        .endsWith(
            """
                module: ':core'
              - id: m00000a01
                at: 'com.example.app.Checkout#total, line 9'
                change: '`+` becomes `-`'
                module: ':app'
            """);
  }

  /// Pruning drops a miss the tests catch now, and leaves the timeouts as they are.
  @Test
  void pruningLeavesTheTimeouts() throws Exception {
    Baseline.write(project, "defaults", ":", new Baseline.Taken(List.of(CORE), List.of(CORE_TOO)));

    assertThat(Baseline.prune(project, Set.of("m00000c01"))).isEqualTo(1);

    assertThat(Baseline.ids(project)).isEmpty();
    assertThat(Baseline.timeouts(project)).containsExactly("m00000c02");
  }

  /// A baseline with no timeouts has no list, and one written before them reads as it did.
  @Test
  void aBaselineWithoutTimeoutsReadsAsBefore() throws Exception {
    Baseline.write(project, "defaults", List.of(CORE));

    assertThat(Files.readString(project.resolve(Baseline.FILE))).doesNotContain("timeouts");
    assertThat(Baseline.timeouts(project)).isEmpty();
    assertThat(Baseline.idsIn("baseline:\n  - id: m00000c01\n")).containsExactly("m00000c01");
    assertThat(Baseline.timeoutsIn("baseline:\n  - id: m00000c01\n")).isEmpty();
  }

  /// A module's name with a quote in it is written and read back as YAML quotes it.
  @Test
  void aQuoteInAModulesNameIsDoubled() throws Exception {
    Baseline.write(project, "defaults", ":it's", List.of(APP));

    assertThat(Files.readString(project.resolve(Baseline.FILE)))
        .contains("modules: [':it''s']\n", "    module: ':it''s'\n");
    assertThat(Baseline.modules(project)).containsExactly(":it's");
    assertThat(Baseline.idsOf(project, ":it's")).containsExactly("m00000a01");
  }
}
