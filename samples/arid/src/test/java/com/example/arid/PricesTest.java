package com.example.arid;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class PricesTest {
  /** Each call waits a moment for five to be in: with four at most at once, none ever sees it. */
  @Test
  void asksTheServiceForNoMoreThanFourAtOnce() {
    var fiveIn = new CountDownLatch(5);

    var tooMany = Prices.all(List.of("a", "b", "c", "d", "e"), sku -> all(fiveIn) ? 1 : 0);

    // The fifth is let in once one of the four has given up, so it alone may see all five in.
    assertEquals(List.of(0L, 0L, 0L, 0L), tooMany.subList(0, 4));
  }

  private static boolean all(CountDownLatch in) {
    in.countDown();
    try {
      return in.await(200, TimeUnit.MILLISECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return false;
    }
  }
}
