package shapes;

import androidx.annotation.IntRange;
import jakarta.validation.constraints.PositiveOrZero;
import org.checkerframework.checker.index.qual.NonNegative;

/// The ways javac compiles a condition, one to a method: each card a mutant here gets is checked
/// against the source with its claim written in. Every method takes two ints and returns an int,
/// and no condition's text repeats within its method, so a card's words point at one place. Each
/// loop has a second bound, so a claim that forces one condition still ends.
public final class Shapes {
  private Shapes() {}

  /// A constant javac inlines: the bytecode has `3`, the source `EDGE`.
  static final int EDGE = 3;

  /// A string constant javac inlines too: the bytecode has `"3"`, the source `TEXT`.
  static final String TEXT = "3";

  /// Read as a static field, not inlined as a constant would be.
  static int limit = 2;

  static final Object FIRST = new Object();
  static final Object SECOND = new Object();

  /// A predicate for the conditions on a boolean, not mutated by the check.
  static boolean even(int x) {
    return x % 2 == 0;
  }

  static boolean small(int x) {
    return x < 2;
  }

  static boolean atLeastOne(int x) {
    return x >= 1;
  }

  static int plainIf(int a, int b) {
    if (a > b) {
      return 1;
    }
    return 2;
  }

  static int notIf(int a, int b) {
    if (!(a >= b)) {
      return 1;
    }
    return 2;
  }

  static int ifElse(int a, int b) {
    int r;
    if (a <= 1) {
      r = 1;
    } else {
      r = 2;
    }
    return r + b;
  }

  static int and(int a, int b) {
    if (a > 0 && b < 2) {
      return 1;
    }
    return 2;
  }

  static int or(int a, int b) {
    if (a > 0 || b < 2) {
      return 1;
    }
    return 2;
  }

  static int orOnABoolean(int a, int b) {
    if (even(a) || b > -1) {
      return 1;
    }
    return 2;
  }

  static int andOnBooleans(int a, int b) {
    if (even(a) && small(b)) {
      return 1;
    }
    return 2;
  }

  static int notABoolean(int a, int b) {
    if (!even(a)) {
      return 1;
    }
    return 2 + b;
  }

  static int notOr(int a, int b) {
    if (!(even(a) || small(b))) {
      return 1;
    }
    return 2;
  }

  static int mixed(int a, int b) {
    if (a < -1 || b > 0 && even(a)) {
      return 1;
    }
    return 2;
  }

  static int threeAnds(int a, int b) {
    if (a != 0 && b != 0 && a != b) {
      return 1;
    }
    return 2;
  }

  static int ternary(int a, int b) {
    return a == b ? 1 : 2;
  }

  static int nestedTernary(int a, int b) {
    return a > 1 ? (b > 1 ? 1 : 2) : 3;
  }

  static int booleanValue(int a, int b) {
    boolean over = a >= b;
    return over ? 1 : 2;
  }

  static int returnsAComparison(int a, int b) {
    return isAbove(a, b) ? 1 : 2;
  }

  static boolean isAbove(int a, int b) {
    return a > b + 1;
  }

  /// A comparison returned as it is: its test always true does what the return made `true` does.
  static boolean returnedComparison(int a, int b) {
    return a < b;
  }

  static boolean returnedZero(int a, int b) {
    return a - b == 0;
  }

  static int whileLoop(int a, int b) {
    int n = 0;
    while (n < a && n < 4) {
      n++;
    }
    return n + b;
  }

  static int forLoop(int a, int b) {
    int sum = 0;
    for (int i = 0; i < a && i < 5; i++) {
      sum += b;
    }
    return sum;
  }

  static int doWhile(int a, int b) {
    int n = 0;
    do {
      n++;
    } while (n <= a && n < 5);
    return n + b;
  }

  static int earlyReturns(int a, int b) {
    if (a < 0) {
      return -1;
    }
    if (b == 0) {
      return 0;
    }
    return 1;
  }

  static int elseIfChain(int a, int b) {
    if (a > 2) {
      return 3;
    } else if (a > b) {
      return 2;
    } else if (b != 1) {
      return 1;
    }
    return 0;
  }

  static int againstZero(int a, int b) {
    if (a != 0) {
      return 1;
    }
    return 2 + b;
  }

  static int onALong(int a, int b) {
    long wide = a;
    if (wide > b) {
      return 1;
    }
    return 2;
  }

