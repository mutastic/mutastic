package demo;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class TaxTest {
  /// The rate the build wrote, as the tests of a real project read a file a task made.
  private static long rate() throws Exception {
    return Long.parseLong(Files.readString(Path.of(System.getProperty("rates"))).strip());
  }

  @Test
  void taxIsTheRateOfTheAmount() throws Exception {
    assertEquals(20, Tax.on(100, rate()));
  }

  @Test
  void noAmountHasNoTax() throws Exception {
    assertEquals(0, Tax.on(0, rate()));
  }
}
