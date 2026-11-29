package demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;
import org.junit.jupiter.api.Test;

class CLocalLoggerTest {
  @Test
  void aLocalLoggerStartsWithLoggingUnset() throws InterruptedException {
    // The slowest test, so a mutant's covering tests, fastest first, run it last.
    Thread.sleep(200);
    assertFalse(
        Loggers.bootstrapped(), "a test before this one set logging up and didn't put it back");
    assertEquals(
        List.of("debug", "info", "trace"), Loggers.sorted(List.of("trace", "debug", "info")));
  }
}
