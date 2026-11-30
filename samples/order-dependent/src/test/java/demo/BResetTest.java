package demo;

import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

class BResetTest {
  @Test
  void resetPutsLoggingBack() {
    Loggers.bootstrap();
    Loggers.reset();
    assertFalse(Loggers.bootstrapped());
  }
}
