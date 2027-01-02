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

  /// The functions with the most no test reaches come first, each at its first such line.
  @Test
  void theFunctionsNoTestReachesAreCounted() throws IOException {
    var mutant =
        """
        {"status": "%s", "location": {"start": {"line": %d}}, "mutastic": {"method": "%s"}}\
        """;
    var report =
        ReportedRun.read(
                written(
                    """
                    {"files": {
                       "src/B.java": {"mutants": [%s, %s, %s]},
                       "src/A.java": {"mutants": [%s, %s, %s, %s]}},
                     "mutastic": {"threshold": 70}}
                    """
                        .formatted(
                            mutant.formatted("NoCoverage", 9, "B.item()"),
                            mutant.formatted("NoCoverage", 7, "B.item()"),
                            mutant.formatted("Survived", 3, "B.all()"),
                            mutant.formatted("NoCoverage", 8, "A.two()"),
                            mutant.formatted("NoCoverage", 4, "A.one()"),
                            """
                            {"status": "NoCoverage", "location": {"start": {"line": 5}}}\
                            """,
                            """
                            {"status": "NoCoverage", "mutastic": {"method": "A.three()"}}\
                            """)))
            .orElseThrow();

    assertThat(report.untested())
        .containsExactly(
            new ReportedRun.Untested("B.item()", "src/B.java", 7, 2),
            new ReportedRun.Untested("A.one()", "src/A.java", 4, 1),
            new ReportedRun.Untested("A.two()", "src/A.java", 8, 1));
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

  /// A part of another shape than mutastic writes is read as though it weren't there, so the rest
  /// still counts.
  @Test
  void aPartOfAnotherShapeIsLeftOut() throws IOException {
    var report =
        ReportedRun.read(
                written(
                    """
                    {"files": {
                       "src/A.java": {"mutants": {"status": "Killed"}},
                       "src/B.java": 3,
                       "src/C.java": {"mutants": [7, {"status": "Survived"}]}},
                     "mutastic": {"threshold": "70", "startedAt": 5}}
                    """))
            .orElseThrow();

    assertThat(report.files())
        .containsExactlyInAnyOrder(
            new SourceFile("src/A.java", 0, 0, 0, 0),
            new SourceFile("src/B.java", 0, 0, 0, 0),
            new SourceFile("src/C.java", 2, 0, 1, 0));
    assertThat(report.threshold()).isZero();
    assertThat(report.startedAt()).isEmpty();
  }

  private Path written(String text) throws IOException {
    return Files.writeString(work.resolve("mutation.json"), text);
  }
}
