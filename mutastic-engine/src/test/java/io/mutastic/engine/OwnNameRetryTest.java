package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.Listener;
import io.mutastic.api.Project;
import java.lang.classfile.ClassFile;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// A test that fails the coverage pass and its reruns as a renamed copy runs by its class's own
/// name (#411), on a worker that answers as each test says.
class OwnNameRetryTest {
  private static final String PRINTS = "demo.PrintsTest#prints";
  private static final String NESTED = "demo.PrintsTest$Empty#shows";
  private static final String OTHER = "demo.OtherTest#adds";

  @TempDir Path root;
  private Project project;
  private final Coverage coverage = new Coverage(ClassFile.of());
  private final SharedByRetry shared = new SharedByRetry(new Coverage(ClassFile.of()));

  /// The tests' runs by their own names, and how each goes: true for a pass.
  private final List<String> ran = new ArrayList<>();

  private Predicate<String> passing = test -> true;
  private List<String> failingAgain = List.of();
  private Worker worker;

  /// A worker whose coverage pass again fails [#failingAgain], and whose runs of a test go as
  /// [#passing] says, each noted in [#ran].
  private final class Worker implements OwnNameRetry.Worker {
    private final SharedNames names = new SharedNames();
    private final List<List<String>> covered = new ArrayList<>();
    private int closed;
    private int asked;

    @Override
    public Project project() {
      return project;
    }

    @Override
    public SharedNames sharedNames() {
      asked++;
      return names;
    }

    @Override
    public void close() {
      closed++;
    }

    @Override
    public TestWorker.Baseline cover(
        Map<String, byte[]> instrumented,
        List<String> testClasses,
        Coverage coverage,
        Listener listener) {
      covered.add(testClasses);
      coverage.recordCases(1, 1);
      return new TestWorker.Baseline(failingAgain.isEmpty(), failingAgain, Map.of(), Map.of());
    }

    @Override
    public boolean passes(String test, Duration timeout) {
      ran.add(test);
      assertThat(ran).as("runs by its own name").hasSizeLessThan(10);
      return passing.test(test);
    }
  }

  @BeforeEach
  void compile() throws Exception {
    project = OwnNamesProject.in(root);
    worker = new Worker();
    coverage.recordCases(40, 2);
  }

  /// A rerun as a copy that fails, as every rerun of a test a copy broke does.
  private static boolean failsAgain(String test) {
    return false;
  }

  private OwnNameRetry.Judged judged(String... failing) {
    return new OwnNameRetry(worker, Map.of(), coverage, shared)
        .judged(
            new TestWorker.Baseline(false, List.of(failing), Map.of(), Map.of()),
            OwnNameRetryTest::failsAgain);
  }

  @Test
  void aTestACopyBrokeStaysInAndItsClassRunsByItsOwnName() {
    var judged = judged(PRINTS);
    assertThat(judged.stillFailing()).isEmpty();
    assertThat(judged.flaky()).isEmpty();
    assertThat(worker.names.of(project))
        .containsExactly("demo.Helper", "demo.Point", "demo.PrintsTest");
    assertThat(worker.closed).isEqualTo(1);
    assertThat(worker.covered).containsExactly(List.of("demo.Helper", "demo.PrintsTest"));
    assertThat(ran).containsExactly(PRINTS, PRINTS);
    assertThat(shared.reaches(List.of(NESTED))).isTrue();
    assertThat(coverage.casesRan()).isEqualTo(40);
    assertThat(coverage.casesSkipped()).isEqualTo(2);
  }

  @Test
  void aTestThatPassesAgainAsACopyIsFlakyAndRunsNothingByItsOwnName() {
    var judged =
        new OwnNameRetry(worker, Map.of(), coverage, shared)
            .judged(
                new TestWorker.Baseline(false, List.of(PRINTS, OTHER), Map.of(), Map.of()),
                test -> test.equals(OTHER));
    assertThat(judged.flaky()).containsExactly(OTHER);
    assertThat(judged.stillFailing()).isEmpty();
  }

