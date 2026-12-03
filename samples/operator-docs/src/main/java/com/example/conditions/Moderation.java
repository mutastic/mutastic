package com.example.conditions;

import java.util.function.Predicate;

/// The posts held for a moderator: the shouted ones that are long too.
public final class Moderation {
  static Predicate<Post> held(Predicate<Post> shouted, Predicate<Post> isLong) {
    return shouted.and(isLong);
  }
}