  static int nullOr(int a, int b) {
    Integer boxed = a > 0 ? a : null;
    if (boxed == null || boxed > b) {
      return 1;
    }
    return 2;
  }

  static int notNullAnd(int a, int b) {
    String name = b < 0 ? null : "n" + b;
    if (name != null && a != 3) {
      return name.length();
    }
    return 0;
  }

  static int staticField(int a, int b) {
    if (a > limit || b == Other.LIMIT) {
      return 1;
    }
    return 2;
  }

  static int sameObject(int a, int b) {
    Object picked = a > 0 ? FIRST : SECOND;
    if (picked == FIRST && b != 1) {
      return 1;
    }
    return 2;
  }

  static int splitOverLines(int a, int b) {
    if (a > 0
        && b > 1) {
      return 1;
    }
    return 2;
  }

  static int splitReturn(int a, int b) {
    return a >= -1
            && b <= 2
        ? 1
        : 2;
  }

  static int impliedByACall(int a, int b) {
    if (atLeastOne(a) || a > -2) {
      return 1;
    }
    return 2 + b;
  }

  static int impliedComparison(int a, int b) {
    if (a > 2 || a > 0) {
      return 1;
    }
    return 2 + b;
  }

  static int notImplied(int a, int b) {
    if (a > 0 || a > 2) {
      return 1;
    }
    return 2 + b;
  }

  static int namedConstant(int a, int b) {
    if (b < 0 || a > EDGE) {
      return 1;
    }
    return 2;
  }

  /// A string the bytecode has as `"3"`, an argument the source names.
  static int namedText(int a, int b) {
    if (String.valueOf(a).equals(TEXT)) {
      return 1;
    }
    return 2;
  }

  /// The same string, a receiver the source names.
  static int namedTextFirst(int a, int b) {
    if (TEXT.equals(String.valueOf(b))) {
      return 1;
    }
    return 2;
  }

  /// A `final` local set to a string: javac inlines it as it does a constant.
  static int finalLocalText(int a, int b) {
    final String three = "3";
    if (!String.valueOf(a).equals(three)) {
      return 1;
    }
    return 2;
  }

  /// A class literal: the bytecode loads the class itself, the source writes `Number.class`.
  static int classLiteral(int a, int b) {
    Class<?> type = a > b ? Integer.class : String.class;
    if (Number.class.isAssignableFrom(type)) {
      return 1;
    }
    return 2;
  }

  /// A primitive's class: the bytecode reads `Integer.TYPE`, the source writes `int.class`.
  static int primitiveClass(int a, int b) {
    Class<?> type = a > b ? int.class : long.class;
    if (type == int.class) {
      return 1;
    }
    return 2;
  }

  static int clampLow(int a, int b) {
    return a < 3 ? 3 : a;
  }

  static int clampZero(int a, int b) {
    return a < 0 ? 0 : a;
  }

  static int clampLong(int a, int b) {
    long wide = a;
    return (int) (wide < 1L ? 1L : wide);
  }

  static int raiseTo(int a, int b) {
    int x = a;
    if (x < 2) {
      x = 2;
    }
    return x + b;
  }

  static int clampBoxed(int a, int b) {
    Integer chosen = a;
    return chosen > 3 ? chosen : 3;
  }

  static int charEdge(int a, int b) {
    char c = (char) ('a' + a);
    return c >= 'b' ? 1 : 0;
  }

  static int slashBefore(int a, int b) {
    return "ab/c".indexOf('/') > a ? 1 : 0;
  }

  static int notAClamp(int a, int b) {
    return a < 3 ? 4 : a;
  }

  static int clampToSomethingElse(int a, int b) {
    return a > 2 ? 2 : a + b;
  }

  static int guardedLess(int a, int b) {
    if (a != b) {
      return a < b ? 1 : 0;
    }
    return 2;
  }

  static int guardedEarly(int a, int b) {
    if (a == b) {
      return 0;
    }
    return a < b ? -1 : 1;
  }

  static int guardedElse(int a, int b) {
    if (a == b) {
      return 0;
    } else {
      return a >= b ? 1 : -1;
    }
  }

  static int guardedTernary(int a, int b) {
    return a != b ? (b > a ? 1 : 0) : 2;
  }

  static int guardedAnd(int a, int b) {
    return a != b && a <= b ? 1 : 0;
  }

  static int guardedLong(int a, int b) {
    long x = a;
    long y = b;
    if (x != y) {
      return x > y ? 1 : 0;
    }
    return 2;
  }

