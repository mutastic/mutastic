package io.mutastic.cli;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/// The tests that ran when a gated task started, so one taken away holds the gate however many the
/// task added: as many tests as before aren't the same tests.
///
/// A test no longer in its class was moved or renamed when a test that wasn't there before has its
/// name, or else its body; each new test stands for one old one. As with a test that failed
/// ([RedTests]), one changed in both at once can't be told from one taken away and another written,
/// so it's named.
final class StartedTests {
  private StartedTests() {}

  /// A test as its source has it.
  ///
  /// @param rows its rows, as its annotations say them ([TestRows])
  /// @param dynamic whether only a run says how many rows it has, or whether it's turned off
  /// @param body its body's fingerprint
  record Written(int rows, boolean dynamic, String body) {
    /// With another method of its name, which the gate takes as one test: their rows together.
    Written overloaded(Written other) {
      return new Written(rows + other.rows, dynamic || other.dynamic, body);
    }

    /// As the gate's file keeps it, and [#of] reads it: `2 static 0011aabb`.
    String kept() {
      return rows + (dynamic ? " dynamic " : " static ") + body;
    }

    static Written of(String kept) {
      var parts = kept.split(" ", 3);
      return new Written(Integer.parseInt(parts[0]), parts[1].equals("dynamic"), parts[2]);
    }
  }

  /// The tests of `before` that no longer run, or that have fewer rows, by name. Rows that only a
  /// run counts aren't compared here: the run counts them.
  static List<String> takenAway(Map<String, Written> before, Map<String, Written> now) {
    var found = found(before, now);
    var taken = new ArrayList<String>();
    new TreeMap<>(before)
        .forEach((name, was) -> {
          var is = Optional.ofNullable(found.get(name));
          if (is.isEmpty()) {
            taken.add(name);
          } else if (!was.dynamic() && !is.get().dynamic() && is.get().rows() < was.rows()) {
            taken.add(
                "%s (%d cases when the task started, now %d)"
                    .formatted(name, was.rows(), is.get().rows()));
          }
        });
    return taken;
  }

  /// Each test of `before` still there, as it is now.
  private static Map<String, Written> found(Map<String, Written> before, Map<String, Written> now) {
    var found = new TreeMap<String, Written>();
    var added = new TreeMap<>(now);
    added.keySet().removeAll(before.keySet());
    var left = new TreeMap<String, Written>();
    before.forEach((name, was) -> {
      if (now.containsKey(name)) {
        found.put(name, now.get(name));
      } else {
        left.put(name, was);
      }
    });
    // Every name first, so a rename isn't given a test that only moved.
    for (boolean byName : new boolean[] {true, false}) {
      for (var old : List.copyOf(left.entrySet())) {
        added.entrySet().stream()
            .filter(each ->
                byName
                    ? method(each.getKey()).equals(method(old.getKey()))
                    : each.getValue().body().equals(old.getValue().body()))
            .map(Map.Entry::getKey)
            .findFirst()
            .ifPresent(name -> {
              found.put(old.getKey(), added.remove(name));
              left.remove(old.getKey());
            });
      }
    }
    return found;
  }

  private static String method(String test) {
    return test.substring(test.indexOf('#') + 1);
  }
}
