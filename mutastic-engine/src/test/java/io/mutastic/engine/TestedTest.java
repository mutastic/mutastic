package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.Status;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/// A mutant's covering tests' run, with the catcher whose catch didn't repeat.
class TestedTest {
  private static final TestWorker.Run MISSED = new TestWorker.Run(Status.MISSED, 2);

  @Test
  void theLastCatcherThatDidntRepeatIsTheOneNamed() {
    var tested = new Tested(MISSED, Optional.of("demo.LaterTest#b"));
    assertThat(tested.withUnconfirmed(Optional.of("demo.EarlierTest#a")).unconfirmed())
        .contains("demo.LaterTest#b");
  }

  @Test
  void anEarlierCatcherIsNamedWhenNoLaterOneIs() {
    var tested = new Tested(MISSED, Optional.empty());
    var named = tested.withUnconfirmed(Optional.of("demo.EarlierTest#a"));
    assertThat(named.unconfirmed()).contains("demo.EarlierTest#a");
    assertThat(named.run()).isSameAs(MISSED);
  }
}
