package shapes;

/// Another class's static, which a card names with its class, as the source does.
final class Other {
  static int LIMIT = 1;

  private Other() {}

  /// A count a condition adds one to as it reads it, `++counter.seen`: javac keeps the new value
  /// with `dup_x1` as it stores it, so the jump on it has no operands.
  static final class Counter {
    int seen;

    Counter(int seen) {
      this.seen = seen;
    }
  }

  /// A list whose size is -1 for a negative count: nothing stops a `List` of the project's own.
  static final class Sized extends java.util.AbstractList<Integer> {
    private final int size;

    Sized(int count) {
      this.size = count < 0 ? -1 : count;
    }

    @Override
    public Integer get(int index) {
      return index;
    }

    @Override
    public int size() {
      return size;
    }
  }

  /// Text whose length is -1 for a negative count.
  static final class Measured implements CharSequence {
    private final int length;

    Measured(int count) {
      this.length = count < 0 ? -1 : count;
    }

    @Override
    public int length() {
      return length;
    }

    @Override
    public char charAt(int index) {
      return 'x';
    }

    @Override
    public CharSequence subSequence(int start, int end) {
      return "";
    }
  }

  /// An `indexOf` that isn't the JDK's: it gives `a - 3`, which can be below -1.
  static final class Finder {
    private final int at;

    Finder(int at) {
      this.at = at - 3;
    }

    int indexOf(char wanted) {
      return at;
    }
  }
}
