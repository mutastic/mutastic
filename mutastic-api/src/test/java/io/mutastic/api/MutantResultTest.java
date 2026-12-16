package io.mutastic.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

class MutantResultTest {
  private static final Optional<String> SHOWN = Optional.of("big orders pay less");

  /// A catcher's display name (decision 83) is the result's until it's given another: every way of
  /// making the same result with something more keeps it, and `caughtBy` names the test as before.
  @Test
  void aCatchersDisplayNameIsKeptByEveryChange() {
    var named = caught().withCaughtByDisplayName(SHOWN);
    var changes =
        List.<UnaryOperator<MutantResult>>of(
            result -> result.alsoCoveredBy(List.of("com.example.OtherTest#a")),
            result -> result.withSuggestion(Optional.empty()),
            result -> result.withFalseCatchBy("com.example.OtherTest#a"),
            result -> result.withCaughtByAll(List.of("com.example.PricingTest#bigOrders")),
            result -> result.withCaughtCase(Optional.of(new TestCase(1, "[1] 2"))),
            result -> result.withCaughtInput(Optional.of("Arg 0: 18")),
            result -> result.withFlakyCatchBy("com.example.OtherTest#a"),
            result -> result.withDuplicateClass(Optional.of("com.example.OtherTest#a")),
            result -> result.withCeiling(Duration.ofSeconds(1)),
            result -> result.withLimit(Duration.ofSeconds(1)),
            result -> result.withCoveredOnlyBy(List.of("com.example.OtherTest#a")));

    assertThat(named.caughtBy()).contains("com.example.PricingTest#bigOrders");
    assertThat(changes)
        .allSatisfy(
            change -> assertThat(change.apply(named).caughtByDisplayName()).isEqualTo(SHOWN));
  }

  @Test
  void aResultMadeWithoutOneHasNone() {
    assertThat(caught().caughtByDisplayName()).isEmpty();
    assertThat(caught().withCaughtByDisplayName(SHOWN).withCaughtByDisplayName(Optional.empty()))
        .isEqualTo(caught());
  }

  private static MutantResult caught() {
    return new MutantResult(
        new Mutant(
            "com/example/Pricing",
            "discount",
            "(I)I",
            0,
            5,
            BuiltIn.BOUNDARY,
            "IF_ICMPLT",
            "IF_ICMPLE",
            Optional.empty()),
        Status.CAUGHT,
        List.of("com.example.PricingTest#bigOrders"),
        Optional.of("com.example.PricingTest#bigOrders"),
        Optional.of("org.opentest4j.AssertionFailedError"),
        Optional.of("assertion"),
        1,
        Optional.empty(),
        Map.of(),
        Optional.empty(),
        Duration.ofMillis(3));
  }
}
