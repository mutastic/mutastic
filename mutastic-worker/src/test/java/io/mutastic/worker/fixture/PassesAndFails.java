package io.mutastic.worker.fixture;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/// Run through a launcher by `TrialTest`: a test of each kind.
@Tag("fixture")
public class PassesAndFails {
  @Test
  void passes() {}

  @Test
  void fails() {
    assertThat(true).isFalse();
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 2})
  void oneCaseFails(int number) {
    assertThat(number).isEqualTo(1);
  }

  @Disabled
  @Test
  void neverRun() {}
}
