package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/// What the tests made, changed or deleted in the working directory, mutastic's own work directory,
/// version control's and the build tools' left out (decision 37).
class WorkingFilesTest {
  @TempDir Path directory;

  @Test
  void aFileMadeChangedOrDeletedIsWrittenAndMutasticsOwnIsNot() throws Exception {
    var work = Files.createDirectories(directory.resolve("build/mutastic"));
    Files.writeString(directory.resolve("kept.txt"), "kept");
    Files.writeString(directory.resolve("changed.db"), "before");
    Files.writeString(directory.resolve("deleted.lock"), "");
    Files.createDirectories(directory.resolve(".git"));
    var files = WorkingFiles.of(directory, List.of(work));

    Files.writeString(directory.resolve("changed.db"), "after, and longer");
    Files.delete(directory.resolve("deleted.lock"));
    Files.writeString(Files.createDirectories(directory.resolve("data")).resolve("made.txt"), "x");
    Files.writeString(work.resolve("worker.log"), "the run's own");
    Files.writeString(directory.resolve(".git/index"), "version control's");
    Files.writeString(
        Files.createDirectories(directory.resolve(".gradle/9.2")).resolve("lock"), "Gradle's");

    assertThat(files.written()).containsExactly("changed.db", "data/made.txt", "deleted.lock");
  }

  /// The run's own output, `mutastic run > full-run.jsonl` in the project's directory, grows all
  /// through the pass: it's the run's, known by the file it is, and the tests don't write it.
  @Test
  void theRunsOwnOutputIsNotTheTests() throws Exception {
    var output = Files.writeString(directory.resolve("full-run.jsonl"), "");
    var key = Files.readAttributes(output, BasicFileAttributes.class).fileKey();
    var outputs = key == null ? Set.of() : Set.of(key);
    var files = WorkingFiles.of(directory, List.of(directory.resolve("build/mutastic")), outputs);

    Files.writeString(output, "{\"reason\":\"progress\"}\n");
    Files.writeString(directory.resolve("execution_log.db"), "a test's");

    assertThat(files.written())
        .containsExactlyElementsOf(
            key == null
                ? List.of("execution_log.db", "full-run.jsonl")
                : List.of("execution_log.db"));
  }

  /// A clean copy has every file the listing reads but those changed since (decision 79): the run's
  /// leftovers aren't in it, the project's files are, and mutastic's own work directory isn't.
  @Test
  void aCleanCopyLeavesOutWhatChanged() throws Exception {
    var work = Files.createDirectories(directory.resolve("build/mutastic"));
    Files.writeString(Files.createDirectories(directory.resolve("src")).resolve("A.java"), "a");
    Files.writeString(directory.resolve("journal.db"), "clean");
    var files = WorkingFiles.of(directory, List.of(work));

    Files.writeString(directory.resolve("journal.db"), "a mutated run's row");
    Files.writeString(directory.resolve("outbox.txt"), "left behind");
    Files.writeString(work.resolve("worker.log"), "the run's own");
    var copy = Files.createDirectories(work.resolve("clean-copy"));

    assertThat(files.copyCleanTo(copy)).contains(List.of("journal.db", "outbox.txt"));
    assertThat(copy.resolve("src/A.java")).hasContent("a");
    assertThat(copy.resolve("journal.db")).doesNotExist();
    assertThat(copy.resolve("outbox.txt")).doesNotExist();
    assertThat(copy.resolve("build/mutastic")).doesNotExist();
  }

  /// With nothing changed, there's nothing a clean copy would leave out, and none is made.
  @Test
  void noCleanCopyWhenNothingChanged() throws Exception {
    Files.writeString(directory.resolve("kept.txt"), "kept");
    var files = WorkingFiles.of(directory, List.of(directory.resolve("build/mutastic")));
    var copy = Files.createDirectories(directory.resolve("build/mutastic/clean-copy"));

    assertThat(files.copyCleanTo(copy)).isEmpty();
    assertThat(copy.resolve("kept.txt")).doesNotExist();
  }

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

  /// A file rewritten with the same size is seen by when it was changed.
  @Test
  void aFileRewrittenAtTheSameSizeIsWritten() throws Exception {
    var file = directory.resolve("execution_log.db");
    Files.writeString(file, "same");
    Files.setLastModifiedTime(file, FileTime.from(Instant.parse("2026-01-01T00:00:00Z")));
    var files = WorkingFiles.of(directory, List.of(directory.resolve("build/mutastic")));

    Files.writeString(file, "same");

    assertThat(files.written()).containsExactly("execution_log.db");
  }

  /// A work directory elsewhere, as a relative one read from another directory names it, or one on
  /// another drive on Windows, leaves nothing out.
  @Test
  void aWorkDirectoryElsewhereLeavesNothingOut(@TempDir Path elsewhere) throws Exception {
    var files = WorkingFiles.of(directory, List.of(elsewhere.resolve("build/mutastic")));

    Files.writeString(directory.resolve("journal.txt"), "opened");

    assertThat(files.written()).containsExactly("journal.txt");
  }

  @Test
  void nothingWrittenIsNothing() throws Exception {
    Files.writeString(directory.resolve("kept.txt"), "kept");

    assertThat(WorkingFiles.of(directory, List.of(directory.resolve("build/mutastic"))).written())
        .isEmpty();
  }

  @Test
  void theNoteNamesTwoFilesAndHowManyMore() {
    assertThat(WorkingFiles.note(List.of("execution_log.db")))
        .isEqualTo(
            "tests write execution_log.db in the working directory, so mutants ran one at a time");
    assertThat(WorkingFiles.note(List.of("a.db", "b.db")))
        .startsWith("tests write a.db and b.db in the working directory");
    assertThat(WorkingFiles.note(List.of("a.db", "a.db-shm", "a.db-wal", "b.lock")))
        .startsWith("tests write a.db, a.db-shm and 2 more in the working directory");
  }
}
