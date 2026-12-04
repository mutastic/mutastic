package demo;

/// Tax at a rate in percent, read from a file the build writes.
public final class Tax {
  private Tax() {}

  /// The tax on `amount` at `percent`, rounded down.
  public static long on(long amount, long percent) {
    return amount * percent / 100;
  }
}
