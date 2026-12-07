package com.example.outbox;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

/// Messages kept in `outbox.txt` in the working directory until they're sent, as an embedded
/// database keeps its journal at a relative path. Nothing clears it: a message a run leaves there
/// is still there for the next run.
public final class Outbox {
  private static final Path FILE = Path.of("outbox.txt");

  private Outbox() {}

  /// Sends `message`: kept in the outbox while it's on its way, and taken out once it's gone.
  public static String send(String message) {
    try {
      Files.writeString(FILE, message + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
      String sent = "sent " + message;
      forget(message);
      return sent;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /// The messages not sent yet.
  public static List<String> unsent() {
    try {
      return Files.exists(FILE) ? Files.readAllLines(FILE) : List.of();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static void forget(String message) throws IOException {
    var left = new ArrayList<>(Files.readAllLines(FILE));
    left.remove(message);
    Files.write(FILE, left);
  }
}
