package io.mutastic.api;

import java.util.Locale;

/// mutastic's own operators. How each finds its sites and rewrites them is the engine's. Internal,
/// as operators join and leave mutastic's own set in minor releases, with their scoring changes: a
/// plugin names an operator by its [#id], as rules and `--operators` do.
@Internal
public enum BuiltIn implements Operator {
  /// `<` to `<=` and back: the off-by-one at the edge of a range.
  BOUNDARY(
      "`<` becomes `<=` and the other way round: the off-by-one at the edge of a range, which tests"
          + " that only check values far from the edge never notice."),

  /// In `stronger`: with [#BOUNDARY]'s edge moved and [#REMOVE_CONDITIONAL]'s condition always true
  /// or false, the smallest set of changes whose catches catch every other change of a comparison.
  /// For `a < b` that's `a <= b` (boundary), `a != b` (this one) and `false`. Measured on
  /// mutastic's own code (6 Nov 2026), most of its misses were noise: counters that count up to
  /// their end, sizes compared with a value they never pass.
  COMPARISON(
      "A comparison becomes the one that differs from it on one side of its edge: `<` becomes"
          + " `!=`, `<=` becomes `==`, `==` becomes `<=` and `>=`, `!=` becomes `<` and `>`, and"
          + " the same for `>` and `>=`. It goes unnoticed when no test checks the side of the"
          + " comparison where the two disagree.",
      Tier.STRONGER),

  /// In `stronger`: the rest of what a comparison can become, and a condition the other way round,
  /// as `mutastic/negate-conditional` was, which it replaced (6 Nov 2026). A test that catches the
  /// mutants of [#BOUNDARY], [#COMPARISON] and [#REMOVE_CONDITIONAL] catches these too, so in the
  /// defaults their catches would only add to the score.
  OTHER_COMPARISON(
      "A comparison becomes one of the others: `<` becomes `>`, `>=` or `==`, and any condition"
          + " can go the other way, `== null` to `!= null`. It goes unnoticed when no test checks"
          + " what happens on one side of an `if`.",
      Tier.STRONGER),

  /// `+` to `-`, `*` to `/`, and back, on `int` and `long`.
  MATH("`+` becomes `-`, `*` becomes `/`, and back, on `int` and `long`."),

  /// Replaced `mutastic/return-default` (6 Nov 2026), which returned each type's default: a `return
  /// false` already returned it, and `null` is rarely what a method returning a list gets wrong.
  RETURN_VALUE(
      "A method returns the value its kind of method most plausibly gets wrong: a `boolean` the"
          + " other one, a number `0` (`1` where it returns `0`), an `Optional`, string,"
          + " collection or stream an empty one, anything else `null`. It goes unnoticed when"
          + " tests call the method but never look at what it returns."),

  /// A call that returns nothing, removed.
  REMOVE_VOID_CALL(
      "A call that returns nothing is removed. It goes unnoticed when no test checks what the call"
          + " does."),

  /// A call whose result is thrown away, removed: `list.add(item);`, `map.put(key, value);`,
  /// `text.append(more);`. Its result isn't used, so only what it does matters, as with a call that
  /// returns nothing. A fluent call that returns its receiver is no different: removing
  /// `builder.append(x);` loses the append.
  REMOVE_DISCARDED_CALL(
      "A call whose result is thrown away is removed: `items.add(item);`, `seen.put(key, value);`."
          + " It goes unnoticed when no test checks what the call does."),

  /// An assignment to a local variable that already has a value, removed: it keeps that value. A
  /// declaration's first value isn't changed, as the code wouldn't load without it.
  REMOVE_ASSIGNMENT(
      "An assignment to a variable that already has a value is removed, so it keeps that value. It"
          + " goes unnoticed when no test checks anything that depends on the new one."),

  /// A write to a field, removed: it keeps the value it had. Constructors and static initialisers
  /// are left alone, as for every operator, and a plain setter is arid, so what's left is state a
  /// method changes.
  REMOVE_FIELD_WRITE(
      "A write to a field is removed, so it keeps the value it had. It goes unnoticed when no test"
          + " checks the field afterwards, directly or through what reads it.",
      Tier.STRONGER),

  /// A call that only wraps a value, left out, so the value goes on as it was: the missing
  /// `escape(text)`. Only for the calls the engine can be sure of, as a call that returns the type
  /// it's given can still change what it holds.
  OMIT_CALL(
      "A call that returns the same type as what it's given is left out, and what it was given goes"
          + " on in its place: `text.trim()` becomes `text`, `escape(text)` becomes `text`. It goes"
          + " unnoticed when no test has a value the call changes.",
      Tier.STRONGER),

