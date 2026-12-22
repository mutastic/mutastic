package com.example.folded;

import java.util.function.IntUnaryOperator;

/// Each place javac works out a constant expression, beside code it doesn't.
public class Limits {
  static final int LIMIT = 2 + 3;
  static final long WIDE = 1L << 40;
  static final IntUnaryOperator TWICE = x -> x * (LIMIT - 3);

  private final int size;

  public Limits(int size) {
    this.size = size * (1 + 1);
  }

  /// `60 * 60 * 24`: two `*`, worked out.
  static int secondsInADay() {
    return 60 * 60 * 24;
  }

  /// The label `LIMIT * 2` is worked out; `size > LIMIT` isn't, its `LIMIT` alone has no operator.
  String bucket(int value) {
    switch (value) {
      case LIMIT * 2:
        return "double";
      default:
        return size > LIMIT ? "big" : "small";
    }
  }

  /// `-LIMIT` and `MAX + 1`, where `MAX` is a constant of an interface.
  boolean within(int value) {
    return value > -LIMIT && value < Shapes.MAX + 1;
  }

  /// `count` is a parameter, so `count + 1` isn't worked out; `limit` is a name this file gives a
  /// parameter too, so its constant elsewhere isn't trusted.
  int next(int count, int limit) {
    return count + 1 + limit;
  }

  /// A constant from another file: unknown here, so not counted.
  long other() {
    return Long.MAX_VALUE - 1;
  }

  interface Shapes {
    int MAX = 10;
  }

  @SuppressWarnings("unused")
  static class Inner {
    /// A local constant, and an anonymous class's method.
    Runnable later() {
      final int local = 3;
      int tripled = local * 3;
      return new Runnable() {
        @Override
        public void run() {
          System.out.println(tripled + (local << 1));
        }
      };
    }
  }
}
