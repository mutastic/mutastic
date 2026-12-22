package io.mutastic.api;

import java.util.List;
import java.util.Optional;

/// The property-testing frameworks a module's tests use, and the seed a run draws their inputs
/// from: what `run-started` reports. Which frameworks a classpath holds, and what each test JVM is
/// given, is the engine's: `io.mutastic.engine.tests.PropertyLibraries`.
///
/// @param frameworks the frameworks the tests use, by name, in the order the engine lists them
/// @param seed the seed every test JVM is given, decimal: the person's, else `0`; empty when no
///   framework the tests use takes one. proptastic is given it as `0x` and hex digits
/// @param seeded the frameworks that draw from `seed`
/// @param unseeded the frameworks whose seed can't be set from outside the test
@Internal
public record PropertyTests(
    List<String> frameworks, Optional<String> seed, List<String> seeded, List<String> unseeded) {

  /// The seed a run gives where the person hasn't set one: any fixed value, kept so a project's
  /// results stay as they were.
  public static final String SEED = "0";

  /// Copies `frameworks`, `seeded` and `unseeded`, so lists changed later don't change these.
  public PropertyTests {
    frameworks = List.copyOf(frameworks);
    seeded = List.copyOf(seeded);
    unseeded = List.copyOf(unseeded);
  }

  /// The note a run ends with when some of the tests' frameworks can't be seeded, on stderr: their
  /// results can change from run to run, and the run says so rather than hide it.
  public Optional<String> note() {
    if (unseeded.isEmpty()) {
      return Optional.empty();
    }
    return Optional.of(
        ("note: property tests in %s run with their own seeds, which mutastic can't set: a mutant"
                + " only some of their inputs catch can be caught in one run and missed in the next")
            .formatted(listed(unseeded)));
  }

  /// `a`, `a and b`, `a, b and c`.
  static String listed(List<String> names) {
    if (names.size() == 1) {
      return names.getFirst();
    }
    return String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.getLast();
  }
}