  /// A call's last two arguments, where they have the same type, swapped: the compiler can't tell.
  SWAP_ARGUMENTS(
      "A call's last two arguments swap places, where they have the same type: `copy(from, to)`"
          + " becomes `copy(to, from)`. It goes unnoticed when no test passes different values for"
          + " them and checks the result.",
      Tier.STRONGER),

  /// A parameter that holds an object, set to `null` as the method starts: a value the method may
  /// not really need, or a caller's `null` it doesn't handle.
  NULL_PARAMETER(
      "A parameter that holds an object is `null` from the start of the method. It goes unnoticed"
          + " when no test depends on its value.",
      Tier.STRONGER),

  /// An array built for a call on the spot, usually a varargs call's, without its last element.
  DROP_VARARG(
      "The last value in an array built for a call is left out: `List.of(a, b, c)` gets `a` and"
          + " `b`, where `List.of` takes an array for that many. It goes unnoticed when no test"
          + " depends on that value.",
      Tier.STRONGER),

  /// A condition that stops deciding: the code it guards always runs, or never does.
  REMOVE_CONDITIONAL(
      "A condition stops deciding: the code it guards always runs, or never does. It goes"
          + " unnoticed when no test needs the condition to be true one time and false another."),

  /// `&&` to `||` and back. javac has no opcode for either, so the engine finds the two jumps javac
  /// writes for a condition of two tests joined by one, and turns the first round.
  LOGICAL_CONNECTOR(
      "`&&` becomes `||`, and `||` becomes `&&`, in a condition of two tests. It goes unnoticed"
          + " when no test has one of them true and the other false."),

  /// In `stronger`: `+` to `*`, on `int` and `long`.
  ARITHMETIC_REPLACEMENT(
      "`+` becomes `*`, on `int` and `long`. It goes unnoticed when tests only add numbers whose"
          + " sum and product agree, `2 + 2` say.",
      Tier.STRONGER),

  /// In `stronger`: every other change of `+`, `-`, `*`, `/` and `%`, on all four number types,
  /// beyond what [#MATH] and [#ARITHMETIC_REPLACEMENT] make, whose ids stay as they are.
  OTHER_ARITHMETIC(
      "An arithmetic operator becomes one of the others: `+`, `-`, `*`, `/` and `%`, on `int`,"
          + " `long`, `float` and `double`. It goes unnoticed when tests only use values where the"
          + " two give the same answer, or don't check the result.",
      Tier.STRONGER),

  /// In `stronger`, as the Rust edition has it: `&`, `|` and `^` each to the other two, and the
  /// shifts. `~x` (javac's `x ^ -1`) isn't changed, and `&=` and `|=` never become `^=`.
  BITWISE(
      "A bitwise operator becomes another: `&`, `|` and `^` each become the other two, `<<` and"
          + " `>>` swap, and so do `>>` and `>>>`, on `int`, `long` and `boolean`. It goes"
          + " unnoticed when tests only use values whose bits give the same answer either way.",
      Tier.STRONGER),

  /// A calculation down to one of its operands. Both are still worked out, so a call in the other
  /// still runs. A constant beside a variable isn't what's kept: nothing plausibly forgets it.
  KEEP_OPERAND(
      "A calculation becomes one of its two values: `a + b` becomes `a`, or `b`. It goes unnoticed"
          + " when no test has a value of the other that changes the result.",
      Tier.STRONGER),

  /// A number in the code changed, including a `static final` one: javac writes its value where
  /// it's used, so a threshold set wrong shows here and nowhere else. Numbers that can't be told
  /// from a `boolean`, and those javac writes itself, are left alone.
  CONSTANT_VALUE(
      "A number in the code becomes one next to it, or `0`, `1` or `-1`: `total >= 100` becomes"
          + " `total >= 101`. It goes unnoticed when no test has a value near the one that matters.",
      Tier.STRONGER),

  /// A variable's own step the other way: `iinc` with its sign flipped. Most are loop counters, and
  /// a loop that never ends costs a whole time limit to catch, so it's in `stronger`.
  FLIP_INCREMENT(
      "`i++` becomes `i--`, and `i += 2` becomes `i -= 2`, on a local variable. It goes unnoticed"
          + " when no test depends on which way the variable moves.",
      Tier.STRONGER),

