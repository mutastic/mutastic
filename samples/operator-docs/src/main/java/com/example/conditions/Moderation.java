package com.example.conditions;

import java.util.function.Predicate;

/// The messages held for a moderator: the shouted ones that are long too.
public final class Moderation {
  static <T> Predicate<T> held(Predicate<T> shouted, Predicate<T> isLong) {
    return shouted.and(isLong);
  }
}
