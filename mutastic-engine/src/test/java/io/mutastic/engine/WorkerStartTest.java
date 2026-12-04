package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/// A worker Windows couldn't start says so (#250): every start failure in CI since 26 Nov was one.
class WorkerStartTest {
  @Test
  void windowsStatusForAProcessItCouldntStartIsNamed() {
    assertThat(TestWorker.WINDOWS_COULDNT_START).isEqualTo(-1_073_741_502);
    assertThat(TestWorker.named(-1_073_741_502))
        .contains("0xC0000142", "Windows couldn't start it", "`--workers=2`");
  }

  @Test
  void anyOtherStatusIsLeftToTheWorkersOwnWords() {
    assertThat(TestWorker.named(1)).isEmpty();
    assertThat(TestWorker.named(134)).isEmpty();
  }
}
