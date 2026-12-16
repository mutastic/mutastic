package io.mutastic.engine;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/// Text kept as one tab-separated field of one line, as the worker's protocol and a run's record
/// carry a test's display name (decision 83): a backslash, a tab, a line feed and a carriage return
/// escaped as `\\`, `\t`, `\n` and `\r`, and read back as they were.
final class OneLine {
  /// An escape: a backslash and the character it stands for.
  private static final Pattern ESCAPE = Pattern.compile("\\\\(?<escaped>.)");

  private OneLine() {}

  /// `text` as one field: its backslashes, tabs, line feeds and carriage returns escaped.
  static String escaped(String text) {
    return text.replace("\\", "\\\\")
        .replace("\t", "\\t")
        .replace("\n", "\\n")
        .replace("\r", "\\r");
  }

  /// The text `field` holds, its escapes read back.
  static String unescaped(String field) {
    return ESCAPE
        .matcher(field)
        .replaceAll(found -> Matcher.quoteReplacement(character(found.group("escaped"))));
  }

  private static String character(String escaped) {
    return switch (escaped) {
      case "t" -> "\t";
      case "n" -> "\n";
      case "r" -> "\r";
      default -> escaped;
    };
  }
}
