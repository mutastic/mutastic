package io.mutastic.worker;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/// Fresh copies of test classes that share a package with production code. A runtime package is a
/// package name *and* the loader that defined it, so a test in a child loader can't call its
/// production class's package-private test seam (`GameStore(rules, timeout, clock)`):
/// `IllegalAccessError`. Defining the test in the production loader fixes access, but a loader
/// defines a name once, so its statics would live across runs (a port picked once in a static). So
/// each run defines a renamed copy, `GameStoreTest__m7`, in the production loader: package access,
/// and statics that start clean.
///
/// The worker runs on the project's JDK (17+), so no ClassFile API: a class's names all live in its
/// constant pool's UTF-8 entries (class refs, descriptors, signatures, annotations), and renaming
/// is rewriting those.
///
/// A copy is known by the names this worker made, never by their look: a project's own class may be
/// named `Legacy__m2`, and is reported, loaded and found as itself.
final class Renamer {
  /// A name that may be a copy's, `com.example.FooTest__m7` or, in a message, `FooTest__m7`: a
  /// class name, then a run's suffix. Only one this worker made is one, so the name's dots aren't
  /// checked: a group repeated for each part of it recursed once per part, and a name of thousands
  /// of parts, as a fuzz test asks a loader for, overflowed the stack.
  private static final Pattern MAYBE_COPY =
      Pattern.compile(
          "(?<![A-Za-z0-9_$.])(?<name>[A-Za-z_][A-Za-z0-9_.]*)(?<suffix>__m(?<run>[0-9]+))");

  /// The copies made, `com.example.FooTest__m7`, each with its run.
  private static final Map<String, Integer> MADE = new ConcurrentHashMap<>();

  /// The copies made by their simple name, `FooTest__m7`, for a message that names one so.
  private static final Set<String> MADE_SIMPLY = ConcurrentHashMap.newKeySet();

  private Renamer() {}

  /// `com.example.FooTest$Nested` in run 7 → `com.example.FooTest__m7$Nested`.
  static String renamed(String name, String topLevel, int run) {
    return made(topLevel, run) + name.substring(topLevel.length());
  }

  /// `topLevel`'s copy for `run`, kept as one this worker made.
  private static String made(String topLevel, int run) {
    var copy = topLevel + "__m" + run;
    MADE.put(copy, run);
    MADE_SIMPLY.add(copy.substring(copy.lastIndexOf('.') + 1));
    return copy;
  }

  /// The name the build gave it: what tests are reported under. Text that names a copy, a message
  /// or a stack line, names the class it was made from instead.
  static String original(String name) {
    if (!name.contains("__m")) {
      return name;
    }
    var matcher = MAYBE_COPY.matcher(name);
    var out = new StringBuilder();
    while (matcher.find()) {
      var copy = matcher.group("name") + matcher.group("suffix");
      matcher.appendReplacement(
          out, java.util.regex.Matcher.quoteReplacement(made(copy) ? matcher.group("name") : copy));
    }
    matcher.appendTail(out);
    return out.toString();
  }

  /// Whether `copy`, a name in full or a simple name as a message has it, is one this worker made.
  private static boolean made(String copy) {
    return copy.indexOf('.') < 0 ? MADE_SIMPLY.contains(copy) : MADE.containsKey(copy);
  }

  /// Whether `text` names a copy this worker made and, apart from it, the class it was made from:
  /// `expected: <FooTest.Row> but was: <FooTest__m7.Row>`, where a test compared the build's name
  /// with its copy's. Named as the build names it, the copy would read the same as the class, and
  /// the message would say two different things are equal, so such a message is left as the test
  /// made it.
  static boolean namesACopyBesideItsOriginal(String text) {
    if (!text.contains("__m")) {
      return false;
    }
    var matcher = MAYBE_COPY.matcher(text);
    while (matcher.find()) {
      var name = matcher.group("name");
      var copy = name + matcher.group("suffix");
      var simpleName = name.substring(name.lastIndexOf('.') + 1);
      if (made(copy) && wholeName(simpleName).matcher(text).find()) {
        return true;
      }
    }
    return false;
  }

