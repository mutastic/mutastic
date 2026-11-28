package demo;

/// What an order costs, with a tenth off from 100.
public final class Price {
  public static int of(int total) {
    return total >= 100 ? total - total / 10 : total;
  }
}