  /// A negation taken away: `-x` becomes `x`.
  REMOVE_NEGATION(
      "A value's minus sign is removed: `-x` becomes `x`. It goes unnoticed when tests only use"
          + " zero, or don't check the sign of the result.",
      Tier.STRONGER),

  /// One entry of a switch sent to its default. javac's own parts have none: a `String` switch's
  /// hash lookup, and the default it writes for a switch with no need of one. Where that default
  /// throws, the arm's values throw, which is what the mutant really does, so the card says so.
  REMOVE_SWITCH_ARM(
      "An arm of a `switch` is removed, so its values go to the default, or throw if the switch has"
          + " none. It goes unnoticed when no test has a value that reaches the arm.",
      Tier.EXTENDED),

  /// A whole method's code replaced, as a fast first pass: it finds a method no test notices at
  /// all. Finer operators' mutants subsume it, so a catch here says little; a miss says a lot.
  REPLACE_BODY(
      "A method's whole body is replaced by returning the value its kind of method most plausibly"
          + " gets wrong, or by nothing. It goes unnoticed when no test depends on the method at"
          + " all: a quick way to find those, not a measure of how well the rest is tested.",
      Tier.EXTENDED),

  /// Experimental: no study shows what these catch. One type of a `catch (A | B e)` taken out.
  DROP_CATCH_TYPE(
      "A multi-catch stops catching one of its types: `catch (A | B e)` becomes `catch (B e)`. It"
          + " goes unnoticed when no test has that type thrown there.",
      Tier.EXTENDED),

  /// Experimental: no study shows what these catch. A `throw` gone, and the code carries on, where
  /// that verifies: at the end of a method nothing comes next, and the mutant is unviable.
  REMOVE_THROW(
      "A `throw` is removed, and the code carries on with what comes next. It goes unnoticed when"
          + " no test needs that exception to be thrown.",
      Tier.EXTENDED),

  /// A string in the code emptied. What only tells a person something is arid: what goes into a log
  /// call, an exception or a failed check.
  STRING_CONSTANT(
      "A string in the code becomes `\"\"`, and an empty one a word: `\"csv\"` becomes `\"\"`. It"
          + " goes unnoticed when no test depends on the text.",
      Tier.STRONGER),

  /// A regular expression that goes straight into a call, changed to one that still compiles. It
  /// runs in static initialisers and constructors too, as a `Pattern` is usually a field.
  REGEX_CONSTANT(
      "A regular expression changes: an anchor goes, a character class or `\\d` turns the other way"
          + " round, or a quantifier goes. It goes unnoticed when no test has text only one of the"
          + " two matches.",
      Tier.EXTENDED),

  /// A `true` or `false` passed to a method, or stored in a field or a local `boolean`, the other
  /// way round. A returned one is [#RETURN_VALUE]'s, and one in a condition isn't a value at all.
  /// In `stronger`: many are switches no test needs to throw, a flag set the way it always is.
  BOOLEAN_CONSTANT(
      "A `true` or `false` the code passes to a method, or stores in a field or a variable, becomes"
          + " the other: `setVisible(true)` becomes `setVisible(false)`. It goes unnoticed when no"
          + " test depends on which it is.",
      Tier.STRONGER);

  private final String explanation;
  private final Tier tier;

  BuiltIn(String explanation) {
    this(explanation, Tier.DEFAULTS);
  }

  BuiltIn(String explanation, Tier tier) {
    this.explanation = explanation;
    this.tier = tier;
  }

  @Override
  public String id() {
    return "mutastic/" + name().toLowerCase(Locale.ROOT).replace('_', '-');
  }

  @Override
  public String explanation() {
    return explanation;
  }

  @Override
  public boolean onCalls() {
    return switch (this) {
      case REMOVE_VOID_CALL, REMOVE_DISCARDED_CALL, OMIT_CALL, SWAP_ARGUMENTS, DROP_VARARG -> true;
      default -> false;
    };
  }

  @Override
  public Tier tier() {
    return tier;
  }

  /// One of the operators whose mutants' ids were fixed before operators were open: their ids leave
  /// the operator out, and stay as they were. Every other operator's put it in, including
  /// [#OTHER_COMPARISON], which replaced the negated condition: its ids changed with it.
  public boolean first() {
    return switch (this) {
      case BOUNDARY, MATH, REMOVE_VOID_CALL -> true;
      default -> false;
    };
  }
}
