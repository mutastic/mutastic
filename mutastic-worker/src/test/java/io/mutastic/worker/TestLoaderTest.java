package io.mutastic.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.mutastic.worker.fixture.CounterTest;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TestLoaderTest {
  private static final String COUNTER = "io.mutastic.worker.fixture.CounterTest";

  /// Spring's `@ConditionalOnMissingBean` loads a scanned test `@Configuration` by the name of its
  /// class file: `Class.forName` must give a class of that name, or the JVM refuses it and the
  /// condition can't see the bean.
  @Test
  void aSplitTestByItsOriginalNameIsThatClassAndTheRunGetsItsCopy() throws Exception {
    var roots = roots();
    var production =
        new ProductionLoader(
            List.of(),
            Map.of(),
            roots,
            new TestSplit(Set.of(COUNTER), Set.of()),
            ClassLoader.getPlatformClassLoader());
    var tests = new TestLoader(roots, production, 2);

    assertThat(Class.forName(COUNTER, false, tests).getName()).isEqualTo(COUNTER);
    assertThat(tests.copyOf(COUNTER)).isEqualTo(COUNTER + "__m2");
    assertThat(tests.loadClass(tests.copyOf(COUNTER)).getName()).isEqualTo(COUNTER + "__m2");
    assertThat(tests.copyOf("io.mutastic.worker.fixture.Other"))
        .isEqualTo("io.mutastic.worker.fixture.Other");
  }

  /// A parameterized test taking a class of the tests beside the code takes the run's copy of it:
  /// selected by the type the build gave it, the copy has no such method.
  @Test
  void aCopysMethodTakesCopiesOfTheSplitTestClassesItsParametersName() throws Exception {
    var production =
        new ProductionLoader(
            List.of(),
            Map.of(),
            roots(),
            new TestSplit(Set.of(COUNTER), Set.of()),
            ClassLoader.getPlatformClassLoader());
    var tests = new TestLoader(roots(), production, 3);

    assertThat(tests.parametersOfCopy("")).isEmpty();
    assertThat(tests.parametersOfCopy(COUNTER + ", int, java.lang.String"))
        .isEqualTo(COUNTER + "__m3, int, java.lang.String");
    assertThat(tests.parametersOfCopy(COUNTER + "$Step[][]," + COUNTER + "[]"))
        .isEqualTo(COUNTER + "__m3$Step[][], " + COUNTER + "__m3[]");
    assertThat(tests.parametersOfCopy("[[L" + COUNTER + ";, [I"))
        .isEqualTo("[[L" + COUNTER + "__m3;, [I");
  }

  /// A name of thousands of parts, as commons-lang's fuzz test asks for, isn't found, as the JDK's
  /// loaders say: it overflowed the stack reading it for a copy's name.
  @Test
  void aNameOfThousandsOfPartsIsNotFound() throws Exception {
    var roots = roots();
    var production =
        new ProductionLoader(
            List.of(),
            Map.of(),
            roots,
            new TestSplit(Set.of(COUNTER), Set.of()),
            ClassLoader.getPlatformClassLoader());
    var tests = new TestLoader(roots, production, 2);

    for (ClassLoader loader : List.of(production, tests)) {
      assertThatThrownBy(() -> Class.forName("a.".repeat(5_000) + "b", false, loader))
          .isInstanceOf(ClassNotFoundException.class);
    }
  }

  /// A name with a character no path may have, as commons-lang's fuzz test asks for through its
  /// context loader, isn't a class or resource of the roots: not found, as the JDK's loader says.
  /// `Class.forName` refuses some such names before asking a loader, so the loaders are asked
  /// directly.
  @Test
  void aNameNoPathCanHaveIsNotFound() throws Exception {
    var roots = roots();
    var production =
        new ProductionLoader(
            List.of(),
            Map.of(),
            roots,
            new TestSplit(Set.of(COUNTER), Set.of()),
            ClassLoader.getPlatformClassLoader());
    var tests = new TestLoader(roots, production, 2);

    for (ClassLoader loader : List.of(production, tests)) {
      assertThatThrownBy(() -> loader.loadClass("a\u0000b"))
          .isInstanceOf(ClassNotFoundException.class);
      assertThat(loader.getResource("a\u0000b")).isNull();
    }
  }

  private static List<Path> roots() throws Exception {
    return List.of(
        Path.of(CounterTest.class.getProtectionDomain().getCodeSource().getLocation().toURI()));
  }
}