  static int guardedThenCompared(int a, int b) {
    int high = b + 1;
    if (a != high) {
      return a < high ? -1 : 1;
    }
    if (a != b) {
      return a < b ? -1 : 1;
    }
    return 0;
  }

  static int guardStoredBetween(int a, int b) {
    int x = a;
    if (x != b) {
      x = x * 2;
      return x < b ? 1 : 0;
    }
    return 2;
  }

  static int guardIncrementedBetween(int a, int b) {
    int x = a;
    if (x != b) {
      x++;
      return x < b ? 1 : 0;
    }
    return 2;
  }

  static int guardOfAnotherLocal(int a, int b) {
    int c = b + 1;
    if (a != b) {
      return a < c ? 1 : 0;
    }
    return 2;
  }

  static int guardNotAround(int a, int b) {
    int r = 0;
    if (a != b) {
      r = 1;
    }
    return a < b ? r : r + 2;
  }

  static int guardSkippedByOr(int a, int b) {
    if (b > 3 || a != b) {
      return a < b ? 1 : 0;
    }
    return 2;
  }

  static int guardOfFloats(int a, int b) {
    float x = a;
    float y = b;
    if (x != y) {
      return x < y ? 1 : 0;
    }
    return 2;
  }

  static int switchGuard(int a, int b) {
    Object boxed = a;
    return switch (boxed) {
      case Integer i when i > b -> 1;
      default -> 2;
    };
  }

  static int equalsAnExpression(int a, int b) {
    if (a == b + 1) {
      return 1;
    }
    return 2;
  }

  static int notEqualAsWritten(int a, int b) {
    if (a != b || b > 3) {
      return 1;
    }
    return 2;
  }

  static int lengthNotZero(int a, int b) {
    String text = "x".repeat(Math.max(0, a));
    if (text.length() != 0) {
      return 1;
    }
    return 2 + b;
  }

  static int equalLongs(int a, int b) {
    long wide = a;
    if (wide == b) {
      return 1;
    }
    return 2;
  }

  static int booleansEqual(int a, int b) {
    if (even(a) == small(b)) {
      return 1;
    }
    return 2;
  }

  /// `NaN` where `a` is 0: a comparison's mutant must treat it as Java does.
  static int belowAFloat(int a, int b) {
    float x = a == 0 ? Float.NaN : a;
    if (x < b) {
      return 1;
    }
    return 2;
  }

  static int atLeastAFloatAsWritten(int a, int b) {
    float x = a == 1 ? Float.NaN : a;
    if (x >= b || b == 4) {
      return 1;
    }
    return 2;
  }

  static int aboveADouble(int a, int b) {
    double x = a == 2 ? Double.NaN : a;
    return x > b ? 1 : 2;
  }

  static int equalFloats(int a, int b) {
    float x = a == -1 ? Float.NaN : a;
    if (x == b) {
      return 1;
    }
    return 2;
  }

  static int notEqualDoubles(int a, int b) {
    double x = a == -2 ? Double.NaN : a;
    if (x != b) {
      return 1;
    }
    return 2;
  }

  static int arrayAboveZero(int a, int b) {
    int[] items = new int[Math.max(0, a)];
    if (items.length > 0) {
      return 1;
    }
    return 2;
  }

  static int bufferLeft(int a, int b) {
    var buffer = java.nio.ByteBuffer.allocate(Math.max(0, a));
    if (buffer.remaining() == 0) {
      return 1;
    }
    return 2 + b;
  }

  static int groupsNotZero(int a, int b) {
    var groups = java.util.regex.Pattern.compile("(x)".repeat(Math.max(0, a))).matcher("");
    if (groups.groupCount() != 0) {
      return 1;
    }
    return 2;
  }

  /// A list of the project's own, whose size is -1 for a negative `a`: a `List` proves nothing.
  static int userListSize(int a, int b) {
    java.util.List<Integer> items = new Other.Sized(a);
    if (items.size() > 0) {
      return 1;
    }
    return 2;
  }

  /// A `CharSequence` of the project's own, whose length is -1 for a negative `a`.
  static int userTextLength(int a, int b) {
    CharSequence text = new Other.Measured(a);
    if (text.length() != 0) {
      return 1;
    }
    return 2 + b;
  }

  /// Said to be zero or above, which a checker proves and mutastic takes at its word: the claimed
  /// shapes are checked only for an `a` of zero and above.
  static @NonNegative int stock;

