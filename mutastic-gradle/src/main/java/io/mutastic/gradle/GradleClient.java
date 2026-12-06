package io.mutastic.gradle;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/// A Gradle client mutastic started, waited for until it exits. A Gradle whose JVM couldn't start a
/// thread, as when the machine is at its limit of threads, can say so and then wait for that thread
/// forever, its client with it. So a client that has said so, and then nothing more for a while, is
/// ended, and so is one still running when mutastic exits: each with what it started, such as its
/// daemon.
final class GradleClient {
  private GradleClient() {}

  /// What a JVM says when it couldn't start a thread.
  static final String NO_THREAD = "OutOfMemoryError: unable to create native thread";

  /// How long a build that couldn't start a thread is given to say anything more.
  static final Duration STRANDED = Duration.ofSeconds(60);

  /// How often the client is looked at while it runs.
  private static final Duration LOOK = Duration.ofMillis(250);

  /// How the client ended: its exit status, and the line it said it couldn't start a thread with,
  /// when mutastic ended it for that.
  record Exit(int status, Optional<String> stranded) {}

  /// Waits for `client`, whose output goes to `log`; ends it once it has said it couldn't start a
  /// thread and then nothing for `stranded`, and if mutastic exits or is interrupted first.
  static Exit waitFor(Process client, Path log, Duration stranded)
      throws IOException, InterruptedException {
    var ending = Thread.ofPlatform().name("mutastic-gradle-ending").unstarted(() -> end(client));
    Runtime.getRuntime().addShutdownHook(ending);
    try {
      return watched(client, new Said(log), stranded);
    } catch (InterruptedException | IOException | RuntimeException e) {
      end(client);
      throw e;
    } finally {
      try {
        Runtime.getRuntime().removeShutdownHook(ending);
      } catch (IllegalStateException e) {
        // mutastic is exiting: the hook ends the client
      }
    }
  }

  private static Exit watched(Process client, Said said, Duration stranded)
      throws IOException, InterruptedException {
    while (!client.waitFor(LOOK.toMillis(), TimeUnit.MILLISECONDS)) {
      said.read();
      var noThread = said.noThread();
      if (noThread.isPresent() && said.quiet().compareTo(stranded) >= 0) {
        end(client);
        return new Exit(client.waitFor(), noThread);
      }
    }
    return new Exit(client.exitValue(), Optional.empty());
  }

  /// The client and every process it started, its daemon among them when it started one.
  private static void end(Process client) {
    var started = client.descendants().toList();
    started.forEach(ProcessHandle::destroyForcibly);
    client.destroyForcibly();
  }

  /// What the client has said so far: the line it said it couldn't start a thread with, if it has,
  /// and when it last said anything.
  private static final class Said {
    private final Path log;
    private long read;
    private long lastSaid = System.nanoTime();
    private final ByteArrayOutputStream line = new ByteArrayOutputStream();
    private Optional<String> noThread = Optional.empty();

    Said(Path log) {
      this.log = log;
    }

    /// Reads what the client said since it was last read.
    void read() throws IOException {
      if (!Files.exists(log) || Files.size(log) <= read) {
        return;
      }
      try (var channel = FileChannel.open(log, StandardOpenOption.READ)) {
        var buffer = ByteBuffer.allocate((int) Math.min(channel.size() - read, 1 << 16));
        int count = channel.read(buffer, read);
        if (count <= 0) {
          return;
        }
        read += count;
        lastSaid = System.nanoTime();
        for (int at = 0; at < count; at++) {
          add(buffer.get(at));
        }
      }
    }

    /// A byte of what the client said: lines are read whole, so a character split between reads is
    /// too.
    private void add(byte said) {
      if (said != '\n') {
        line.write(said);
        return;
      }
      var whole = line.toString(StandardCharsets.UTF_8);
      if (noThread.isEmpty() && whole.contains(NO_THREAD)) {
        noThread = Optional.of(whole.strip());
      }
      line.reset();
    }

    Optional<String> noThread() {
      return noThread;
    }

    /// How long since the client last said anything.
    Duration quiet() {
      return Duration.ofNanos(System.nanoTime() - lastSaid);
    }
  }
}
