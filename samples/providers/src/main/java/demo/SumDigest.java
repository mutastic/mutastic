package demo;

import java.security.MessageDigestSpi;

/// The `Sum` digest: one byte, the bytes added up. The JDK makes it by name, from [SumProvider].
public final class SumDigest extends MessageDigestSpi {
  private int sum;

  @Override
  protected void engineUpdate(byte input) {
    sum += input;
  }

  @Override
  protected void engineUpdate(byte[] input, int offset, int length) {
    for (int i = offset; i < offset + length; i++) {
      sum += input[i];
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
