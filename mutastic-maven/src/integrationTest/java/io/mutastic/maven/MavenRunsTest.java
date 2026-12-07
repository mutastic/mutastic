package io.mutastic.maven;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.BuildArguments;
import io.mutastic.api.BuildErrors;
import io.mutastic.api.BuildTool;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/// The integration test of MavenTest's subject, which runs the commands it gives.
class MavenRunsTest {

  /// A build in a directory with a space: the commands mutastic prints run as they're copied, a
  /// shell reading the wrapper's path and the build's directory as one word each, run with the
  /// wrapper, with `sh` or with the Maven on the PATH.
  @Test
  @DisabledOnOs(value = OS.WINDOWS, disabledReason = "a POSIX shell reads the command")
  void aBuildInADirectoryWithASpaceGetsCommandsThatRunAsTheyreCopied(@TempDir Path work)
      throws Exception {
    var directory = Files.createDirectories(work.resolve("My Projects/app"));
    Files.createDirectories(directory.resolve(".mvn/wrapper"));
    var wrapper = executable(directory.resolve("mvnw"));
    var request = new BuildTool.Request(directory, ":", directory.resolve("target"), ".", "test");
    var real = directory.toRealPath().toString();
    var filter = List.of("-f", real, "test", "-Dtest=PricingTest#bigOrders");

    var command =
        MavenSetup.testCommand(request, "com.example.PricingTest#bigOrders", BuildArguments.NONE);

    assertThat(command).startsWith("'" + wrapper.toRealPath() + "' -f '" + real + "' test");
    assertThat(argv(command)).isEqualTo(concat(List.of(wrapper.toRealPath().toString()), filter));

    assertThat(wrapper.toFile().setExecutable(false)).isTrue();

    assertThat(
            argv(
                MavenSetup.testCommand(
                    request, "com.example.PricingTest#bigOrders", BuildArguments.NONE)))
        .isEqualTo(concat(List.of("sh", wrapper.toRealPath().toString()), filter));

    Files.delete(wrapper);
    var onPath =
        BuildErrors.command(
            MavenSetup.mvn(directory, onPath(work)).command(),
            directory,
            "-f",
            List.of("test", "-Dtest='PricingTest#bigOrders'"));

    assertThat(argv(onPath)).isEqualTo(concat(List.of("mvn"), filter));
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

  /// A PATH with an `mvn` on it, in `directory/bin`.
  private static String onPath(Path directory) throws Exception {
    executable(Files.createDirectories(directory.resolve("bin")).resolve("mvn"));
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
