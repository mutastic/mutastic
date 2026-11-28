package com.example.spin;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ChunksTest {
  @Test
  void writesInChunksOf64() {
    assertEquals(4, Chunks.writeAll(200));
  }
}
