package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.Status;
import io.mutastic.api.TestCase;
import org.junit.jupiter.api.Test;

/// How the engine reads a worker's `RESULT` line.
class WorkerAnswerTest {
  private static final String FAILED =
      "RESULT\tFAILED\t2\tcom.example.PricingTest#bigOrders\torg.opentest4j.AssertionFailedError"
          + "\tassertion\t-\t2\t[2] 2, 3\tinput\tArg 0: 18";

  /// The catcher's display name ends the line, after `named`, its backslashes, tabs and line breaks
  /// escaped so it stays one field, and is read back as the code gives it (decision 83).
  @Test
  void aCatchersDisplayNameIsReadBackAsItsCodeGivesIt() {
    var run = TestWorker.parsed(FAILED + "\tnamed\tbig \"orders\\\\\\tpay\\nless");

    assertThat(run.status()).isEqualTo(Status.CAUGHT);
    assertThat(run.failedTest()).contains("com.example.PricingTest#bigOrders");
    assertThat(run.failedCase()).contains(new TestCase(2, "[2] 2, 3"));
    assertThat(run.input()).contains("Arg 0: 18");
    assertThat(run.displayName()).contains("big \"orders\\\tpay\nless");
  }

  @Test
  void aCatcherWithNoDisplayNameHasNone() {
    assertThat(TestWorker.parsed(FAILED + "\t-\t").displayName()).isEmpty();
    assertThat(TestWorker.parsed(FAILED).displayName()).isEmpty();
  }

  @Test
  void oneLineRoundTripsWhatItEscapes() {
    var text = "a\\tb\tc\nd\re\\";

    assertThat(OneLine.escaped(text)).isEqualTo("a\\\\tb\\tc\\nd\\re\\\\").doesNotContain("\t");
    assertThat(OneLine.unescaped(OneLine.escaped(text))).isEqualTo(text);
    assertThat(OneLine.unescaped("plain")).isEqualTo("plain");
  }
}
