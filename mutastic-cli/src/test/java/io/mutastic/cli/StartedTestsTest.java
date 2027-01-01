package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// Which of the tests a task started with are gone, whatever it added.
class StartedTestsTest {
  private static final String PRICING =
      """
      package a;

      class PricingTest {
        @Test
        void free() { assertEquals(0, shipping(50)); }

        @ParameterizedTest
        @CsvSource({"99, 0", "100, 10"})
        void discounts(int total, int off) { assertEquals(off, discount(total)); }

        @Nested
        class Edges {
          @Test
          void free() { assertEquals(5, shipping(49)); }
        }
      }
      """;

  private static final String ADDED =
      "class NewTest { @Test void one() { check(1); } @Test void two() { check(2); } }";

  @TempDir private Path sources;

  @Test
  void aTestIsNamedByItsClassesAndMethod() throws IOException {
    assertThat(tests(PRICING))
        .containsOnlyKeys(
            "a.PricingTest#free", "a.PricingTest#discounts", "a.PricingTest$Edges#free");
  }

  @Test
  void aTestTakenAwayIsNamedWhateverWasAdded() throws IOException {
    assertThat(gone(PRICING.replace("@Test\n  void free", "void free") + ADDED))
        .containsExactly("a.PricingTest#free");
    assertThat(gone(PRICING.replace("@Test\n  void free", "// @Test\n  void free") + ADDED))
        .as("a comment is no test")
        .containsExactly("a.PricingTest#free");
    assertThat(gone(PRICING.replace("@Test\n  void free", "@Disabled @Test\n  void free") + ADDED))
        .containsExactly("a.PricingTest#free");
    assertThat(gone(PRICING.replace("\"99, 0\", ", "") + ADDED))
        .containsExactly("a.PricingTest#discounts (2 cases when the task started, now 1)");
  }

  @Test
  void aTestMovedOrRenamedIsStillThere() throws IOException {
    assertThat(gone(PRICING)).isEmpty();
    assertThat(gone(PRICING.replace("PricingTest", "ShopTest").replace("49", "48"))).isEmpty();
    assertThat(gone(PRICING.replace("free()", "`nothing to pay`()"))).isEmpty();
    assertThat(gone(PRICING.replace("free() { assertEquals(0", "none() { assertEquals(1")))
        .as("renamed and rewritten at once")
        .containsExactly("a.PricingTest#free");
  }

  /// One new test stands for one old one, though both had its name.
  @Test
  void aNewTestStandsForOneOldOne() {
    var was = new StartedTests.Written(1, false, "0011");
    var before = Map.of("a.ATest#works", was, "a.BTest#works", was);
    var now = Map.of("a.CTest#works", was, "a.CTest#other", new StartedTests.Written(1, false, ""));

    assertThat(StartedTests.takenAway(before, now)).containsExactly("a.BTest#works");
  }

  /// Rows a method makes are for a run to count, so a table moved to one isn't fewer.
  @Test
  void rowsOnlyARunCountsAreNotCompared() throws IOException {
    assertThat(gone(PRICING.replace("@CsvSource({\"99, 0\", \"100, 10\"})", "@MethodSource")))
        .isEmpty();
  }

  @Test
  void aTestIsKeptAndReadBack() {
    var written = new StartedTests.Written(3, true, "0011aabb");
    assertThat(StartedTests.Written.of(written.kept())).isEqualTo(written);
    var bodiless = new StartedTests.Written(1, false, "");
    assertThat(StartedTests.Written.of(bodiless.kept())).isEqualTo(bodiless);
  }

  private List<String> gone(String now) throws IOException {
    return StartedTests.takenAway(tests(PRICING), tests(now));
  }

  private Map<String, StartedTests.Written> tests(String source) throws IOException {
    var file = Files.createDirectories(sources.resolve("a")).resolve("PricingTest.java");
    Files.writeString(file, source);
    return TestRows.read(List.of(sources)).tests();
  }
}
