package com.example.folded;

/// How long to wait, in milliseconds. javac works out `60 * 1000` and `DAY * 7` as it compiles, so
/// the class file has `60000` and `604800000`, and no `*` for mutastic to change.
public class Timeouts {
  static final int DAY = 24 * 60 * 60 * 1000;

  /// A minute, or longer for a slow connection.
  public static int forConnection(boolean slow) {
    return slow ? 2 * 60 * 1000 : 60 * 1000;
  }

  /// A week.
  public static int week() {
    return DAY * 7;
  }

  /// `attempts * 1000` is worked out when the code runs, so it has mutants.
  public static int backoff(int attempts) {
    return attempts * 1000;
  }
}
