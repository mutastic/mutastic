package com.example.outbox;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/// Starts from whatever the outbox holds. A mutant that keeps a sent message leaves it there, so
/// from then on this test fails with or without a mutant, until the file goes.
class OutboxTest {
  @Test
  void aSentMessageIsNotLeftUnsent() {
    assertEquals("sent hello", Outbox.send("hello"));
    assertEquals(List.of(), Outbox.unsent());
  }
}
