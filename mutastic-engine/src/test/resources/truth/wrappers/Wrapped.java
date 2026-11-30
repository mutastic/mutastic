package wrappers;

import java.io.PrintStream;
import java.util.logging.Logger;

/// Calls of the class's own methods that only write output, by the calling method's name: `only…`
/// calls one whose body only writes output, to the console or a logger, so the call and what's
/// worked out for it are arid; `kept…` calls one that does more, or can run something else, or is
/// given a value with a side effect, so the call stays counted. Each returns what it works out, and
/// `count`, `next` and the stream given are all else a test can read.
class Wrapped {
  private static final Logger LOG = Logger.getLogger("wrappers");
  static boolean verbose;

  private final PrintStream out;
  int count;
  int next;

  Wrapped(PrintStream out) {
    this.out = out;
  }

  int onlyStatic(int a) {
    logSaved(a);
    return a + 1;
  }

  int onlyFlag(int a) {
    trace("a is " + a);
    return a + 2;
  }

  int onlyChain(int a) {
    line("a was " + (a * 3));
    return a + 3;
  }

  int onlyFinal(int a) {
    note("a", a);
    return a + 4;
  }

  int onlyLogger(int a) {
    logged(a);
    return a + 5;
  }

  int onlyBuilt(int a) {
    built(a);
    return a + 6;
  }

  int keptStore(int a) {
    logAndCount(a);
    return count;
  }

  int keptProjectCall(int a) {
    logAndAudit(a);
    return a + 7;
  }

  int keptRecursion(int a) {
    countdown(a);
    return a + 8;
  }

  int keptOverridden(int a) {
    overridable("a is " + a);
    return count;
  }

  int keptSideEffect(int a) {
    logSaved(next++);
    return next;
  }

  int keptProjectArgument(int a) {
    logSaved(fee(a));
    return count;
  }

  int keptThrows(int a) {
    printOrThrow(a);
    return a + 9;
  }

  private static void logSaved(int id) {
    System.out.println("saved " + id);
  }

  private void trace(String text) {
    if (verbose) {
      System.err.println(text);
    }
  }

  static void line(String text) {
    print(text);
  }

  private static void print(String text) {
    System.out.println(text);
  }

  final void note(String name, int value) {
    System.out.printf("%s = %d%n", name, value);
  }

  private void logged(int a) {
    if (LOG.isLoggable(java.util.logging.Level.FINE)) {
      LOG.fine("a is " + a);
    }
    LOG.info("done");
  }

  private void built(int a) {
    StringBuilder text = new StringBuilder();
    text.append("a").append(" is ").append(a);
    System.out.println(text);
  }

  private void logAndCount(int a) {
    System.out.println("counted " + a);
    count++;
  }

  private void logAndAudit(int a) {
    System.out.println("audited " + a);
    audit(a);
  }

  private void audit(int a) {
    out.println("audit " + a);
  }

  private static void countdown(int n) {
    if (n > 0) {
      System.out.println(n);
      countdown(n - 1);
    }
  }

  void overridable(String text) {
    System.out.println(text);
  }

  private int fee(int a) {
    count++;
    return a * 2;
  }

  private static void printOrThrow(int a) {
    if (a < 0) {
      throw new IllegalArgumentException("negative");
    }
    System.out.println(a);
  }

  /// Overrides what `keptOverridden` calls, so that call can run code that counts.
  static class Louder extends Wrapped {
    Louder(PrintStream out) {
      super(out);
    }

    @Override
    void overridable(String text) {
      count++;
    }
  }
}
