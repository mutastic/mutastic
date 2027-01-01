package io.mutastic.report;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.report.ReportedRun.SourceFile;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/// Reading `mutation.json` back, as `mutastic doctor` does.
class ReportedRunTest {
  @TempDir Path work;

  @Test
  void eachFilesMutantsAreCountedAsTheScoreCountsThem() throws IOException {
    var report =
        ReportedRun.read(
                written(
                    """
                    {"files": {
                       "src/A.java": {"mutants": [
                          {"status": "Killed"}, {"status": "Timeout"}, {"status": "Survived"},
                          {"status": "NoCoverage"}, {"status": "Ignored"}, {"status": "NotReached"}]},
                       "src/B.java": {"mutants": []}},
                     "mutastic": {"threshold": 70, "startedAt": "2026-12-30T16:04:11Z"}}
                    """))
            .orElseThrow();

    assertThat(report.files()).contains(new SourceFile("src/A.java", 6, 2, 1, 1));
    assertThat(report.mutants()).isEqualTo(6);
    assertThat(report.threshold()).isEqualTo(70);
    assertThat(report.startedAt()).contains(Instant.parse("2026-12-30T16:04:11Z"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "{", "[]", "{\"files\": 3}"})
  void whatIsntAReportIsNone(String text) throws IOException {
    assertThat(ReportedRun.read(written(text))).isEmpty();
  }

  @Test
  void noFileIsNone() {
    assertThat(ReportedRun.read(work.resolve("mutation.json"))).isEmpty();
  }

  private Path written(String text) throws IOException {
    return Files.writeString(work.resolve("mutation.json"), text);
  }
}
