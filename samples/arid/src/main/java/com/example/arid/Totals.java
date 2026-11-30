package com.example.arid;

/** A command's output: the total, printed for the person who ran it. */
public final class Totals {
  private Totals() {}

  public static void print(long total) {
    System.out.println("total: " + total);
  }

  /** The sum of the amounts, said on the console as it's worked out. */
  public static long sum(long... amounts) {
    long total = 0;
    for (long amount : amounts) {
      total += amount;
    }
    said(total);
    return total;
  }

  private static void said(long total) {
    System.out.print("summed: " + total + "\n");
  }
}
