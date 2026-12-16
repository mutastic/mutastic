package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// Code in every kind of class javac makes from one file (`samples/nested`): static nested, inner,
/// anonymous and local classes, a lambda and enum constant bodies, with `@Nested` tests and an
/// anonymous class in a test. Every mutant is in the file the source has, and named as the source
/// names it, not as javac does; and an inner class's method gets a suggested test that makes its
/// outer instance too. A nested test's `@DisplayName` names it beside its method where it catches a
/// mutant, and its class's names nothing (decision 83).
class NestedTest {
  private static final Path SAMPLE = Path.of(System.getProperty("mutastic.samples"), "nested");
  private static final Pattern FILE = Pattern.compile("\"file\":\"([^\"]+)\"");
  private static final Pattern INNER_SUGGESTION =
      Pattern.compile(
          "\"id\":\"(?<id>m[0-9a-f]{8})\".*\"testClass\":\"ShippingTest\\$Parcels\".*\"code\":\"(?<code>(?:[^\"\\\\]|\\\\.)*)\"");

  /// A mutant `Zones#farIsSurcharged` caught, beside its display name.
  private static final Pattern NAMED_CATCH =
      Pattern.compile(
          "\"id\":\"(?<id>m[0-9a-f]{8})\"[^\\n]*\"caughtBy\":\"com\\.example\\.nested\\.ShippingTest"
              + "\\$Zones#farIsSurcharged\",\"caughtByDisplayName\":\"far zones pay a surcharge\",");

  @TempDir Path work;

  @Test
  void eachKindOfClassIsFoundInItsFileAndNamedAsTheSourceNamesIt() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("nested"));

    var events = Samples.mutastic("run", project.toString(), "--format=jsonl", "--report=json");
    var full = Samples.mutastic("run", project.toString(), "--format=full", "--report=none");

    // The @Nested tests ran as the build runs them: 4 at the top, 1 in each nested class.
    assertThat(events.out()).contains("\"tests\":6,");
    assertThat(FILE.matcher(events.out()).results().map(found -> found.group(1)).distinct())
        .containsExactly("src/main/java/com/example/nested/Shipping.java");
    assertThat(events.out())
        .contains("\"class\":\"com.example.nested.Shipping$1\"")
        .contains("\"class\":\"com.example.nested.Shipping$1Sum\"")
        .contains("\"class\":\"com.example.nested.Shipping$Speed$1\"")
        .contains("arid: `toString()` is a debug representation")
        .contains("\"call\":\"new Shipping.Zone(100).surcharge()\"")
        .contains("\"call\":\"new Shipping(0).new Parcel(0).heavy()\"");
    assertThat(full.out())
        .contains("no test checks surcharge() at distance == 100")
        .contains("no test checks heavy() at weight == heavyFrom")
        .contains("tests pass even when - becomes + in compare() in an anonymous class")
        .contains("no test checks a lambda in heavyOnes() at weight == heavyFrom")
        .contains("// in ShippingTest.Zones")
        .contains("Shipping.heavyOnes() (a lambda)")
        .contains("Shipping.compare() (an anonymous class)")
        .doesNotContain("this$0");
    nestedTestsAreInTheirFilesEntry(project);
    aCatchIsNamedBesideItsDisplayName(project, events.out());
    innerSuggestionPastedInCatchesItsMutant(project, events.out());
  }

  /// `Zones#farIsSurcharged`'s `@DisplayName` follows it where it catches a mutant: in the events,
  /// unescaped, and in `verify`, quoted. `Zones`'s own names nothing, and nor does a test without
  /// one.
  private static void aCatchIsNamedBesideItsDisplayName(Path project, String events) {
    var named = NAMED_CATCH.matcher(events);
    assertThat(named.find()).as(events).isTrue();
    assertThat(events)
        .doesNotContain("\"caughtByDisplayName\":\"Shipping zones\"")
        .doesNotContain("#totalAddsTheWeights\",\"caughtByDisplayName\"");

    var verified = Samples.mutastic("verify", named.group("id"), project.toString());

    assertThat(verified.out())
        .as(verified.err())
        .contains(
            "is caught by com.example.nested.ShippingTest$Zones#farIsSurcharged"
                + " (\"far zones pay a surcharge\")");
  }

  /// mutation.json's `testFiles` has one entry for ShippingTest.java, with its source, and the
  /// `@Nested` classes' tests in it at their declarations.
  private static void nestedTestsAreInTheirFilesEntry(Path project) throws Exception {
    var report = Files.readString(project.resolve("build/mutastic/mutation.json"));
    var testFiles = report.substring(report.indexOf("\"testFiles\":"));

    assertThat(testFiles)
        .startsWith(
            "\"testFiles\":{\"src/test/java/com/example/nested/ShippingTest.java\":{\"source\":")
        .contains(
            "\"id\":\"com.example.nested.ShippingTest$Parcels#heavyIsWellOverTheLimit\","
                + "\"name\":\"heavyIsWellOverTheLimit\","
                + "\"location\":{\"start\":{\"line\":34,\"column\":10}}")
        .contains(
            "\"id\":\"com.example.nested.ShippingTest$Zones#farIsSurcharged\","
                + "\"name\":\"farIsSurcharged (\\\"far zones pay a surcharge\\\")\",")
        .doesNotContain("\"com.example.nested.ShippingTest$Parcels\":{");
  }

  /// The suggested test for `Parcel.heavy()`, pasted into the `@Nested` class it was written for,
  /// compiles there and catches its mutant.
  private static void innerSuggestionPastedInCatchesItsMutant(Path project, String events)
      throws Exception {
    var found = INNER_SUGGESTION.matcher(events);
    assertThat(found.find()).as(events).isTrue();
    var code = found.group("code").replace("\\n", "\n").replace("\\\"", "\"");
    var test = project.resolve("src/test/java/com/example/nested/ShippingTest.java");
    var parcels = "  class Parcels {\n";
    Files.writeString(
        test, Files.readString(test).replace(parcels, parcels + code.indent(4) + "\n"));

    var verified = Samples.mutastic("verify", found.group("id"), project.toString());
    assertThat(verified.exit())
        .as(code + "\n" + verified.out() + verified.err())
        .isEqualTo(Main.PASSED);
  }
}
