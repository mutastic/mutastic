package demo;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import java.security.MessageDigest;
import java.security.Security;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/// Registers the provider, as an application would, and asks the JDK for its digest by name. The
/// message is made once for the class and kept in a static, so a catch by these tests is run again
/// in a fresh class loader before it counts.
class SumDigestTest {
  private static byte[] message;

  @BeforeAll
  static void registerTheProviderAndWriteTheMessage() {
    Security.addProvider(new SumProvider());
    message = new byte[] {1, 2, 3};
  }

  @Test
  void addsTheBytesUp() throws Exception {
    var digest = MessageDigest.getInstance("Sum", "SUM");
    assertArrayEquals(new byte[] {6}, digest.digest(message));
  }

  @Test
  void addsEachByteUp() throws Exception {
    var digest = MessageDigest.getInstance("Sum", "SUM");
    digest.update((byte) 4);
    digest.update((byte) 5);
    assertArrayEquals(new byte[] {9}, digest.digest());
  }

  @Test
  void startsAgainOnceReset() throws Exception {
    var digest = MessageDigest.getInstance("Sum", "SUM");
    digest.update(new byte[] {7, 7});
    digest.reset();
    assertArrayEquals(new byte[] {3}, digest.digest(new byte[] {1, 2}));
  }
}
