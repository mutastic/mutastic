package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// Lombok before 1.18.34, in the `lombok-old` sample: `@Data`'s `equals` and `canEqual` carry no
/// `@lombok.Generated`, and are skipped as Lombok's all the same, told by its `canEqual`.
class LombokOldTest {
  private static final Path SAMPLE = Path.of(System.getProperty("mutastic.samples"), "lombok-old");

  @TempDir Path work;

  @Test
  void anUnmarkedLombokEqualsIsSkippedAsGenerated() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("lombok-old"));

    var run = Samples.mutastic("run", project.toString(), "--format=jsonl", "--report=none");

    var equality =
        run.out()
            .lines()
            .filter(line -> line.contains("\"reason\":\"mutant-finished\""))
            .filter(
                line ->
                    line.contains("\"method\":\"equals(")
                        || line.contains("\"method\":\"canEqual("))
            .toList();
    assertThat(equality)
        .isNotEmpty()
        .allMatch(line -> line.contains("\"status\":\"Ignored\""))
        .allMatch(line -> line.contains("Lombok wrote it"));
    assertThat(run.out()).contains("\"score\":100.0");
  }
}
