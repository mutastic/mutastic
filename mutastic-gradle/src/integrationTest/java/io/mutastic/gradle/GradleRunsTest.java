package io.mutastic.gradle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import io.mutastic.api.BuildArguments;
import io.mutastic.api.BuildErrors;
import io.mutastic.api.BuildTool;
import io.mutastic.api.BuildTool.SetupFailed;
import io.mutastic.api.Wrappers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/// The integration tests of GradleTest's subject, which run the commands it gives.
class GradleRunsTest {
  /// A build in a directory with a space: the commands mutastic prints run as they're copied, a
  /// shell reading the wrapper's path and the build's directory as one word each, run with the
  /// wrapper, with `sh` or with the Gradle on the PATH.
  @Test
  @DisabledOnOs(value = OS.WINDOWS, disabledReason = "a POSIX shell reads the command")
  void aBuildInADirectoryWithASpaceGetsCommandsThatRunAsTheyreCopied(@TempDir Path work)
      throws Exception {
    var directory = Files.createDirectories(work.resolve("My Projects/app"));
    Files.writeString(directory.resolve("settings.gradle.kts"), "");
    var wrapper = executable(directory.resolve("gradlew"));
    var request = new BuildTool.Request(directory, ":", directory.resolve("build"), ".", "test");
    var real = directory.toRealPath().toString();
    var filter = List.of("-p", real, "test", "--tests", "com.example.PricingTest.bigOrders");

    var command =
        GradleSetup.testCommand(request, "com.example.PricingTest#bigOrders", BuildArguments.NONE);

    assertThat(command).startsWith("'" + wrapper.toRealPath() + "' -p '" + real + "' test");
    assertThat(argv(command)).isEqualTo(concat(List.of(wrapper.toRealPath().toString()), filter));

    assertThat(wrapper.toFile().setExecutable(false)).isTrue();

    assertThat(
            argv(
                GradleSetup.testCommand(
                    request, "com.example.PricingTest#bigOrders", BuildArguments.NONE)))
        .isEqualTo(concat(List.of("sh", wrapper.toRealPath().toString()), filter));

    Files.delete(wrapper);
    var path = onPath(work);
    var onPath =
        BuildErrors.command(
            GradleSetup.gradle(directory, path).command(),
            directory,
            "-p",
            List.of("test", "--tests", "'com.example.PricingTest.bigOrders'"));

    assertThat(argv(onPath)).isEqualTo(concat(List.of("gradle"), filter));
  }

  private static List<String> concat(List<String> first, List<String> rest) {
    return java.util.stream.Stream.concat(first.stream(), rest.stream()).toList();
  }

  /// The words `sh` reads in `command`.
  private static List<String> argv(String command) throws Exception {
    var process = new ProcessBuilder("sh", "-c", "printf '%s\\n' " + command).start();
    var words = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    assertThat(process.waitFor()).isZero();
    return words.lines().toList();
  }

  /// A Gradle whose JVM couldn't start a thread can say so and then wait for that thread forever.
  /// The run ends with what it said, and its client is gone, with the daemon it started.
  @Test
  @DisabledOnOs(value = OS.WINDOWS, disabledReason = "the wrapper standing in for Gradle is sh")
  void aBuildThatCouldntStartAThreadEndsWithWhatItSaid(@TempDir Path directory) throws Exception {
    Files.writeString(directory.resolve("settings.gradle.kts"), "");
    var daemon = directory.resolve("daemon.pid");
    var said =
        "Exception in thread \"ForkJoinPool.commonPool-worker-4\" java.lang.OutOfMemoryError:"
            + " unable to create native thread: possibly out of memory or process/resource limits"
            + " reached";
    executable(
        Files.writeString(
            directory.resolve("gradlew"),
            """
            #!/bin/sh
            sleep 600 &
            echo $! > '%s'
            echo 'Starting a Gradle Daemon (subsequent builds will be faster)'
            echo '%s'
            echo '    at java.base/java.lang.Thread.start0(Native Method)'
            wait
            """
                .formatted(daemon, said)));
    var request =
        new BuildTool.Request(directory, ":", directory.resolve("build/mutastic"), ".", "test");

    var failed =
        assertTimeoutPreemptively(
            Duration.ofSeconds(60),
            () ->
                catchThrowableOfType(
                    SetupFailed.class,
                    () -> GradleSetup.read(request, BuildArguments.NONE, Duration.ofMillis(500))));

    assertThat(failed.code()).isEqualTo("build-failed");
    assertThat(failed.getMessage())
        .startsWith(directory.getFileName() + " doesn't build, before any mutant is in it.")
        .contains("Gradle says:\n  " + said + "\n")
        .contains("so mutastic ended it.");
    ProcessHandle.of(Long.parseLong(Files.readString(daemon).strip()))
        .ifPresent(started -> assertThat(started.onExit()).succeedsWithin(Duration.ofSeconds(10)));
  }

  private static final String PROGRAM = Wrappers.WINDOWS ? "gradle.bat" : "gradle";

  /// A PATH with a `gradle` on it, in `directory/bin`.
  private static String onPath(Path directory) throws Exception {
    executable(Files.createDirectories(directory.resolve("bin")).resolve(PROGRAM));
    return directory.resolve("bin").toString();
  }

  private static Path executable(Path file) throws Exception {
    if (!Files.exists(file)) {
      Files.writeString(file, "#!/bin/sh\n");
    }
    assertThat(file.toFile().setExecutable(true)).isTrue();
    return file;
  }
}
