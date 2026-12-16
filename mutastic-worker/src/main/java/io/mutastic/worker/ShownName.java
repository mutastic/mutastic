package io.mutastic.worker;

import java.lang.annotation.Annotation;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import org.junit.platform.commons.JUnitException;
import org.junit.platform.engine.support.descriptor.MethodSource;
import org.junit.platform.launcher.TestIdentifier;

/// The name a failing test's framework shows for it, where the test's code gives one (decision 83):
/// JUnit 5 and 6's `@DisplayName` on the test method, or a TestNG `@Test`'s `description`. A
/// `@DisplayName` on a class, a name JUnit's `DisplayNameGenerator` makes, and JUnit 4 give none,
/// and nor does a blank one. A case of a parameterized test has its method's.
///
/// The protocol carries it as `named` and the name, with a backslash, a tab, a line feed and a
/// carriage return escaped as `\\`, `\t`, `\n` and `\r` so it stays one field of one line, and
/// `-\t` for a test that has none. The engine reads it back as the code gives it.
final class ShownName {
  /// What the protocol says for a test whose code gives it no display name.
  static final String NONE = "-\t";

  /// Each annotation that gives a test a display name, by its class's name, and the element that
  /// holds the name.
  private static final Map<String, String> GIVEN_BY =
      Map.of(
          "org.junit.jupiter.api.DisplayName",
          "value",
          "org.testng.annotations.Test",
          "description");

  private ShownName() {}

  /// `named\tfar zones pay more`, or [#NONE].
  static String of(TestIdentifier test) {
    return test.getSource()
        .filter(MethodSource.class::isInstance)
        .map(MethodSource.class::cast)
        .flatMap(ShownName::method)
        .flatMap(ShownName::given)
        .map(name -> "named\t" + encoded(name))
        .orElse(NONE);
  }

  /// The method a source names, unless it can't be found: then the test has no display name, as its
  /// failure is said all the same.
  private static Optional<Method> method(MethodSource source) {
    try {
      return Optional.of(source.getJavaMethod());
    } catch (JUnitException | LinkageError e) {
      return Optional.empty();
    }
  }

  /// The display name `method`'s annotations give it, unless it's blank.
  static Optional<String> given(Method method) {
    for (Annotation annotation : method.getAnnotations()) {
      var element = GIVEN_BY.get(annotation.annotationType().getName());
      if (element != null) {
        var name = element(annotation, element).filter(text -> !text.isBlank());
        if (name.isPresent()) {
          return name;
        }
      }
    }
    return Optional.empty();
  }

  /// The text `annotation`'s `element` holds, read by name: the framework's classes are the
  /// project's, not the worker's.
  private static Optional<String> element(Annotation annotation, String element) {
    try {
      return Optional.of(annotation.annotationType().getMethod(element).invoke(annotation))
          .filter(String.class::isInstance)
          .map(String.class::cast);
    } catch (NoSuchMethodException | IllegalAccessException | InvocationTargetException e) {
      return Optional.empty();
    }
  }

  /// `name` as one field of one line: a backslash, a tab, a line feed and a carriage return
  /// escaped.
  static String encoded(String name) {
    return name.replace("\\", "\\\\")
        .replace("\t", "\\t")
        .replace("\n", "\\n")
        .replace("\r", "\\r");
  }
}
