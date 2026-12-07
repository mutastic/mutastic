package io.mutastic.cli;

import static io.mutastic.cli.Samples.mutastic;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/// `samples/proptastic`: functions checked only by proptastic's properties. proptastic isn't
/// published yet, so the sample's tests run against its fixture, `src/surface`, which reproduces
/// the surface mutastic depends on: the entry point's class, the system properties, a seed only as
/// `0x` and hex digits, a stream keyed on the test's signature, and the failure report, stacked
/// when a value is wide. With `-Pproptastic=<coordinates>` the same runs go against the library.
class ProptasticSampleTest {
  private static final Path SAMPLES = Path.of(System.getProperty("mutastic.samples"));

  /// `reversed`'s `i < j` made always true: it swaps past the middle and off the end, so every list
  /// fails, the empty one too.
  private static final String EMPTY = "m7b90ad2d";

  /// `sorted`'s loop never running: every list but the empty one fails, and the first drawn is
  /// wide.
  private static final String AT_THE_END = "md6505d64";

  /// `isAdult`'s `age >= 18` made always false: every age from 18 fails.
  private static final String FROM_18 = "mf5e3b605";

  /// `isTeen`'s `age >= 13` made `age > 13`: the youngest teen is 14.
  private static final String FROM_14 = "me388949c";

  /// `isTeen`'s `age <= 19` made `age < 19`: the youngest teen is still 13.
  private static final String TO_18 = "mb55eff9e";

  private static final String YOUNGEST_TEEN =
      "com.example.proptastic.TeensTest#theYoungestTeenIsThirteen";

  private static final JsonMapper JSON = JsonMapper.builder().build();

  @TempDir Path work;

  /// Two runs are one run, with proptastic found by its class in a jar named for no one, seeded
  /// from `0x0` (the fixture refuses a bare number, so nothing would pass), and its counterexample
  /// read as it shrank it, as the build has proptastic shrink. No run writes the person's files: no
  /// events, no saved failure, no corpus.
  @Test
  void aRunWithTheSameSeedIsTheSameRun() throws IOException {
    var project = sample(null);

    var first = mutastic("run", project.toString(), "--format=jsonl", "--report=none");
    var second = mutastic("run", project.toString(), "--format=jsonl", "--report=none");

    assertThat(said(finished(second.out()))).isEqualTo(said(finished(first.out())));
    assertThat(started(first.out()).get("propertyTests"))
        .isEqualTo(
            JSON.readTree(
                """
                {"frameworks": ["proptastic"], "seed": "0", "seeded": ["proptastic"]}"""));
    assertThat(first.err()).doesNotContain("note: property tests");
    assertThat(finished(first.out()).get(AT_THE_END).get("caughtInput").asString())
        .isEqualTo("a = [0]");
    assertThat(project.resolve("build/proptastic")).doesNotExist();
    assertThat(project.resolve(".proptastic")).doesNotExist();
  }

  /// A test can check what proptastic shrank a failure to, as proptastic's own tests do, and as
  /// `TeensTest` does. mutastic never turns proptastic's shrinking off, on a mutant's run or on the
  /// unmutated code, so that test passes without a mutant, isn't taken for one that fails on its
  /// own, and catches only the mutants that change what the failure shrinks to.
  @Test
  void aTestOfWhatAFailureShrankToJudgesTheCode() throws IOException {
    var project = sample(null);

    var run = mutastic("run", project.toString(), "--format=jsonl", "--report=none");

    var ended = ended(run.out());
    assertThat(ended.get("flaky").toString()).isEqualTo("[]");
    assertThat(ended.get("flakyEvidence").toString()).isEqualTo("[]");
    var mutants = finished(run.out());
    assertThat(mutants.get(FROM_14).get("caughtBy").asString()).isEqualTo(YOUNGEST_TEEN);
    assertThat(mutants.get(TO_18).get("status").asString()).isEqualTo("Survived");
    assertThat(run.exit()).isZero();
  }

  /// Where the build turns proptastic's shrinking off, a run turns it on again (decision 31): a
  /// test that checks what a failure shrank to, as TeensTest's youngest teen does, would otherwise
  /// fail whatever the code does, and each caught input is as small as shrinking makes it.
  @Test
  void theBuildsShrinkingOffIsTurnedOn() throws IOException {
    var project = sample(null);
    var build = project.resolve("build.gradle.kts");
    Files.writeString(
        build,
        Files.readString(build)
            .replace(
                "    useJUnitPlatform()",
                """
                    useJUnitPlatform()
                    environment("PROPTASTIC_SHRINK", "false")
                    systemProperty("proptastic.shrink", "false")\
                """));

    var run =
        mutastic(
            "run",
            project.toString(),
            "--format=jsonl",
            "--report=none",
            "--only=%s,%s,%s".formatted(AT_THE_END, FROM_18, FROM_14));

    var mutants = finished(run.out());
    assertThat(mutants.get(AT_THE_END).get("caughtInput").asString()).isEqualTo("a = [0]");
    assertThat(mutants.get(FROM_18).get("caughtInput").asString()).isEqualTo("a = 18");
    assertThat(mutants.get(FROM_14).get("caughtBy").asString()).isEqualTo(YOUNGEST_TEEN);
    assertThat(ended(run.out()).get("flaky").toString()).isEqualTo("[]");
  }

