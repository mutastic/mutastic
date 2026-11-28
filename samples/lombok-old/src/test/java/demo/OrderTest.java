package demo;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class OrderTest {
  @Test
  void aBigOrderHasATenthOff() {
    assertEquals(90, new Order("a", 100).price());
  }

  @Test
  void aSmallOrderIsItsTotal() {
    assertEquals(99, new Order("b", 99).price());
  }

  @Test
  void twoOrdersWithTheSameIdAndTotalAreEqual() {
    assertEquals(new Order("a", 1), new Order("a", 1));
  }
}
