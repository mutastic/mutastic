package demo;

import java.security.Provider;

/// Offers the `Sum` digest, by the class name of its implementation, as a provider does.
public final class SumProvider extends Provider {
  private static final long serialVersionUID = 1L;

  public SumProvider() {
    super("SUM", "1.0", "a digest that adds the bytes up");
    put("MessageDigest.Sum", "demo.SumDigest");
  }
}
