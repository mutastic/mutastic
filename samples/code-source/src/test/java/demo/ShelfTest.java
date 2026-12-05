package demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class ShelfTest {
  @Test
  void itsHomeHoldsItsClass() throws Exception {
    assertTrue(Files.isRegularFile(Shelf.home().resolve("demo/Shelf.class")));
  }

  /// A test beside its code, run as a renamed copy, finds its home the same way, as a test that
  /// starts a JVM on its own classes does; and so does a class nested in it.
  @Test
  void aTestsHomeHoldsItsClasses() throws Exception {
    for (var type : List.of(ShelfTest.class, Label.class)) {
      var home = Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI());
      assertTrue(Files.isRegularFile(home.resolve("demo/ShelfTest.class")), home.toString());
    }
  }

  static final class Label {}

  @Test
  void wholeItemsFit() {
    assertEquals(3, Shelf.fit(10, 3));
  }

  @Test
  void itemsWithNoSizeDontFit() {
    assertEquals(0, Shelf.fit(10, 0));
  }
}
