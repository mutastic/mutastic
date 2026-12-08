package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// A Kotlin class's mutants are placed in its own file, under whichever source root the build
/// compiles it from, in the `kotlin-source-roots` sample: Kotlin Multiplatform 1.9 with the `java`
/// plugin, as picnic has it, whose `java` source set has only the JVM target's own directories.
/// `Tally` is in `commonMain`, which only the JVM compilation names, and `Report.kt` in `jvmMain`
/// mentions it: with `commonMain` missing, `Tally`'s mutants were placed in `Report.kt`.
class KotlinSourceRootsTest {
  private static final Path SAMPLE =
      Path.of(System.getProperty("mutastic.samples"), "kotlin-source-roots");

  @TempDir Path work;

  @Test
  void aClassInTheSharedSourcesIsPlacedInItsOwnFile() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("kotlin-source-roots"));
    // Gradle 8.6, which Kotlin 1.9 needs, runs on JDK 17, not the JDK the tests run on.
    var jdk17 = System.getProperty("mutastic.jdk17").replace('\\', '/');
    Files.writeString(project.resolve("gradle.properties"), "org.gradle.java.home=" + jdk17 + "\n");

    var listed = Samples.mutastic("mutants", project.toString());

    assertThat(listed.out().lines().filter(line -> line.startsWith("m")))
        .isNotEmpty()
        .allMatch(line -> line.contains(" src/"))
        .anyMatch(line -> line.contains(" src/commonMain/kotlin/demo/Tally.kt:"))
        .filteredOn(line -> line.contains("Tally."))
        .allMatch(line -> line.contains(" src/commonMain/kotlin/demo/Tally.kt:"));
  }
}
