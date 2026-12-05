package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.BuiltIn;
import io.mutastic.api.Listener;
import io.mutastic.api.Mutant;
import io.mutastic.api.MutantResult;
import io.mutastic.api.Status;
import java.lang.classfile.ClassFile;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/// Running again what some tests reached, without them. What the run says of it is
/// `FalseCatchesTest`'s, on a sample with tests that fail on their own.
class WithoutTestsTest {
  private static final String BROKEN = "com.example.FeesTest#broken";
  private static final String SOUND = "com.example.FeesTest#sound";

  /// It can take hours, where checking the tests took minutes: progress counts the mutants as they
  /// run again, from none to all, and only those the tests reached.
  @Test
  void progressCountsTheMutantsRunAgain() {
    var coverage = new Coverage(ClassFile.of());
    coverage.recordTest(BROKEN, Duration.ofMillis(1));
    coverage.recordTest(SOUND, Duration.ofMillis(1));
    var results =
        new ArrayList<>(
            List.of(
                result(1, Status.CAUGHT, List.of(BROKEN, SOUND), BROKEN),
                result(2, Status.MISSED, List.of(SOUND), null),
                result(3, Status.MISSED, List.of(BROKEN), null)));
    var steps = new ArrayList<String>();
    var listener =
        new Listener() {
          @Override
          public void mutantFinished(MutantResult result) {}

          @Override
          public void checking(String step, int done, int total) {
            steps.add("%s %d/%d".formatted(step, done, total));
          }
        };

    new WithoutTests(coverage, MutantResult::notCovered, listener, "running again")
        .runAgain(List.of(BROKEN), results, MutantResult::withFalseCatchBy);

    assertThat(steps)
        .containsExactly("running again 0/2", "running again 1/2", "running again 2/2");
  }

  private static MutantResult result(
      int site, Status status, List<String> coveredBy, @Nullable String by) {
    var mutant =
        new Mutant(
            "com/example/Fees",
            "fee",
            "(J)J",
            site,
            1,
            BuiltIn.MATH,
            "LMUL",
            "LDIV",
            Optional.empty());
    return new MutantResult(
        mutant,
        status,
        coveredBy,
        Optional.ofNullable(by),
        Optional.empty(),
        Optional.empty(),
        coveredBy.size(),
        Optional.empty(),
        Map.of(),
        Optional.empty(),
        Duration.ZERO,
        Optional.empty(),
        List.of(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        Optional.empty());
  }
}
