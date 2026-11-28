package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/// `equals` and `canEqual` as Lombok before 1.18.34 writes them, unmarked, and the shapes a person
/// writes, from one compile.
class LombokEqualsTest {
  /// What delombok gives for `@EqualsAndHashCode` on a class with one field.
  private static final String LOMBOKS =
      """
      package lombok_shapes;
      public class Lomboks {
        private int total;
        public boolean equals(Object o) {
          if (o == this) return true;
          if (!(o instanceof Lomboks)) return false;
          Lomboks other = (Lomboks) o;
          if (!other.canEqual((Object) this)) return false;
          return this.total == other.total;
        }
        protected boolean canEqual(Object other) {
          return other instanceof Lomboks;
        }
      }
      """;

  /// A `canEqual` a person widened: public, so not Lombok's.
  private static final String PUBLIC_CAN_EQUAL =
      """
      package lombok_shapes;
      public class PublicCanEqual {
        private int total;
        public boolean equals(Object o) {
          return o instanceof PublicCanEqual other && other.canEqual(this) && total == other.total;
        }
        public boolean canEqual(Object other) {
          return other instanceof PublicCanEqual;
        }
      }
      """;

  /// One that checks more than the type: not Lombok's either.
  private static final String CHECKING_CAN_EQUAL =
      """
      package lombok_shapes;
      public class CheckingCanEqual {
        private int total;
        public boolean equals(Object o) {
          return o instanceof CheckingCanEqual other && other.canEqual(this) && total == other.total;
        }
        protected boolean canEqual(Object other) {
          return other instanceof CheckingCanEqual && other != this;
        }
      }
      """;

  /// An `equals` with no `canEqual` at all.
  private static final String PLAIN =
      """
      package lombok_shapes;
      public class Plain {
        private int total;
        public boolean equals(Object o) {
          return o instanceof Plain other && total == other.total;
        }
      }
      """;

  private static Map<String, byte[]> classes;

  @BeforeAll
  static void compile() throws Exception {
    classes =
        Javac.compile(
            List.of(
                new Javac.Source("lombok_shapes.Lomboks", LOMBOKS),
                new Javac.Source("lombok_shapes.PublicCanEqual", PUBLIC_CAN_EQUAL),
                new Javac.Source("lombok_shapes.CheckingCanEqual", CHECKING_CAN_EQUAL),
                new Javac.Source("lombok_shapes.Plain", PLAIN)),
            List.of(),
            "-g");
  }

  private static ClassModel model(String simpleName) {
    return ClassFile.of().parse(classes.get("lombok_shapes." + simpleName));
  }

  private static boolean skipped(String simpleName, String method) {
    var owner = model(simpleName);
    MethodModel found =
        owner.methods().stream()
            .filter(each -> each.methodName().stringValue().equals(method))
            .findFirst()
            .orElseThrow();
    return new LombokEquals().skip(owner, found).isPresent();
  }

  @Test
  void lombokssEqualsAndCanEqualAreSkippedAsGenerated() {
    assertThat(skipped("Lomboks", "equals")).isTrue();
    assertThat(skipped("Lomboks", "canEqual")).isTrue();
    assertThat(new LombokEquals().skip(model("Lomboks"), model("Lomboks").methods().getFirst()))
        .isEmpty();
  }

  @Test
  void aCanEqualAPersonWroteKeepsItsMutants() {
    assertThat(skipped("PublicCanEqual", "equals")).isFalse();
    assertThat(skipped("PublicCanEqual", "canEqual")).isFalse();
    assertThat(skipped("CheckingCanEqual", "equals")).isFalse();
    assertThat(skipped("CheckingCanEqual", "canEqual")).isFalse();
  }

  @Test
  void anEqualsWithNoCanEqualKeepsItsMutants() {
    assertThat(skipped("Plain", "equals")).isFalse();
  }
}
