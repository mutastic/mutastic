package io.mutastic.worker;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ShrinkingTest {
  private static final String PROPTASTIC_SHRINK = "proptastic.shrink";

  @AfterEach
  void clear() {
    System.clearProperty(PROPTASTIC_SHRINK);
    System.clearProperty("QT_SHRINKS");
  }

  /// A test can check what proptastic shrank a failure to, as proptastic's own tests do: with its
  /// shrinking off, such a test fails whatever the code does, on a mutant's run and on the
  /// unmutated code alike. So proptastic shrinks as the build has it, on every run.
  @Test
  void proptasticShrinksAsTheBuildHasIt() {
    var shrinking = new Shrinking();

    shrinking.set(false);

    assertThat(System.getProperty(PROPTASTIC_SHRINK)).isNull();
    assertThat(System.getProperty("QT_SHRINKS")).isEqualTo("0");
  }

  /// The build's own setting, off as here, stays: mutastic neither turns it on nor off.
  @Test
  void theBuildsOwnSettingStays() {
    System.setProperty(PROPTASTIC_SHRINK, "false");
    var shrinking = new Shrinking();

    shrinking.set(true);
    assertThat(System.getProperty(PROPTASTIC_SHRINK)).isEqualTo("false");
    shrinking.set(false);
    assertThat(System.getProperty(PROPTASTIC_SHRINK)).isEqualTo("false");
  }
}
