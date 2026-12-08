package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// A class whose source the build generates into its own build directory, in the
/// `generated-sources` sample: `Schema`, which a task writes to `build/generated/demo`, a source
/// root the build declares, as Netflix DGS's codegen does. Its mutants are skipped as generated,
/// not counted as code no test reaches.
class GeneratedSourcesTest {
  private static final Path SAMPLE =
      Path.of(System.getProperty("mutastic.samples"), "generated-sources");

  @TempDir Path work;

  @Test
  void aClassInAGeneratedRootIsSkippedAsGenerated() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("generated-sources"));

    var run = Samples.mutastic("run", project.toString(), "--format=jsonl", "--report=none");

    var schema =
        run.out().lines().filter(line -> line.contains("\"class\":\"demo.Schema\"")).toList();
    assertThat(schema)
        .isNotEmpty()
        .allMatch(line -> line.contains("\"status\":\"Ignored\""))
        .allMatch(line -> line.contains("in build/generated/demo, which the build generates"));
    assertThat(run.out()).contains("\"noCoverage\":0");
  }
}
