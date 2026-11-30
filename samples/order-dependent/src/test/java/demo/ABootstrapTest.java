package demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ABootstrapTest {
  @Test
  void bootstrapSetsLoggingUp() {
    Loggers.bootstrap();
    assertTrue(Loggers.bootstrapped());
    assertEquals(List.of("app", "net"), Loggers.sorted(List.of("net", "app")));
  }
}
