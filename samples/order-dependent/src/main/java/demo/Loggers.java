package demo;

import java.util.ArrayList;
import java.util.List;

/// Logging set up once for the whole JVM, as a logging library's global bootstrap is, and the
/// loggers' names in order.
public final class Loggers {
  private static boolean bootstrapped;

  private Loggers() {}

  /// Sets logging up for the whole JVM.
  public static void bootstrap() {
    bootstrapped = true;
  }

  /// Puts logging back as it was before any bootstrap.
  public static void reset() {
    bootstrapped = false;
  }

  public static boolean bootstrapped() {
    return bootstrapped;
  }

  /// The loggers' names in order. Each name is a logger's own, so no two are the same, and the
  /// comparison never sees two equal names: `<=` in place of `<` sorts them the same.
  public static List<String> sorted(List<String> names) {
    var sorted = new ArrayList<>(names);
    sorted.sort((a, b) -> a.compareTo(b) < 0 ? -1 : 1);
    return sorted;
  }
}
