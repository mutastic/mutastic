package com.example.folded;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TimeoutsTest {
  @Test
  void aSlowConnectionWaitsTwoMinutes() {
    assertEquals(120_000, Timeouts.forConnection(true));
    assertEquals(60_000, Timeouts.forConnection(false));
  }

  @Test
  void aWeekIsSevenDays() {
    assertEquals(604_800_000, Timeouts.week());
  }

  @Test
  void backoffGrowsWithEachAttempt() {
    assertEquals(3000, Timeouts.backoff(3));
  }
}
