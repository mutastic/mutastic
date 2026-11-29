package com.example.journal;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class JournalTest {
  // Each test starts by deleting the journal, in the working directory every worker shares.
  @BeforeEach
  void fresh() {
    Journal.reset();
  }

  @Test
  void keepsEntriesInOrder() throws Exception {
    Journal.add("opened");
    Thread.sleep(200);
    Journal.add("fee " + Journal.fee(25));
    Thread.sleep(200);
    assertEquals(List.of("opened", "fee 3"), Journal.entries());
  }

  @Test
  void smallAmountsAreFree() throws Exception {
    Journal.add("fee " + Journal.fee(5));
    Thread.sleep(200);
    assertEquals(List.of("fee 0"), Journal.entries());
  }
}
