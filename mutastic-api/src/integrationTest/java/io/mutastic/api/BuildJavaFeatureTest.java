package io.mutastic.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// The build runs on the JDK it was given, not on mutastic's.
///
/// The integration tests of BuildJavaTest's subject, which ask a JDK by running its `java`.
class BuildJavaFeatureTest {

  @Test
  void aJdksFeatureVersionIsReadFromItsReleaseFile(@TempDir Path jdk) throws Exception {
    Files.writeString(jdk.resolve("release"), "IMPLEMENTOR=\"x\"\nJAVA_VERSION=\"25.0.1\"\n");

    assertThat(BuildJava.feature(Map.of("JAVA_HOME", jdk.toString()))).hasValue(25);
    assertThat(BuildJava.fromRelease("JAVA_VERSION=\"1.8.0_392\"")).hasValue(8);
    assertThat(BuildJava.fromRelease("JAVA_VERSION=\"21\"")).hasValue(21);
    assertThat(BuildJava.fromRelease("nothing")).isEqualTo(OptionalInt.empty());
  }

  /// This JVM's own java, found on the PATH, as a build without JAVA_HOME finds it.
  @Test
  void withoutJavaHomeItsTheJavaOnThePath() {
    var bin = Path.of(System.getProperty("java.home"), "bin");

    assertThat(BuildJava.feature(Map.of("PATH", bin.toString())))
        .hasValue(Runtime.version().feature());
    assertThat(BuildJava.feature(Map.of("PATH", ""))).isEmpty();
  }
}
