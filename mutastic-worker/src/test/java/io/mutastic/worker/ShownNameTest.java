package io.mutastic.worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.platform.engine.TestDescriptor;
import org.junit.platform.engine.TestSource;
import org.junit.platform.engine.UniqueId;
import org.junit.platform.engine.support.descriptor.AbstractTestDescriptor;
import org.junit.platform.engine.support.descriptor.ClassSource;
import org.junit.platform.engine.support.descriptor.MethodSource;
import org.junit.platform.launcher.TestIdentifier;

/// The display name a test's code gives it, as the `RESULT` line carries it (decision 83).
class ShownNameTest {
  /// A class's display name is the class's, not its tests'.
  @DisplayName("the class")
  static final class Shown {
    @DisplayName("big \"orders\"\tpay\nless \\ still")
    void named() {}

    @DisplayName("   ")
    void blank() {}

    void unnamed() {}
  }

  @Test
  void aMethodsDisplayNameIsCarriedEscapedOnOneField() throws Exception {
    assertThat(ShownName.of(test(MethodSource.from(method("named")))))
        .isEqualTo("named\tbig \"orders\"\\tpay\\nless \\\\ still");
  }

  @Test
  void aBlankOneAClasssOneAndNoneAreNone() throws Exception {
    assertThat(ShownName.of(test(MethodSource.from(method("blank"))))).isEqualTo(ShownName.NONE);
    assertThat(ShownName.of(test(MethodSource.from(method("unnamed"))))).isEqualTo(ShownName.NONE);
    assertThat(ShownName.of(test(ClassSource.from(Shown.class)))).isEqualTo(ShownName.NONE);
    assertThat(ShownName.NONE).isEqualTo("-\t");
  }

  /// A source whose method can't be found names none: the failure is said all the same.
  @Test
  void aMethodThatCantBeFoundNamesNone() {
    assertThat(ShownName.of(test(MethodSource.from("com.example.Gone", "test", ""))))
        .isEqualTo(ShownName.NONE);
  }

  private static Method method(String name) throws NoSuchMethodException {
    return Shown.class.getDeclaredMethod(name);
  }

  private static TestIdentifier test(TestSource source) {
    return TestIdentifier.from(
        new AbstractTestDescriptor(UniqueId.root("engine", "shown"), "shown", source) {
          @Override
          public TestDescriptor.Type getType() {
            return TestDescriptor.Type.TEST;
          }
        });
  }
}
