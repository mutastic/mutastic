package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/// Every test that ran failed in the coverage pass and passed when run again, so each was left out
/// as flaky and none is left: the run stops as tests that ran and failed, naming them. Before, it
/// said no test ran, which sent the reader to how the tests are found (13 Dec, a test of what a
/// call allocates, which recording coverage changed).
class NoneLeftTest {
  private static final ByteBuddyJdk.Written LOG =
      new ByteBuddyJdk.Written(Path.of("worker.log"), 0);

  @Test
  void oneTestIsNamedWithWhatItSaid() {
    var test = "com.example.KindTest#allocatesNothing";
    var baseline =
        new TestWorker.Baseline(
            false, List.of(test), Map.of(), Map.of(test, "kindOf allocated 72 bytes a call"));

    var failed = Engine.BaselineFailed.noneLeft(List.of(test), baseline, LOG);

    assertThat(failed.code()).isEqualTo("red-baseline");
    assertThat(failed.failing()).containsExactly(test);
    assertThat(failed.getMessage())
        .isEqualTo(
            """
            com.example.KindTest#allocatesNothing failed in the coverage pass, with no mutant in, \
            and passed when run again on its own, so it's left out as likely flaky, and no test is \
            left to judge a mutant by.
            It failed: kindOf allocated 72 bytes a call
            A test that checks what recording coverage changes, such as what a call allocates or \
            how long it takes, fails this way every run: the coverage pass records each line the \
            code runs, and a test run again on its own doesn't.
            Its output is in worker.log.\
            """);
  }

  @Test
  void manyTestsAreListedUpToFive() {
    var tests =
        IntStream.rangeClosed(1, 7).mapToObj(index -> "com.example.KindTest#k" + index).toList();
    var baseline =
        new TestWorker.Baseline(false, tests, Map.of(), Map.of(tests.getFirst(), "72 bytes"));

    var message = Engine.BaselineFailed.noneLeft(tests, baseline, LOG).getMessage();

    assertThat(message)
        .startsWith(
            "7 tests failed in the coverage pass, with no mutant in, and passed when run again on"
                + " their own, so each is left out as likely flaky, and no test is left to judge a"
                + " mutant by:\n"
                + "  com.example.KindTest#k1: 72 bytes\n"
                + "  com.example.KindTest#k2\n")
        .contains("  com.example.KindTest#k5\n  and 2 more\nA test that checks")
        .doesNotContain("#k6")
        .endsWith("Their output is in worker.log.");
  }

  /// A class that failed as a whole passed when run again too: never said to fail each time.
  @Test
  void aClassIsNamedWithoutFailingEachTime() {
    var testClass = "com.example.KindTest";
    var baseline =
        new TestWorker.Baseline(
            false,
            List.of(testClass),
            Map.of(testClass, "java.lang.IllegalStateException"),
            Map.of());

    var message = Engine.BaselineFailed.noneLeft(List.of(testClass), baseline, LOG).getMessage();

    assertThat(message).startsWith("com.example.KindTest failed in").doesNotContain("each time");
  }
}
