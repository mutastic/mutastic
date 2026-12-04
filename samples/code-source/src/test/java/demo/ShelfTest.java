package demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import org.junit.jupiter.api.Test;

class ShelfTest {
  @Test
  void itsHomeHoldsItsClass() throws Exception {
    assertTrue(Files.isRegularFile(Shelf.home().resolve("demo/Shelf.class")));
  }

  @Test
  void wholeItemsFit() {
    assertEquals(3, Shelf.fit(10, 3));
  }

  @Test
  void itemsWithNoSizeDontFit() {
    assertEquals(0, Shelf.fit(10, 0));
  }
}
