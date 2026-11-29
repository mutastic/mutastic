package io.mutastic.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/// What a run reports of its property tests. Which frameworks a classpath holds is the engine's,
/// `PropertyLibrariesTest`.
class PropertyTestsTest {
  @Test
  void theFrameworksItCantSeedAreListed() {
    assertThat(PropertyTests.listed(List.of("a"))).isEqualTo("a");
    assertThat(PropertyTests.listed(List.of("a", "b", "c"))).isEqualTo("a, b and c");
    var seeded =
        new PropertyTests(
            List.of("quicktheories"), Optional.of("0"), List.of("quicktheories"), List.of());
    assertThat(seeded.note()).isEmpty();
  }
}