  /// A count said to be zero or above, which only the checker's word makes so.
  static @NonNegative int counted(int a) {
    return a;
  }

  static int claimedParameter(@NonNegative int a, int b) {
    if (a > 0) {
      return 1;
    }
    return 2;
  }

  static int claimedField(int a, int b) {
    stock = a;
    if (stock != 0) {
      return 1;
    }
    return 2 + b;
  }

  static int claimedLocal(int a, int b) {
    @NonNegative int left = a;
    if (left > 0) {
      return 1;
    }
    return 2 + b;
  }

  static int claimedReturn(int a, int b) {
    if (counted(a) != 0) {
      return 1;
    }
    return 2;
  }

  static int claimedRange(@IntRange(from = 0) int a, int b) {
    if (a > 0) {
      return 1;
    }
    return 2 + b;
  }

  /// Said to be zero or above, then made something else: what the comparison reads is unclaimed.
  static int claimReassigned(@NonNegative int a, int b) {
    a = a - b;
    if (a > 0) {
      return 1;
    }
    return 2;
  }

  /// Said to be zero or above by an annotation checked only where something validates it.
  static int claimUnchecked(@PositiveOrZero int a, int b) {
    if (a > 0) {
      return 1;
    }
    return 2 + b;
  }

  /// The same bytecode as `a > 0 && b > 0`, but with no connector in the source: a line of its
  /// own keeps it from being one.
  static int nestedIfs(int a, int b) {
    if (a > 0) {
      if (b > 0) {
        return 1;
      }
    }
    return 2;
  }

  /// An index compared with -1, which `indexOf` gives when it finds nothing: below -1 never comes.
  static int indexMissing(int a, int b) {
    String text = "x".repeat(Math.max(0, a));
    if (text.indexOf('x') == -1) {
      return 1;
    }
    return 2 + b;
  }

  /// The same from the end, and the other way round.
  static int lastIndexFound(int a, int b) {
    var text = new StringBuilder("y".repeat(Math.max(0, a)));
    if (text.lastIndexOf("y") != -1) {
      return 1;
    }
    return 2 + b;
  }

  /// A digit's value, or -1 for a character that isn't one.
  static int notADigit(int a, int b) {
    char shown = "0123456789:;".charAt(Math.floorMod(a, 12));
    if (Character.digit(shown, 10) == -1) {
      return 1;
    }
    return 2 + b;
  }

  /// An `indexOf` of the project's own, which can give anything: below -1 runs.
  static int userIndex(int a, int b) {
    var finder = new Other.Finder(a);
    if (finder.indexOf('x') == -1) {
      return 1;
    }
    return 2 + b;
  }

  /// A comparison whose left side is a call on an object made where it's compared: the card names
  /// the whole call, or none of it.
  static int newReceiver(int a, int b) {
    if (new Other.Measured(a).length() != 0) {
      return 1;
    }
    return 2 + b;
  }

  /// The numbers 1 to `a`, for a for-each loop to go over.
  static int[] upTo(int a) {
    int[] items = new int[Math.max(0, a)];
    for (int i = 0; i < items.length; i++) {
      items[i] = i + 1;
    }
    return items;
  }

  /// The numbers 1 to `a` as objects, and no array at all for the lowest `a`.
  static Integer[] boxedUpTo(int a) {
    if (a < -3) {
      return null;
    }
    Integer[] boxes = new Integer[Math.max(0, a)];
    for (int i = 0; i < boxes.length; i++) {
      boxes[i] = i + 1;
    }
    return boxes;
  }

  static long[] longsUpTo(int a) {
    long[] longs = new long[Math.max(0, a)];
    for (int i = 0; i < longs.length; i++) {
      longs[i] = i + 1;
    }
    return longs;
  }

  static final int[] DIGITS = {1, 2, 3};

  /// A for-each loop over an array: javac writes it as an index counted up to the array's length.
  static int forEachInts(int a, int b) {
    int sum = 0;
    int[] items = upTo(a);
    for (int x : items) {
      sum += x + b;
    }
    return sum;
  }

  static int forEachObjects(int a, int b) {
    int sum = 0;
    Integer[] boxes = boxedUpTo(a);
    for (Integer x : boxes) {
      sum += x * b;
    }
    return sum;
  }

  /// Over the array a call gives, of longs, which take two slots.
  static int forEachLongs(int a, int b) {
    long sum = 0;
    for (long x : longsUpTo(a)) {
      sum += x - b;
    }
    return (int) sum;
  }

