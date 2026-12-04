package com.example.transfers;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TransfersTest {
  @Test
  void smallAmountsAreWithin() {
    assertTrue(new Transfers().withinLimit(100));
  }

  @Test
  void theLimitItselfIsWithin() {
    assertTrue(new Transfers().withinLimit(0x12E7177));
  }

  @Test
  void oneOverTheLimitIsNot() {
    assertFalse(new Transfers().withinLimit(0x12E7177 + 1));
  }
}
