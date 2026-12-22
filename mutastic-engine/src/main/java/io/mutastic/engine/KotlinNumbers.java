package io.mutastic.engine;

import java.math.BigInteger;
import java.util.Optional;

/// Kotlin's number literals: where one ends, and the type kotlinc gives it, as the Java type of the
/// same name. A whole number with no suffix is an `Int` when it fits one, else a `Long`; an
/// unsigned one (`3u`) is no constant this reads.
final class KotlinNumbers {
  private KotlinNumbers() {}

  /// Where the number at `from` in `source` ends.
  static int end(String source, int from) {
    int at = from;
    if (source.startsWith("0x", at) || source.startsWith("0X", at)) {
      at = digits(source, at + 2, 16);
    } else if (source.startsWith("0b", at) || source.startsWith("0B", at)) {
      at = digits(source, at + 2, 2);
    } else {
      at = decimal(source, at);
    }
    return suffix(source, at);
  }

  private static int decimal(String source, int from) {
    int at = digits(source, from, 10);
    if (at + 1 < source.length()
        && source.charAt(at) == '.'
        && Character.isDigit(source.charAt(at + 1))) {
      at = digits(source, at + 1, 10);
    }
    if (at < source.length() && (source.charAt(at) == 'e' || source.charAt(at) == 'E')) {
      int sign = at + 1 < source.length() && "+-".indexOf(source.charAt(at + 1)) >= 0 ? 1 : 0;
      at = digits(source, at + 1 + sign, 10);
    }
    return at;
  }

  private static int digits(String source, int from, int radix) {
    int at = from;
    while (at < source.length()
        && (Character.digit(source.charAt(at), radix) >= 0 || source.charAt(at) == '_')) {
      at++;
    }
    return at;
  }

  private static int suffix(String source, int from) {
    int at = from;
    while (at < source.length() && "LfFuU".indexOf(source.charAt(at)) >= 0) {
      at++;
    }
    return at;
  }

  /// The Java type of the number `text`: `int`, `long`, `float` or `double`; none when it's
  /// unsigned.
  static Optional<String> type(String text) {
    var lower = text.toLowerCase(java.util.Locale.ROOT);
    if (lower.contains("u")) {
      return Optional.empty();
    }
    if (lower.endsWith("l")) {
      return Optional.of("long");
    }
    boolean radix = lower.startsWith("0x") || lower.startsWith("0b");
    if (!radix && lower.endsWith("f")) {
      return Optional.of("float");
    }
    if (!radix && (lower.contains(".") || lower.contains("e"))) {
      return Optional.of("double");
    }
    return Optional.of(fitsInt(value(lower)) ? "int" : "long");
  }

  /// Whether `text` is a whole number other than zero: a divisor kotlinc can be sure of.
  static boolean isWholeNonZero(String text) {
    var type = type(text);
    return type.filter(KotlinNumbers::isWhole).isPresent()
        && value(text.toLowerCase(java.util.Locale.ROOT)).signum() != 0;
  }

  private static boolean isWhole(String type) {
    return type.equals("int") || type.equals("long");
  }

  private static BigInteger value(String lower) {
    var bare = lower.replace("_", "").replace("l", "");
    if (bare.startsWith("0x")) {
      return new BigInteger(bare.substring(2), 16);
    }
    if (bare.startsWith("0b")) {
      return new BigInteger(bare.substring(2), 2);
    }
    return new BigInteger(bare);
  }

  private static boolean fitsInt(BigInteger value) {
    return value.bitLength() < Integer.SIZE;
  }
}
