package io.mutastic.worker.fixture;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/// Run through a launcher by `TrialTest`: its test passes and its teardown fails.
@Tag("fixture")
public class FailsAfterAll {
  @Test
  void passes() {}

  @AfterAll
  static void tearDown() {
    assertThat(true).isFalse();
  }
}
