package demo;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;

public final class Binder {
  public static int twice(int n) {
    return n * 2;
  }

  /** A type as source names it from its top-level class, as a printer of values does. */
  public static String sourceName(Class<?> type) {
    var outer = type.getDeclaringClass();
    return outer == null ? type.getSimpleName() : sourceName(outer) + "." + type.getSimpleName();
  }

  /**
   * Whether an annotation named {@code Mark} is on {@code method}: known by its simple name, as
   * code that knows a framework's marks without depending on it does.
   */
  public static boolean marked(Method method) {
    for (Annotation annotation : method.getAnnotations()) {
      if (annotation.annotationType().getSimpleName().equals("Mark")) {
        return true;
      }
    }
    return false;
  }

  /** A value as a printer of values shows it: its class's name past the package, then itself. */
  public static String describe(Object value) {
    var name = value.getClass().getName();
    return name.substring(name.lastIndexOf('.') + 1).replace('$', '.') + "[" + value + "]";
  }
}