  @Test
  void aPassingBaselineRunsNothingAgain() {
    var judged =
        new OwnNameRetry(worker, Map.of(), coverage, shared)
            .judged(
                new TestWorker.Baseline(true, List.of(), Map.of(), Map.of()),
                OwnNameRetryTest::failsAgain);
    assertThat(judged.flaky()).isEmpty();
    assertThat(judged.stillFailing()).isEmpty();
    assertThat(worker.asked).isZero();
    assertThat(worker.closed).isZero();
    assertThat(worker.covered).isEmpty();
  }

  @Test
  void aTestThatFailsByItsOwnNameTooStillFails() {
    failingAgain = List.of(PRINTS);
    assertThat(judged(PRINTS).stillFailing()).containsExactly(PRINTS);
    assertThat(ran).isEmpty();
  }

  @Test
  void aTestOfTheSameClassThatPassesByItsOwnNameStaysIn() {
    failingAgain = List.of(NESTED);
    assertThat(judged(PRINTS, NESTED).stillFailing()).containsExactly(NESTED);
    assertThat(ran).containsExactly(PRINTS, PRINTS);
  }

  /// A flaky test isn't taken for one a copy broke: it must pass every run by its own name.
  @Test
  void aTestThatFailsOnceByItsOwnNameStillFails() {
    passing = test -> ran.size() < 2;
    assertThat(judged(PRINTS).stillFailing()).containsExactly(PRINTS);
    assertThat(ran).containsExactly(PRINTS, PRINTS);
  }

  /// A class run by its own name keeps its statics, which can break another of its tests, or a
  /// class shared with it: then none of them is taken for one a copy broke.
  @Test
  void aTestThatFailsOnlyOnceTheClassIsSharedFailsTheRetry() {
    failingAgain = List.of(PRINTS, "demo.Helper#helps");
    assertThat(judged(PRINTS, NESTED).stillFailing()).containsExactly(PRINTS, NESTED);
    assertThat(ran).isEmpty();
  }

  @Test
  void onlyATestOfAClassRunByItsOwnNameIsRetried() {
    var judged = judged(PRINTS, "other.pkg.ElsewhereTest#a", "[engine:junit-jupiter]");
    assertThat(judged.stillFailing())
        .containsExactly("other.pkg.ElsewhereTest#a", "[engine:junit-jupiter]");
    assertThat(ran).containsExactly(PRINTS, PRINTS);
  }

  @Test
  void aClassThatRunsByItsOwnNameAlreadyIsNoRetry() {
    assertThat(judged("demo.Point#moves").stillFailing()).containsExactly("demo.Point#moves");
    assertThat(worker.closed).isZero();
    assertThat(worker.covered).isEmpty();
    assertThat(shared.reaches(List.of("demo.Point#moves"))).isFalse();
  }

  @Test
  void aNestedClassesTestIsItsTopLevelClasss() {
    assertThat(OwnNameRetry.topLevel("com.example.FooTest$Inner#bar()"))
        .isEqualTo("com.example.FooTest");
  }

  @Test
  void aTestOrAClassWithNoNestingIsItsOwnClasss() {
    assertThat(OwnNameRetry.topLevel("com.example.FooTest#bar()")).isEqualTo("com.example.FooTest");
    assertThat(OwnNameRetry.topLevel("com.example.FooTest")).isEqualTo("com.example.FooTest");
  }

  @Test
  void aClassInNoPackageIsItsOwnTopLevel() {
    assertThat(OwnNameRetry.topLevel("FooTest$Inner#bar()")).isEqualTo("FooTest");
  }

  /// Only a `$` in the class's own name nests it: one in a package's name is part of that name.
  @Test
  void aDollarInThePackageNestsNothing() {
    assertThat(OwnNameRetry.topLevel("com.ex$.FooTest$Inner#bar()")).isEqualTo("com.ex$.FooTest");
  }
}