  /// `simpleName` on its own, `FooTest` in `FooTest.Row`, `FooTest$Row` or `com.example.FooTest`,
  /// and not in `FooTest__m7` or `BigFooTest`.
  private static Pattern wholeName(String simpleName) {
    return Pattern.compile("(?<![A-Za-z0-9_$])" + Pattern.quote(simpleName) + "(?![A-Za-z0-9_])");
  }

  /// The run a copy this worker made belongs to, by its name or a class nested in it, or -1 if it
  /// isn't one.
  static int runOf(String name) {
    int dollar = name.indexOf('$');
    return MADE.getOrDefault(dollar < 0 ? name : name.substring(0, dollar), -1);
  }

  /// Every reference to one of `topLevels` (internal names, `com/example/FooTest`), or to a class
  /// nested in one, gets the run's suffix.
  static byte[] rename(byte[] bytes, Set<String> topLevels, int run) {
    try {
      var in = new DataInputStream(new ByteArrayInputStream(bytes));
      var buffer = new ByteArrayOutputStream(bytes.length + 256);
      var out = new DataOutputStream(buffer);
      out.writeInt(in.readInt()); // magic
      out.writeInt(in.readInt()); // minor, major
      int count = in.readUnsignedShort();
      out.writeShort(count);
      String suffix = "__m" + run;
      // Every split test's copy for this run is named in it, so each is one this worker made.
      topLevels.forEach(name -> made(name.replace('/', '.'), run));
      int index = 1;
      while (index < count) {
        index += copyConstant(in, out, topLevels, suffix);
      }
      in.transferTo(out); // the rest refers to the pool by index
      return buffer.toByteArray();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /// Copies one constant pool entry, renaming it if it's text; returns the slots it takes.
  private static int copyConstant(
      DataInputStream in, DataOutputStream out, Set<String> topLevels, String suffix)
      throws IOException {
    int tag = in.readUnsignedByte();
    out.writeByte(tag);
    switch (tag) {
      case 1 -> out.writeUTF(renameIn(in.readUTF(), topLevels, suffix));
      case 7, 8, 16, 19, 20 -> out.writeShort(in.readUnsignedShort());
      case 15 -> {
        out.writeByte(in.readUnsignedByte());
        out.writeShort(in.readUnsignedShort());
      }
      case 3, 4, 9, 10, 11, 12, 17, 18 -> out.writeInt(in.readInt());
      case 5, 6 -> {
        out.writeLong(in.readLong());
        return 2; // longs and doubles take two slots
      }
      default -> throw new IllegalArgumentException("constant pool tag " + tag);
    }
    return 1;
  }

  /// Inserts `suffix` after each whole top-level name: followed by the end, `;` (a descriptor), `<`
  /// (a signature) or `$` (a nested class), and not part of a longer name.
  private static String renameIn(String text, Set<String> topLevels, String suffix) {
    if (text.indexOf('/') < 0) {
      return text;
    }
    var result = text;
    for (String name : topLevels) {
      int from = 0;
      for (int at = result.indexOf(name, from); at >= 0; at = result.indexOf(name, from)) {
        int end = at + name.length();
        // `L` opens a descriptor's class (`(ILcom/example/FooTest;)V`); a package named
        // `Lcom` is the only way that misfires.
        char before = at == 0 ? ' ' : result.charAt(at - 1);
        boolean starts =
            before == 'L' || (!Character.isJavaIdentifierPart(before) && before != '/');
        boolean ends = end == result.length() || ";<$".indexOf(result.charAt(end)) >= 0;
        if (starts && ends) {
          result = result.substring(0, end) + suffix + result.substring(end);
          from = end + suffix.length();
        } else {
          from = end;
        }
      }
    }
    return result;
  }
}
