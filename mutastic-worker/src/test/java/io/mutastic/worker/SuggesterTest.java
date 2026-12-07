package io.mutastic.worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.function.IntFunction;
import org.junit.jupiter.api.Test;

/// A suggestion is an assertion the person adds to their tests, so it must hold with no mutant in.
/// A method whose answer moves with the clock can answer the same twice in a row, within one tick:
/// the input chosen is called again, on the code as it is and on the mutant, and a suggestion is
/// made only where both answer the same each time. The probes here are scripted, not the clock, so
/// these tests answer the same on any machine.
class SuggesterTest {
  private static final List<Long> STEADY = List.of(0L);
  private static final List<Long> FIVE = List.of(5L);

  /// A method like `jitter(n)`, a price plus the clock's nanoseconds mod 5, that returns early for
  /// 0 and answers the same each time there, so the six calls on the first candidate find nothing.
  /// For 5, its answer on its nth call is `today`'s and the mutant's.
  private static class Scripted implements Suggester.Probe, Suggester.Swap {
    private final IntFunction<String> today;
    private final IntFunction<String> mutant;
    private boolean in;
    private int calls;
    private int mutantCalls;

    Scripted(IntFunction<String> today, IntFunction<String> mutant) {
      this.today = today;
      this.mutant = mutant;
    }

    @Override
    public Optional<String> on(List<Long> inputs) {
      if (inputs.equals(STEADY)) {
        return Optional.of("0");
      }
      return Optional.of(in ? mutant.apply(++mutantCalls) : today.apply(++calls));
    }

    boolean inMutant() {
      return in;
    }

    @Override
    public void in() {
      in = true;
    }

    @Override
    public void back() {
      in = false;
    }
  }

  private static Suggester.Found choose(Scripted probe) throws Exception {
    return Suggester.choose(probe, probe, List.of(STEADY, FIVE));
  }

  @Test
  void aSteadyAnswerIsSuggested() throws Exception {
    var found = choose(new Scripted(call -> "5", call -> "2"));

    assertThat(found.inputs()).hasValue(FIVE);
    assertThat(found.today()).isEqualTo("5");
    assertThat(found.mutated()).isEqualTo("2");
  }

  /// The first two calls on 5 fall in one clock tick and agree on 8; then the clock moves. Without
  /// calling it again, the card would suggest `assertEquals(8, jitter(5))`, which fails with no
  /// mutant in.
  @Test
  void anAnswerThatMovesWithTheClockIsNotSuggested() throws Exception {
    var found =
        choose(new Scripted(call -> call <= 2 ? "8" : String.valueOf(5 + call % 5), call -> "2"));

    assertThat(found.inputs()).isEmpty();
    assertThat(found.stuck()).isFalse();
  }

  /// The mutant's answer must hold too: one that moves is a difference made by chance.
  @Test
  void aMutantWhoseAnswerMovesIsNotSuggested() throws Exception {
    var found = choose(new Scripted(call -> "5", call -> call == 1 ? "2" : String.valueOf(call)));

    assertThat(found.inputs()).isEmpty();
  }

  /// A mutant whose call didn't return is still running: the worker must hear so, suggestion or
  /// not.
  @Test
  void aStuckMutantIsSaidSoWhenTheAnswerMoves() throws Exception {
    var probe =
        new Scripted(call -> call <= 2 ? "8" : String.valueOf(5 + call % 5), call -> "unused") {
          @Override
          public Optional<String> on(List<Long> inputs) {
            return inputs.equals(FIVE) && inMutant() ? Optional.empty() : super.on(inputs);
          }
        };

    var found = choose(probe);

    assertThat(found.inputs()).isEmpty();
    assertThat(found.stuck()).isTrue();
  }
}
