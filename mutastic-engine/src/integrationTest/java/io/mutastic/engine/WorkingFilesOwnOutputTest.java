package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/// What the tests made, changed or deleted in the working directory, mutastic's own work directory,
/// version control's and the build tools' left out (decision 37).
///
/// The integration test, which runs a JVM of its own; [WorkingFilesTest] has the rest.
class WorkingFilesOwnOutputTest {
  @TempDir Path directory;

  /// The same, found as a run finds it, from its own stdout: `mutastic run > full-run.jsonl`. On
  /// macOS `/dev/stdout` gives the file's inode with another device, so a key read from the file
  /// matched it on Linux and not there (mutastic#439). Windows has no such path, and leaves nothing
  /// out.
  @Test
  @DisabledOnOs(OS.WINDOWS)
  void theRunsOwnStdoutIsNotTheTestsWhereverItRuns() throws Exception {
    var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    var process =
        new ProcessBuilder(
                java,
                "-cp",
                System.getProperty("java.class.path"),
                OwnOutput.class.getName(),
                directory.toString())
            .redirectOutput(directory.resolve("full-run.jsonl").toFile())
            .redirectError(ProcessBuilder.Redirect.PIPE)
            .start();
    var written = new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);

    assertThat(process.waitFor()).as(written).isZero();
    assertThat(written.strip()).isEqualTo("[execution_log.db]");
  }

  /// Lists `args[0]` with this process's own outputs left out, writes to stdout and a file there,
  /// and says on stderr what it found written.
  static final class OwnOutput {
    private OwnOutput() {}

    public static void main(String[] args) throws Exception {
      var directory = Path.of(args[0]);
      var files = WorkingFiles.of(directory, List.of(directory.resolve("build/mutastic")));
      System.out.println("{\"reason\":\"progress\"}");
      System.out.flush();
      Files.writeString(directory.resolve("execution_log.db"), "a test's");
      System.err.println(files.written());
    }
  }
}
