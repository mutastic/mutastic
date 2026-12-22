package io.mutastic.engine.fixture;

/// Tests whose edge the test before them decides, and the near misses the rule must leave alone.
public final class DecidedEdges {
  private DecidedEdges() {}

  static boolean inCredit(int balance) {
    return balance >= 1;
  }

  /// Skipped: at 2, the one value `a >= 2` changes, `a > 0` already lets it in.
  static int afterAnOr(int a) {
    if (a > 0 || a > 2) {
      return 1;
    }
    return 2;
  }

  /// Skipped: at 2, `a != 2` already keeps it out.
  static int afterAnAnd(int a) {
    if (a != 2 && a > 2) {
      return 1;
    }
    return 2;
  }

  /// Skipped: `inCredit` is `balance >= 1`, which holds at 2.
  static int afterACall(int a) {
    if (inCredit(a) || a > 2) {
      return 1;
    }
    return 2;
  }

  /// Skipped: `a > 0`'s edge is 0, where `a < 5` already lets it in.
  static int againstZero(int a) {
    if (a < 5 || a > 0) {
      return 1;
    }
    return 2;
  }

  /// Not decided: `a > 2` doesn't hold at 0.
  static int notDecided(int a) {
    if (a > 2 || a > 0) {
      return 1;
    }
    return 2;
  }

  /// Another local: `b > 0` says nothing of `a`.
  static int otherLocal(int a, int b) {
    if (b > 0 || a > 2) {
      return 1;
    }
    return 2;
  }

  /// Not decided: `a < 1` doesn't hold at 2, above its range.
  static int aboveTheRange(int a) {
    if (a < 1 || a > 2) {
      return 1;
    }
    return 2;
  }

  /// A label between: where `b > 0` fails, `a > 2` is asked whatever `a` is.
  static int afterALabel(int a, int b) {
    if ((b > 0 && a > 0) || a > 2) {
      return 1;
    }
    return 2;
  }

  /// A label between: code reaches `a > 2` from elsewhere too, so it isn't judged.
  static int afterAnIf(int a) {
    if (a > 0) {
      return 1;
    }
    if (a > 2) {
      return 2;
    }
    return 3;
  }
}
