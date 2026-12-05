package com.example.props;

/** Who counts as an adult, a teenager, or of working age. */
public final class Ages {
  private Ages() {}

  /** Whether someone of {@code age} is an adult: 18 or older. */
  public static boolean isAdult(int age) {
    return age >= 18;
  }

  /** Whether someone of {@code age} is a teenager: 13 to 19. */
  public static boolean isTeen(int age) {
    return age >= 13 && age <= 19;
  }

  /** Whether someone of {@code age} is of working age: 16 to 66. */
  public static boolean isOfWorkingAge(int age) {
    return age >= 16 && age <= 66;
  }
}
