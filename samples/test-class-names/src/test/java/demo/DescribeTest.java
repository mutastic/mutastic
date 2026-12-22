package demo;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

// A value of a class nested in the test, printed by code that reads its class's name at run time,
// as commons-lang's DiffResultTest prints its EmptyClass (#411). The class file shows no sign of
// it: no class literal, and no full name in a string, so only running it by its own name shows a
// copy broke it.
class DescribeTest {
  static final class Empty {
    @Override
    public String toString() {
      return "x=1";
    }
  }

  @Test
  void printsAClassNestedInTheTest() {
    assertEquals("DescribeTest.Empty[x=1]", Binder.describe(new Empty()));
  }
}
