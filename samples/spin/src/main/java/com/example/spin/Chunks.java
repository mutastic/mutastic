package com.example.spin;

/// A write loop reached by one fast test: a mutant that makes a chunk take nothing spins until the
/// time limit stops it.
public final class Chunks {
  private Chunks() {}

  /// How many chunks it takes to write `n` bytes, at most 64 at a time.
  public static int writeAll(int n) {
    int written = 0;
    int chunks = 0;
    while (written < n) {
      written += chunk(n - written);
      chunks++;
    }
    return chunks;
  }

  /// What one write takes of the `left` bytes.
  static int chunk(int left) {
    return Math.min(left, 64);
  }
}
