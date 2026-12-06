package io.mutastic.worker.fixture;

import static org.junit.jupiter.api.Assertions.assertEquals;

/// Shaped like commons-lang's `DiffResultTest#testToStringOutput`: a nested class printed by its
/// short class name, `getClass().getName()` without the package, compared with the name the build
/// gives it. As a renamed copy it prints `DiffResultTest__m1.EmptyClass`, and the check fails.
public class DiffResultTest {
  public void testToStringOutput() {
    assertEquals(
        "DiffResultTest.EmptyClass[test=false] differs from DiffResultTest.EmptyClass[test=true]",
        new EmptyClass(false) + " differs from " + new EmptyClass(true));
  }

  /// A failure that names only the copy, which reads true named as the build names it.
  public void testNamesOnlyItself() {
    throw new IllegalStateException("no diff for " + new EmptyClass(false));
  }

  static final class EmptyClass {
    private final boolean test;

    EmptyClass(boolean test) {
      this.test = test;
    }

    /// As `ToStringStyle.SHORT_PREFIX_STYLE` prints it: `ClassUtils.getShortClassName`.
    @Override
    public String toString() {
      var name = getClass().getName();
      return name.substring(name.lastIndexOf('.') + 1).replace('$', '.') + "[test=" + test + "]";
    }
  }
}
