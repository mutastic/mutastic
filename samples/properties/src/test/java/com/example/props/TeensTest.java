package com.example.props;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.quicktheories.QuickTheory.qt;
import static org.quicktheories.generators.SourceDSL.integers;

import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * QuickTheories, on JUnit 5: a test of what a failure shrinks to. The youngest teenager is the
 * smallest age that breaks "no one is a teenager", 13, and only shrinking finds it: with shrinking
 * off this test fails whatever the code does.
 */
class TeensTest {
  private static final Pattern THIRTEEN =
      Pattern.compile("Smallest found falsifying value\\(s\\) :-\\n13\\n");

  @Test
  void theYoungestTeenIsThirteen() {
    var failure =
        assertThrows(
            AssertionError.class,
            () -> qt().forAll(integers().between(0, 120)).check(age -> !Ages.isTeen(age)));
    assertTrue(THIRTEEN.matcher(failure.getMessage()).find(), failure.getMessage());
  }
}
