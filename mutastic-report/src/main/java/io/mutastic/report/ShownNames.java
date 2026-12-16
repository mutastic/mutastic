package io.mutastic.report;

import io.mutastic.output.Escape;
import java.util.Optional;

/// A test as the text formats name it beside the name its framework shows, where the test's code
/// gives one (decision 83): `PricingTest#bigOrders ("big orders pay less")`, the display name after
/// the test's, quoted and escaped as a Java string literal, as proptastic's failure header has it.
/// The test's own name comes first and stays whole, so a line that names it still finds it.
public final class ShownNames {
  private ShownNames() {}

  /// `named`, a test's name as the line already shows it, then ` ("…")` with `displayName`, when
  /// there's one.
  public static String of(String named, Optional<String> displayName) {
    return named + displayName.map(name -> " (" + literal(name) + ")").orElse("");
  }

  /// `text` as a Java string literal: in quotes, a quote and a backslash escaped, a line feed, tab,
  /// carriage return, backspace and form feed as Java's escapes for them, and every other control
  /// character and each invisible format character [Escape#hidden] names as a backslash, `u` and 4
  /// hex digits, past `ffff` as its two UTF-16 halves. Cut to [Escape#LONGEST] characters first, as
  /// any value of the project's is.
  public static String literal(String text) {
    var shown = new StringBuilder("\"");
    Escape.cut(text).codePoints().forEach(codePoint -> shown.append(escaped(codePoint)));
    return shown.append('"').toString();
  }

  private static String escaped(int codePoint) {
    return switch (codePoint) {
      case '"' -> "\\\"";
      case '\\' -> "\\\\";
      case '\n' -> "\\n";
      case '\t' -> "\\t";
      case '\r' -> "\\r";
      case '\b' -> "\\b";
      case '\f' -> "\\f";
      default -> Escape.hidden(codePoint) ? units(codePoint) : Character.toString(codePoint);
    };
  }

  /// A backslash, `u` and 4 hex digits for each UTF-16 unit of `codePoint`, as Java writes it.
  private static String units(int codePoint) {
    var units = new StringBuilder();
    for (char unit : Character.toChars(codePoint)) {
      units.append("\\u%04x".formatted((int) unit));
    }
    return units.toString();
  }
}
