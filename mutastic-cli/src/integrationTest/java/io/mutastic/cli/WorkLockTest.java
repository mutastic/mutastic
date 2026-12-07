package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// A run on a module another process's run holds waits for it, says so, and then gets the whole
/// result; a second run in the same JVM doesn't wait on the first.
class WorkLockTest {
  private static final Path SAMPLE = Path.of(System.getProperty("mutastic.samples"), "pricing");

  @TempDir Path work;

  @Test
  void aRunWaitsForAnotherProcesssRunOnTheModule() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("pricing"));
    var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    var holder =
        new ProcessBuilder(
                java,
                "-cp",
                System.getProperty("java.class.path"),
                LockHolder.class.getName(),
                project.resolve("build/mutastic").toString())
            .redirectErrorStream(true)
            .start();
    try (var said =
        new BufferedReader(
            new InputStreamReader(holder.getInputStream(), StandardCharsets.UTF_8))) {
      assertThat(said.readLine()).isEqualTo("held true");
      var run =
          CompletableFuture.supplyAsync(
              () -> Samples.mutastic("run", project.toString(), "--format=jsonl"));
      Thread.sleep(2000);
      assertThat(run).as("it waits while the other run holds the module").isNotDone();
      holder.getOutputStream().close();
      var result = run.get(5, TimeUnit.MINUTES);

      assertThat(result.err())
          .contains("mutastic: waiting for another mutastic run on this module");
      assertThat(result.out()).contains("\"reason\":\"run-finished\"");
    } finally {
      holder.destroy();
    }
  }

  @Test
  void aRunInsideAnotherInTheSameJvmDoesntWaitOnIt() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("pricing"));
    var module = project.resolve("build/mutastic");
    var outer = WorkLock.hold(module, System.err);
    try {
      var inner = Samples.mutastic("run", project.toString(), "--format=jsonl");
      assertThat(inner.err()).doesNotContain("waiting");
      assertThat(inner.out()).contains("\"reason\":\"run-finished\"");
    } finally {
      outer.close();
    }
  }

  @Test
  void whereTheFileSystemCantLockTheRunGoesOnHoldingNothing() {
    var module = work.resolve("module");
    var said = new java.io.ByteArrayOutputStream();
    var err = new java.io.PrintStream(said, true, StandardCharsets.UTF_8);
    var lock =
        WorkLock.hold(
            module,
            err,
            channel -> {
              throw new java.io.IOException("Operation not supported");
            });
    lock.close();
    assertThat(said.toString(StandardCharsets.UTF_8)).isEmpty();
    var again = WorkLock.hold(module, err);
    again.close();
  }

  @Test
  void anyOtherErrorLockingStopsTheRun() {
    var module = work.resolve("module");
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () ->
                WorkLock.hold(
                    module,
                    System.err,
                    channel -> {
                      throw new java.io.IOException("Input/output error");
                    }))
        .isInstanceOf(java.io.UncheckedIOException.class)
        .hasMessageContaining("Input/output error");
  }

  @Test
  void theMessagesThatMeanUnsupportedAreTheSystems() {
    assertThat(WorkLock.unsupported(new java.io.IOException("Operation not supported"))).isTrue();
    assertThat(WorkLock.unsupported(new java.io.IOException("Function not implemented"))).isTrue();
    assertThat(WorkLock.unsupported(new java.io.IOException("The request is not supported")))
        .isTrue();
    assertThat(WorkLock.unsupported(new java.io.IOException("No space left on device"))).isFalse();
  }
}