  /// A property that catches its mutant only at its 505th try: the person's 5,000 tries, by
  /// variable or by system property, would catch it, but a run makes the 100 the test asks for, so
  /// the score doesn't hang on what the person set for their own runs (mutastic#455).
  @Test
  void thePersonsTriesDontReachARun() throws IOException {
    var plain = withALateCatch(sample(null), work.resolve("plain"));
    var theirs = withALateCatch(sample(null), work.resolve("theirs"));
    var build = theirs.resolve("build.gradle.kts");
    Files.writeString(
        build,
        Files.readString(build)
            .replace(
                "    useJUnitPlatform()",
                """
                    useJUnitPlatform()
                    environment("PROPTASTIC_TRIES", "5000")
                    systemProperty("proptastic.tries", "5000")\
                """));

    var asIs = late(mutastic("run", plain.toString(), "--format=jsonl", "--report=none").out());
    var withTheirs =
        late(mutastic("run", theirs.toString(), "--format=jsonl", "--report=none").out());

    assertThat(asIs.values()).isNotEmpty().containsOnly("Survived");
    assertThat(withTheirs).isEqualTo(asIs);
  }

  /// `project`, moved to `to`, with `Late.next(n)`, `n + 1`, and a property that calls it on every
  /// try, so it's covered, but checks it only from its 505th try on.
  private static Path withALateCatch(Path project, Path to) throws IOException {
    Files.move(project, to);
    var main = to.resolve("src/main/java/com/example/proptastic/Late.java");
    Files.writeString(
        main,
        """
        package com.example.proptastic;

        final class Late {
          private Late() {}

          static int next(int n) {
            return n + 1;
          }
        }
        """);
    Files.writeString(
        to.resolve("src/test/java/com/example/proptastic/LateTest.java"),
        """
        package com.example.proptastic;

        import static io.proptastic.Proptastic.forAll;
        import static io.proptastic.Proptastic.integers;
        import static org.junit.jupiter.api.Assertions.assertEquals;

        import org.junit.jupiter.api.Test;

        class LateTest {
          private static int tried;

          @Test
          void theFiveHundredAndFifthTryChecks() {
            tried = 0;
            forAll(integers().atLeast(0).atMost(9))
                .check(
                    n -> {
                      int next = Late.next(n);
                      if (++tried >= 505) {
                        assertEquals(n + 1, next);
                      }
                    });
          }
        }
        """);
    return to;
  }

  /// The status of each of `Late`'s mutants, by id.
  private static Map<String, String> late(String events) {
    var late = new TreeMap<String, String>();
    finished(events).values().stream()
        .filter(mutant -> mutant.get("location").get("file").asString().endsWith("Late.java"))
        .forEach(mutant -> late.put(mutant.get("id").asString(), mutant.get("status").asString()));
    return late;
  }

  /// What the person's test task sets for proptastic, by variable or by system property, gives way
  /// to mutastic's: a run still writes none of their files.
  @Test
  void thePersonsSettingsGiveWay() throws IOException {
    var project = theirSettings(sample(null));

    var run = mutastic("run", project.toString(), "--format=jsonl", "--report=none");

    assertThat(finished(run.out()).get(AT_THE_END).get("caughtInput").asString())
        .startsWith("a = [");
    assertThat(project.resolve("build/proptastic")).doesNotExist();
    assertThat(project.resolve(".proptastic")).doesNotExist();
  }

  /// A mutant run by id has its input shrunk, as every run has, for its card; the person's seed,
  /// `0x` and hex digits, is the run's, said in decimal.
  @Test
  void aNamedMutantsInputIsShrunkForItsCard() throws IOException {
    var project = sample(null);
    var build = project.resolve("build.gradle.kts");
    Files.writeString(
        build,
        Files.readString(build)
            .replace(
                "    useJUnitPlatform()",
                "    useJUnitPlatform()\n    systemProperty(\"proptastic.seed\", \"0x2a\")"));

    var run =
        mutastic(
            "run",
            project.toString(),
            "--format=jsonl",
            "--report=none",
            "--only=%s,%s,%s".formatted(EMPTY, AT_THE_END, FROM_18));

    var mutants = finished(run.out());
    assertThat(mutants.get(EMPTY).get("caughtInput").asString()).isEqualTo("a = []");
    assertThat(mutants.get(AT_THE_END).get("caughtInput").asString()).isEqualTo("a = [0]");
    assertThat(mutants.get(FROM_18).get("caughtInput").asString()).isEqualTo("a = 18");
    assertThat(started(run.out()).at("/propertyTests/seed").asString()).isEqualTo("42");

    var verified = mutastic("verify", AT_THE_END, project.toString());

    assertThat(verified.out() + verified.err())
        .contains(
            AT_THE_END
                + " is caught by com.example.proptastic.ListsTest#sortsAsTheJdkDoes with `a = [0]`");
  }

