package io.mutastic.gradle;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.Wrappers;
import io.mutastic.gradle.GradleJdks.TooOld;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// A build whose Gradle can't run on its JDK is told so, and how out, rather than what Gradle says.
///
/// The integration tests of GradleJdksTest's subject, which ask a JDK by running it.
class GradleJdksAskedTest {

  /// Read when the build fails: the wrapper's Gradle, and the JDK its JAVA_HOME names.
  @Test
  void aFailedBuildIsAskedWhetherItsGradleRunsOnItsJdk(@TempDir Path work) throws Exception {
    var build = Files.createDirectories(work.resolve("shop"));
    Files.writeString(build.resolve("settings.gradle.kts"), "");
    Files.writeString(build.resolve(Wrappers.WINDOWS ? "gradlew.bat" : "gradlew"), "");
    build.resolve(Wrappers.WINDOWS ? "gradlew.bat" : "gradlew").toFile().setExecutable(true);
    Files.createDirectories(build.resolve("gradle/wrapper"));
    Files.writeString(
        build.resolve("gradle/wrapper/gradle-wrapper.properties"),
        "distributionUrl=https\\://services.gradle.org/distributions/gradle-8.10.2-bin.zip\n");
    var jdk25 = Files.createDirectories(work.resolve("jdk-25"));
    Files.writeString(jdk25.resolve("release"), "JAVA_VERSION=\"25.0.1\"\n");
    var jdk21 = Files.createDirectories(work.resolve("jdk-21"));
    Files.writeString(jdk21.resolve("release"), "JAVA_VERSION=\"21.0.9\"\n");

    assertThat(GradleSetup.tooOld(build, Map.of("JAVA_HOME", jdk25.toString()), ""))
        .map(TooOld::newest)
        .contains(23);
    assertThat(GradleSetup.tooOld(build, Map.of("JAVA_HOME", jdk21.toString()), "")).isEmpty();
  }

  /// The Gradle on the PATH is asked too, by the version its distribution's jars name.
  @Test
  void aGradleOnThePathIsAskedWhetherItRunsOnTheJdk(@TempDir Path work) throws Exception {
    var build = Files.createDirectories(work.resolve("shop"));
    Files.writeString(build.resolve("settings.gradle"), "");
    var home = Files.createDirectories(work.resolve("gradle-8.2.1"));
    var gradle =
        Files.createDirectories(home.resolve("bin"))
            .resolve(Wrappers.WINDOWS ? "gradle.bat" : "gradle");
    Files.writeString(gradle, "");
    gradle.toFile().setExecutable(true);
    Files.writeString(
        Files.createDirectories(home.resolve("lib")).resolve("gradle-launcher-8.2.1.jar"), "");
    var jdk21 = Files.createDirectories(work.resolve("jdk-21"));
    Files.writeString(jdk21.resolve("release"), "JAVA_VERSION=\"21.0.9\"\n");
    var path = home.resolve("bin").toString();

    assertThat(GradleSetup.tooOld(build, Map.of("JAVA_HOME", jdk21.toString()), path))
        .map(TooOld::newest)
        .contains(19);
  }
}
