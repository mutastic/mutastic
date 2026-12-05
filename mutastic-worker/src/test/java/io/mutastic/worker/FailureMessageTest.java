package io.mutastic.worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.InvocationTargetException;
import java.util.Set;
import org.junit.jupiter.api.Test;

/// What a failure of a test run as a renamed copy says (#419): copies named as the build names
/// them, unless that would make the message lie.
class FailureMessageTest {
  private static final String DIFF_RESULT = "io.mutastic.worker.fixture.DiffResultTest";
  private static final Set<String> TOP_LEVELS = Set.of("io/mutastic/worker/fixture/DiffResultTest");

  /// commons-lang's `DiffResultTest#testToStringOutput` as a copy: named as the build names it, the
  /// copy's name read the same as the one the test expected, so both sides of the message did.
  @Test
  void aTestThatComparedItsCopysNameWithTheBuildsSaysWhatItSaw() throws Exception {
    var copy = Renamer.renamed(DIFF_RESULT, DIFF_RESULT, 41);

    var message = Worker.message(failureOf(copy, "testToStringOutput"));

    assertThat(message)
        .isEqualTo(
            "expected: <DiffResultTest.EmptyClass[test=false] differs from"
                + " DiffResultTest.EmptyClass[test=true]> but was: <DiffResultTest__m41.EmptyClass"
                + "[test=false] differs from DiffResultTest__m41.EmptyClass[test=true]>");
  }

  @Test
  void aCopyNamedAloneIsNamedAsTheBuildNamesIt() throws Exception {
    var copy = Renamer.renamed(DIFF_RESULT, DIFF_RESULT, 42);

    var message = Worker.message(failureOf(copy, "testNamesOnlyItself"));

    assertThat(message).isEqualTo("no diff for DiffResultTest.EmptyClass[test=false]");
  }

  @Test
  void readsACopyBesideItsOriginalHoweverTheyreNamed() {
    Renamer.renamed("com.example.RowTest", "com.example.RowTest", 5);

    assertThat(
            Renamer.namesACopyBesideItsOriginal("expected <RowTest$Row> but was <RowTest__m5$Row>"))
        .isTrue();
    assertThat(
            Renamer.namesACopyBesideItsOriginal(
                "expected <com.example.RowTest> but was <com.example.RowTest__m5>"))
        .isTrue();
    assertThat(Renamer.namesACopyBesideItsOriginal("RowTest__m5 failed at RowTest__m5.check"))
        .isFalse();
    assertThat(Renamer.namesACopyBesideItsOriginal("RowTest__m5 isn't BigRowTest or RowTests"))
        .isFalse();
    // a class named like a copy that this worker didn't make
    assertThat(Renamer.namesACopyBesideItsOriginal("expected <RowTest> but was <RowTest__m6>"))
        .isFalse();
  }

  /// What `method` of `copy`, defined as the worker defines it, failed with.
  private static Throwable failureOf(String copy, String method) throws Exception {
    var copied = new CopiesLoader(TOP_LEVELS).loadClass(copy);
    var test = copied.getConstructor().newInstance();
    try {
      copied.getMethod(method).invoke(test);
    } catch (InvocationTargetException e) {
      return e.getCause();
    }
    throw new AssertionError(method + " passed");
  }
}
