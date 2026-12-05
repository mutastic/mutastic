package com.example.proptastic;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.integers;
import static io.proptastic.Proptastic.lists;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.PropertyFailure;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/// A test of what proptastic shrinks a failure to, as proptastic's own tests are: the youngest
/// teenager is the smallest list that breaks "no list of ages holds a teenager", one age of 13.
/// Only shrinking finds it, so with shrinking off this test fails whatever the code does.
class TeensTest {
  private static final Pattern THIRTEEN =
      Pattern.compile("^ *(?:shrunk )?counterexample: \\w+ = \\[13\\]$", Pattern.MULTILINE);

  @Test
  void theYoungestTeenIsThirteen() {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(lists(integers().atLeast(0).atMost(120)))
                    .check(ages -> assertFalse(ages.stream().anyMatch(Teens::isTeen))));
    assertTrue(THIRTEEN.matcher(failure.getMessage()).find(), failure.getMessage());
  }
}
