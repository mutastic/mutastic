package io.mutastic.gradle.plugin;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.gradle.api.Project;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;

/// How a run is set, lowest first: the plugin's defaults, the `mutastic { }` extension, a task's
/// own properties, then `-Pmutastic.<name>` on the command line, for one run.
class MutasticTaskTest {
  private final Project project = ProjectBuilder.builder().build();

  MutasticTaskTest() {
    project.getPluginManager().apply("java");
    project.getPluginManager().apply(MutasticPlugin.class);
  }

  @Test
  void thePluginsDefaults() {
    assertThat(task("mutasticRun").configured())
        .containsEntry("reports", "json,html")
        .containsEntry("suggestions", "true")
        .containsEntry("confirmCatches", "false")
        .containsEntry("testsFrom", "")
        .doesNotContainKeys(
            "threshold", "workers", "format", "since", "eachMutant", "failOnNew", "forceCoverage");
  }

  /// A threshold the build doesn't set isn't passed on: `--fail-on-new` holds the score to any it's
  /// given, so a default passed as one would fail a build for its old misses.
  @Test
  void failingOnNewMissesPassesNoThresholdUnlessOneIsSet() {
    var extension = project.getExtensions().getByType(MutasticExtension.class);
    extension.getFailOnNew().set(true);
    assertThat(task("mutasticRun").configured())
        .containsEntry("failOnNew", "true")
        .doesNotContainKey("threshold");

    extension.getThreshold().set(80);
    assertThat(task("mutasticRun").configured()).containsEntry("threshold", "80");
  }

  @Test
  void theBuildFileOverTheDefaultsAndATaskOverTheBuildFile() {
    var extension = project.getExtensions().getByType(MutasticExtension.class);
    extension.getThreshold().set(60);
    extension.getTestsFrom().set(List.of(":app", ":web"));
    extension.getFailOnNew().set(true);
    extension.getForceCoverage().set(true);
    task("mutasticRun").getThreshold().set(70);

    assertThat(task("mutasticRun").configured())
        .containsEntry("threshold", "70")
        .containsEntry("testsFrom", ":app,:web")
        .containsEntry("failOnNew", "true")
        .containsEntry("forceCoverage", "true");
    assertThat(task("mutasticVerify").configured()).containsEntry("threshold", "60");
  }

  /// mutastic runs on JDK 25, or on the project's JDK when that's newer: a JDK reads class files
  /// only as new as itself.
  @Test
  void mutasticRunsOnTheProjectsJdkWhenItsNewer() {
    var toolchain =
        project
            .getExtensions()
            .getByType(org.gradle.api.plugins.JavaPluginExtension.class)
            .getToolchain()
            .getLanguageVersion();
    var gradles = Integer.parseInt(org.gradle.api.JavaVersion.current().getMajorVersion());
    var unset = MutasticPlugin.engineJdk(project).get().asInt();
    toolchain.set(org.gradle.jvm.toolchain.JavaLanguageVersion.of(17));
    var older = MutasticPlugin.engineJdk(project).get().asInt();
    toolchain.set(org.gradle.jvm.toolchain.JavaLanguageVersion.of(27));
    var newer = MutasticPlugin.engineJdk(project).get().asInt();

    assertThat(unset).isEqualTo(Math.max(25, gradles));
    assertThat(older).isEqualTo(25);
    assertThat(newer).isEqualTo(27);
  }

  /// A list on the command line replaces the build file's, rather than adding to it.
  @Test
  void theCommandLineOverBoth() {
    var extension = project.getExtensions().getByType(MutasticExtension.class);
    extension.getThreshold().set(60);
    extension.getTestsFrom().set(List.of(":app", ":web"));

    var settings =
        MutasticTask.settings(
            task("mutasticRun").configured(),
            Map.of("mutastic.threshold", "50", "mutastic.testsFrom", ":api"));

    assertThat(settings).containsEntry("threshold", "50").containsEntry("testsFrom", ":api");
  }

  private MutasticTask task(String name) {
    return (MutasticTask) project.getTasks().getByName(name);
  }
}