  static int forEachField(int a, int b) {
    int sum = b;
    for (int digit : DIGITS) {
      if (digit <= a) {
        sum += digit;
      }
    }
    return sum;
  }

  static int forEachChars(int a, int b) {
    int sum = 0;
    for (char c : Integer.toString(a * b).toCharArray()) {
      sum += c == '-' ? 10 : 1;
    }
    return sum;
  }

  static int forEachNested(int a, int b) {
    int sum = 0;
    int[] rows = upTo(a);
    int[] columns = upTo(b);
    for (int row : rows) {
      for (int column : columns) {
        sum += row * column;
      }
    }
    return sum;
  }

  static int forEachBreak(int a, int b) {
    int last = 0;
    for (int x : upTo(a)) {
      if (x > b) {
        break;
      }
      last = x;
    }
    return last;
  }

  static int forEachContinue(int a, int b) {
    int sum = 0;
    for (int x : upTo(a)) {
      if (x == b) {
        continue;
      }
      sum += x;
    }
    return sum;
  }

  static int forEachReturn(int a, int b) {
    for (int x : upTo(a)) {
      if (x == b) {
        return x * 10;
      }
    }
    return -1;
  }

  /// A loop whose element isn't used: javac still reads it.
  static int forEachUnused(int a, int b) {
    int count = b;
    for (int unused : upTo(a)) {
      count++;
    }
    return count;
  }

  /// The first test of an `||` on a count added to as it's read (#468): the jump into the body,
  /// `IFNE`, has no operands, and goes when the test holds.
  static int countedFirstOr(int a, int b) {
    var counter = new Other.Counter(a);
    if (++counter.seen % 3 != 0 || b >= 2) {
      return 1;
    }
    return 2;
  }

  /// The same count added to on a line of its own: the jump's operands are there.
  static int countedBeforeOr(int a, int b) {
    var counter = new Other.Counter(a);
    counter.seen++;
    if (counter.seen % 3 != 0 || b >= 2) {
      return 1;
    }
    return 2;
  }

  static int countedLastOr(int a, int b) {
    var counter = new Other.Counter(a);
    if (b >= 2 || ++counter.seen % 3 != 0) {
      return 1;
    }
    return 2;
  }

  static int countedEqualFirstOr(int a, int b) {
    var counter = new Other.Counter(a);
    if (++counter.seen % 3 == 0 || b < 0) {
      return 1;
    }
    return 2;
  }

  static int countedAnd(int a, int b) {
    var counter = new Other.Counter(a);
    if (++counter.seen % 3 != 0 && b >= 2) {
      return 1;
    }
    return 2;
  }

  static int countedEqualLastAnd(int a, int b) {
    var counter = new Other.Counter(a);
    if (b < 3 && ++counter.seen % 2 == 0) {
      return 1;
    }
    return 2;
  }

  /// Beside a test against `null`, which is a jump of its own: the count's test is still the one.
  static int countedBesideNull(int a, int b) {
    var counter = new Other.Counter(a);
    Integer boxed = b > 0 ? b : null;
    if (++counter.seen % 3 != 0 || boxed == null) {
      return 1;
    }
    return 2;
  }

  static int countedLoop(int a, int b) {
    var counter = new Other.Counter(a);
    int steps = 0;
    while (++counter.seen % 4 != 0 && steps < 6) {
      steps++;
    }
    return steps + b;
  }

  /// The first test of an `||`, jumping into the body as written, beside a test with the opposite
  /// operator: each test is read by itself, not by what operators the statement has (#470).
  static int mixedOr(int a, int b) {
    if (a > 0 || b <= 2) {
      return 1;
    }
    return 2;
  }

  static int mixedAnd(int a, int b) {
    if (a >= 0 && b < 2) {
      return 1;
    }
    return 2;
  }

  static int mixedEqualLess(int a, int b) {
    if (a != b || a == 3) {
      return 1;
    }
    return 2;
  }

  static int mixedLessFirst(int a, int b) {
    if (a < 0 || b >= 3) {
      return 1;
    }
    return 2;
  }

  /// No array, but the store six instructions before the loop's top, where javac copies a for-each
  /// loop's array, is to the index the loop tests: not a for-each loop, and checked as one without
  /// failing (1.3.0 stopped the run with `duplicate element`).
  static int storedToTheIndexFirst(int a, int b) {
    int i = a;
    int step = -b * 3;
    while (i < b && i < 6) {
      i++;
    }
    return i + step;
  }
}
