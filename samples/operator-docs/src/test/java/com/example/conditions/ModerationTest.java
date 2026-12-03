package com.example.conditions;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

class ModerationTest {
  @Test
  void aLongShoutIsHeld() {
    Predicate<Post> shouted = post -> post.text().endsWith("!");
    Predicate<Post> isLong = post -> post.text().length() > 10;
    var held = Moderation.held(shouted, isLong);
    assertTrue(held.test(new Post("Please read this!")));
    assertFalse(held.test(new Post("hi")));
  }
}
