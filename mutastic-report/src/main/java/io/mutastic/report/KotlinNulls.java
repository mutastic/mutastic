package io.mutastic.report;

import io.mutastic.api.Mutant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/// A Kotlin null check's card in the words of the source. kotlinc compiles `a?.b()`, `a ?: b`, `a
/// as T`, an older kotlinc's `a!!`, and `requireNotNull(a)` to a jump on `null` with nothing to
/// show for the value it tests (it's on the stack, duplicated), so the card said "the `==` check is
/// always false" on a line with no `==`. Only a safe call jumps when the value is `null`
/// (`IFNULL`), past the call; when the call's result is boxed it jumps into it instead, when the
/// value isn't (`IFNONNULL`), as an elvis jumps past its default and a cast, `!!` and
/// `requireNotNull` past their throw. With the jump always or never taken, the code acts as if the
/// value were always `null`, or never.
///
/// So an `IFNONNULL` on a line with two of these, `a?.b ?: c`, could be either, and keeps the
/// jump's own words: a card that names the wrong `?:` is worse than one that names none.
final class KotlinNulls {
  private static final Pattern SAFE_CALL = Pattern.compile("\\?\\.");
  private static final Pattern ELVIS = Pattern.compile("\\?:");

  /// A cast to a type that isn't nullable: `as String`, `as List<*>`, `as Class<*>`; not `as?`, and
  /// not `as Double?`, which lets `null` through and has no check.
  private static final Pattern CAST =
      Pattern.compile("\\bas\\s+(?<type>[\\w.]+(?:<[^()]*?>)?)(?![\\w.<?])");

  /// kotlinc before 1.9 or so writes `a!!` as a jump past a throw, as it does a cast; later ones
  /// call `Intrinsics.checkNotNull`, which another operator removes.
  private static final Pattern NOT_NULL = Pattern.compile("!!");

  private static final Pattern REQUIRE =
      Pattern.compile("\\b(?<function>requireNotNull|checkNotNull)\\s*[({]");

  private KotlinNulls() {}

  /// What the code is when the check is as if the value were always `null`, and never, and what a
  /// test should do about each.
  private record Words(
      String asIfNull,
      String nowNull,
      String nullHeadline,
      String nullFix,
      String neverNull,
      String nowNeverNull,
      String neverNullHeadline,
      String neverNullFix) {}

  /// The card for a Kotlin null check on `line`, or nothing when the line doesn't say which it is.
  static Optional<Advice> of(Mutant mutant, Inputs seen, String line) {
    if (!mutant.operands().isEmpty()) {
      return Optional.empty();
    }
    boolean jumpsOnNull = mutant.original().equals("IFNULL");
    if (!jumpsOnNull && !mutant.original().equals("IFNONNULL")) {
      return Optional.empty();
    }
    boolean always = mutant.replacement().equals("always jump");
    boolean asIfNull = always == jumpsOnNull;
    return words(line, jumpsOnNull, Advice.method(mutant))
        .map(words -> advice(words, asIfNull, Advice.inputsSeen(seen)));
  }

  private static Advice advice(Words words, boolean asIfNull, List<String> notes) {
    return asIfNull
        ? new Advice(
            Optional.empty(),
            Optional.empty(),
            words.asIfNull(),
            words.nowNull(),
            words.nullHeadline(),
            notes,
            words.nullFix())
        : new Advice(
            Optional.empty(),
            Optional.empty(),
            words.neverNull(),
            words.nowNeverNull(),
            words.neverNullHeadline(),
            notes,
            words.neverNullFix());
  }

  /// The words for the one check on the line that jumps the way this one does.
  private static Optional<Words> words(String line, boolean jumpsOnNull, String method) {
    if (jumpsOnNull) {
      return SAFE_CALL.matcher(line).find() ? Optional.of(safeCall(method)) : Optional.empty();
    }
    var checks = jumpingPastNull(line, method);
    return checks.size() == 1 ? Optional.of(checks.getFirst()) : Optional.empty();
  }

  /// The words for each check on the line that can jump when the value isn't `null`.
  private static List<Words> jumpingPastNull(String line, String method) {
    var checks = new ArrayList<Words>();
    if (SAFE_CALL.matcher(line).find()) {
      checks.add(safeCall(method));
    }
    if (ELVIS.matcher(line).find()) {
      checks.add(elvis(method));
    }
    if (CAST.matcher(line).find()) {
      checks.add(cast(method));
    }
    if (NOT_NULL.matcher(line).find()) {
      checks.add(notNull(method));
    }
    var require = REQUIRE.matcher(line);
    if (require.find()) {
      checks.add(required(require.group("function"), method));
    }
    return checks;
  }

  private static Words safeCall(String method) {
    return new Words(
        "the `?.` call never runs",
        "never runs",
        "no test needs the `?.` call to run in %s".formatted(method),
        "add a test where the value before `?.` isn't `null`, and assert what %s does then"
            .formatted(method),
        "the `?.` call runs even on `null`",
        "runs even on `null`",
        "no test has a `null` reach the `?.` in %s".formatted(method),
        "add a test where the value before `?.` is `null`, and assert what %s does then"
            .formatted(method));
  }

  private static Words elvis(String method) {
    return new Words(
        "the `?:` default is always used",
        "always uses the default",
        "no test needs the value before `?:` in %s".formatted(method),
        "add a test where the value before `?:` isn't `null`, and assert what %s does then"
            .formatted(method),
        "the `?:` default is never used",
        "never uses the default",
        "no test has a `null` reach the `?:` in %s".formatted(method),
        "add a test where the value before `?:` is `null`, and assert what %s does then"
            .formatted(method));
  }

  private static Words cast(String method) {
    return new Words(
        "the `as` cast always throws a `NullPointerException`",
        "always throws",
        "no test needs the `as` cast to succeed in %s".formatted(method),
        "add a test where the value cast isn't `null`, and assert what %s does then"
            .formatted(method),
        "the `as` cast lets a `null` through",
        "lets a `null` through",
        "no test has a `null` reach the `as` in %s".formatted(method),
        "add a test where the value cast is `null`, and assert it throws a `NullPointerException`");
  }

  private static Words notNull(String method) {
    return new Words(
        "the `!!` always throws a `NullPointerException`",
        "always throws",
        "no test needs the `!!` to pass in %s".formatted(method),
        "add a test where the value isn't `null`, and assert what %s does then".formatted(method),
        "the `!!` lets a `null` through",
        "lets a `null` through",
        "no test has a `null` reach the `!!` in %s".formatted(method),
        "add a test where the value is `null`, and assert it throws a `NullPointerException`");
  }

  private static Words required(String function, String method) {
    var thrown =
        function.equals("requireNotNull") ? "IllegalArgumentException" : "IllegalStateException";
    return new Words(
        "`%s` always throws an `%s`".formatted(function, thrown),
        "always throws",
        "no test needs `%s` to pass in %s".formatted(function, method),
        "add a test where the value isn't `null`, and assert what %s does then".formatted(method),
        "`%s` lets a `null` through".formatted(function),
        "lets a `null` through",
        "no test has a `null` reach `%s` in %s".formatted(function, method),
        "add a test where the value is `null`, and assert it throws an `%s`".formatted(thrown));
  }
}
