package com.example.proptastic;

/// Teenagers, checked by a property whose test reads what proptastic shrank its failure to.
public final class Teens {
  private Teens() {}

  /// Whether someone of `age` is a teenager: 13 to 19.
  public static boolean isTeen(int age) {
    return age >= 13 && age <= 19;
  }
}
