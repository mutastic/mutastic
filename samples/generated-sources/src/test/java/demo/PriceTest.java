package demo;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PriceTest {
  @Test
  void aBigOrderHasATenthOff() {
    assertEquals(90, Price.of(100));
  }

  @Test
  void aSmallOrderIsItsTotal() {
    assertEquals(99, Price.of(99));
  }
}
