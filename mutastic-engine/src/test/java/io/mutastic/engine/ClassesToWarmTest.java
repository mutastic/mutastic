package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/// The production classes later workers load before their first mutant.
class ClassesToWarmTest {
  @Test
  void aPassOfAFewClassesAgainKeepsWhatTheFirstPassLoaded() {
    var toWarm = new ClassesToWarm();
    toWarm.coverageLoaded(List.of("demo.Code", "demo.Style"));
    assertThat(toWarm.classes()).containsExactly("demo.Code", "demo.Style");
    toWarm.coverageLoaded(List.of("demo.Style", "demo.Printer"));
    assertThat(toWarm.classes()).containsExactly("demo.Code", "demo.Style", "demo.Printer");
    assertThat(toWarm.canReplaceAWorker()).isTrue();
  }

  @Test
  void classesAWorkerCouldntInitialiseAreNeverWarmed() {
    var toWarm = new ClassesToWarm();
    toWarm.refuse();
    toWarm.coverageLoaded(List.of("demo.Code"));
    assertThat(toWarm.classes()).isEmpty();
    assertThat(toWarm.canReplaceAWorker()).isFalse();
  }
}
