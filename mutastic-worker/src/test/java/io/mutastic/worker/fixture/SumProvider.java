package io.mutastic.worker.fixture;

import java.security.MessageDigestSpi;
import java.security.Provider;

/// A security provider with one digest, `Sum`, offered by its class name as a project's provider
/// offers one: the JDK makes it with the provider's own class loader.
public final class SumProvider extends Provider {
  private static final long serialVersionUID = 1L;

  public SumProvider() {
    super("MutasticSum", "1.0", "a digest that adds the bytes up");
    put("MessageDigest.Sum", Sum.class.getName());
  }

  /// The bytes added up, in one byte.
  public static final class Sum extends MessageDigestSpi {
    private int sum;

    @Override
    protected void engineUpdate(byte input) {
      sum += input;
    }

    @Override
    protected void engineUpdate(byte[] input, int offset, int length) {
      for (int at = offset; at < offset + length; at++) {
        sum += input[at];
      }
    }

    @Override
    protected byte[] engineDigest() {
      byte[] digest = {(byte) sum};
      sum = 0;
      return digest;
    }

    @Override
    protected void engineReset() {
      sum = 0;
    }
  }
}
