package io.mutastic.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/// One run at a time in a module's work directory. Two runs on one module at once (an agent's gate
/// and a person's run) would write each other's setup, staged classes, coverage and records in the
/// middle of a run, so a mutant could be judged by the other run's: a false catch. The first holds
/// `lock` in the directory until it ends; a second waits, and says so.
///
/// A run in this JVM that's already holding the directory doesn't wait on itself: a JVM can hold a
/// file's lock only once, and a gate or a test runs more than one run in the same JVM, one inside
/// or after another. So the lock is the JVM's, counted, and let go when the last run holding it
/// ends.
///
/// A file system that can't lock files, a network mount say, holds nothing, and the run goes on
/// (decision 41), as the Rust edition does: only a lock it says it doesn't support, though. Any
/// other error locking stops the run, as a run that thinks it holds the directory and doesn't could
/// be judged by another's.
final class WorkLock implements AutoCloseable {
  private static final Map<Path, Held> HELD = new HashMap<>();

  private final Path directory;

  private WorkLock(Path directory) {
    this.directory = directory;
  }

  /// The lock on `directory`, waiting for another process's run there to end, and saying so on
  /// `err`.
  static WorkLock hold(Path directory, PrintStream err) {
    return hold(directory, err, FileChannel::tryLock);
  }

  /// [#hold(Path, PrintStream)], trying the lock with `trying`.
  static WorkLock hold(Path directory, PrintStream err, Trying trying) {
    var key = directory.toAbsolutePath().normalize();
    synchronized (HELD) {
      var held = HELD.get(key);
      if (held != null) {
        held.count++;
      } else {
        HELD.put(key, new Held(take(key, err, trying)));
      }
    }
    return new WorkLock(key);
  }

  /// How a lock is tried: [FileChannel#tryLock()], or a test's stand-in for a file system.
  @FunctionalInterface
  interface Trying {
    @Nullable FileLock tryLock(FileChannel channel) throws IOException;
  }

  /// This JVM's lock on the directory's `lock` file, once another process lets it go; none where
  /// the file system can't lock.
  private static @Nullable FileLock take(Path directory, PrintStream err, Trying trying) {
    var file = directory.resolve("lock");
    var channel = open(directory, file);
    try {
      var lock = trying.tryLock(channel);
      if (lock == null) {
        err.println(
            "mutastic: waiting for another mutastic run on this module to finish (" + file + ")");
        lock = channel.lock();
      }
      return lock;
    } catch (IOException e) {
      close(channel);
      if (unsupported(e)) {
        return null;
      }
      throw new UncheckedIOException(e);
    } catch (UnsupportedOperationException e) {
      close(channel);
      return null;
    }
  }

  /// The directory's `lock` file, open for its lock, the directory made if it isn't there.
  private static FileChannel open(Path directory, Path file) {
    try {
      Files.createDirectories(directory);
      return FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /// Whether `e` says the file system doesn't lock: `ENOTSUP`, `EOPNOTSUPP` or `ENOSYS` on Unix,
  /// `ERROR_NOT_SUPPORTED` on Windows. Java gives no kind, only the system's message, so these are
  /// the messages that the Rust edition's `Unsupported` kind stands for.
  static boolean unsupported(IOException e) {
    var said = String.valueOf(e.getMessage()).toLowerCase(java.util.Locale.ROOT);
    return said.contains("not supported") || said.contains("not implemented");
  }

  private static void close(FileChannel channel) {
    try {
      channel.close();
    } catch (IOException ignored) {
      // the error that matters is the one being said
    }
  }

  @Override
  public void close() {
    synchronized (HELD) {
      var held = HELD.get(directory);
      if (held == null || --held.count > 0) {
        return;
      }
      HELD.remove(directory);
      var lock = held.lock;
      if (lock == null) {
        return;
      }
      try {
        lock.release();
        lock.channel().close();
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }
  }

  /// The JVM's lock on one directory, and how many of its runs hold it.
  private static final class Held {
    private final @Nullable FileLock lock;
    private int count = 1;

    Held(@Nullable FileLock lock) {
      this.lock = lock;
    }
  }
}
