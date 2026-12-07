package demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

// Tests whose code reads the name of a class of the tests: one it's handed (proptastic's
// PrettyTest), and an annotation it knows by name. Neither test reads a name itself.
class NamesTest {
  @Test
  void namesATypeOfTheTests() {
    assertEquals("Shapes.Square", Binder.sourceName(Shapes.Square.class));
    assertEquals("Binder", Binder.sourceName(Binder.class));
  }

  @Test
  @Mark
  void knowsAMarkByItsName() throws Exception {
    assertTrue(Binder.marked(getClass().getDeclaredMethod("knowsAMarkByItsName")));
    assertFalse(Binder.marked(getClass().getDeclaredMethod("namesATypeOfTheTests")));
  }
}
