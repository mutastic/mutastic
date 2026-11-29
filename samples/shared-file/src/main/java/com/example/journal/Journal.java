package com.example.journal;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

/// Entries kept in `journal.txt` in the working directory, as an embedded database keeps its file
/// at a relative path.
public final class Journal {
  private static final Path FILE = Path.of("journal.txt");

  private Journal() {}

  /// Starts afresh: the file deleted.
  public static void reset() {
    try {
      Files.deleteIfExists(FILE);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /// Adds an entry.
  public static void add(String entry) {
    try {
      Files.writeString(FILE, entry + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /// The entries, in the order they were added.
  public static List<String> entries() {
    try {
      return Files.exists(FILE) ? Files.readAllLines(FILE) : List.of();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /// The fee for an amount: free under 10, then 1 per 10 started. Nothing checks 10 itself.
  public static int fee(int amount) {
    if (amount < 10) {
      return 0;
    }
    return (amount + 9) / 10;
  }
}