  /// The same runs against proptastic itself, once it can be had: `-Pproptastic=` its coordinates.
  /// It names its draws as the lambda does, `xs = [0]`, where the fixture says `a`.
  @Test
  @EnabledIfSystemProperty(named = "mutastic.proptastic", matches = ".+")
  void theLibraryItselfIsSeededAndReadTheSame() throws IOException {
    var project = theirSettings(sample(System.getProperty("mutastic.proptastic")));

    var first = mutastic("run", project.toString(), "--format=jsonl", "--report=none");
    var second = mutastic("run", project.toString(), "--format=jsonl", "--report=none");
    var named =
        mutastic(
            "run",
            project.toString(),
            "--format=jsonl",
            "--report=none",
            "--only=%s,%s,%s".formatted(EMPTY, AT_THE_END, FROM_18));

    assertThat(said(finished(second.out()))).isEqualTo(said(finished(first.out())));
    assertThat(started(first.out()).at("/propertyTests/seeded").toString())
        .isEqualTo("[\"proptastic\"]");
    var mutants = finished(named.out());
    assertThat(value(mutants.get(EMPTY))).isEqualTo("[]");
    assertThat(value(mutants.get(AT_THE_END))).isEqualTo("[0]");
    assertThat(value(mutants.get(FROM_18))).isEqualTo("18");
    assertThat(named.out()).as("no colour in a caught input").doesNotContain("\u001b");
    assertThat(project.resolve("build/proptastic")).doesNotExist();
    assertThat(project.resolve(".proptastic")).doesNotExist();
  }

  /// A copy of the sample, against the library at `coordinates` when they're given.
  private Path sample(@Nullable String coordinates) throws IOException {
    var project = Samples.copy(SAMPLES.resolve("proptastic"), work.resolve("proptastic"));
    if (coordinates != null) {
      Files.writeString(project.resolve("gradle.properties"), "proptastic=" + coordinates + "\n");
    }
    return project;
  }

  /// `project` with its test task setting proptastic's saved failures, events, corpus and colour
  /// on, by variable, and events by system property too, which proptastic reads first.
  private static Path theirSettings(Path project) throws IOException {
    var build = project.resolve("build.gradle.kts");
    Files.writeString(
        build,
        Files.readString(build)
            .replace(
                "    useJUnitPlatform()",
                """
                    useJUnitPlatform()
                    environment("PROPTASTIC_REPLAY", "true")
                    environment("PROPTASTIC_EVENTS", "true")
                    environment("PROPTASTIC_CORPUS", ".proptastic/corpus")
                    environment("PROPTASTIC_COLOR", "always")
                    systemProperty("proptastic.events", "true")\
                """));
    return project;
  }

  /// The caught input without its draw's name: `[0]` for `xs = [0]`.
  private static String value(JsonNode mutant) {
    return mutant.get("caughtInput").asString().replaceFirst("^\\w+ = ", "");
  }

  /// Each mutant's status and the input that caught it.
  private static List<String> said(Map<String, JsonNode> mutants) {
    return mutants.values().stream()
        .map(
            mutant ->
                mutant.get("id").asString()
                    + " "
                    + mutant.get("status").asString()
                    + " "
                    + mutant.path("caughtInput").asString("-"))
        .toList();
  }

  private static JsonNode ended(String events) {
    return events(events).stream()
        .filter(event -> event.get("reason").asString().equals("run-finished"))
        .findFirst()
        .orElseThrow();
  }

  private static JsonNode started(String events) {
    return events(events).stream()
        .filter(event -> event.get("reason").asString().equals("run-started"))
        .findFirst()
        .orElseThrow();
  }

  /// Each mutant's event by its id.
  private static Map<String, JsonNode> finished(String events) {
    var finished = new TreeMap<String, JsonNode>();
    events(events).stream()
        .filter(event -> event.get("reason").asString().equals("mutant-finished"))
        .forEach(event -> finished.put(event.get("id").asString(), event));
    return finished;
  }

  private static List<JsonNode> events(String events) {
    return events.lines().map(JSON::readTree).toList();
  }
}
