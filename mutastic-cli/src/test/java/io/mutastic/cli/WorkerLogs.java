package io.mutastic.cli;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.extension.AfterTestExecutionCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.io.TempDir;

/// A failed test's mutastic logs, kept: the end-to-end tests run mutastic on a sample copied into a
/// `@TempDir`, which JUnit deletes after the test, and with it the worker's log a failure points to
/// (#250). So when a test fails, every log under its temporary directories' `build/mutastic` or
/// `target/mutastic` is copied to `mutastic.workerLogs`, in `<class>.<method>/`, before the
/// directory goes. CI keeps that with the reports.
///
/// Found by JUnit from the service file, as the build file asks it to.
public final class WorkerLogs implements AfterTestExecutionCallback {
  @Override
  public void afterTestExecution(ExtensionContext context) throws IOException {
    if (context.getExecutionException().isEmpty()) {
      return;
    }
    var into = System.getProperty("mutastic.workerLogs");
    var instance = context.getTestInstance().orElse(null);
    if (into == null || instance == null) {
      return;
    }
    var test =
        context.getRequiredTestClass().getSimpleName()
            + "."
            + context.getTestMethod().map(method -> method.getName()).orElse("test");
    var kept = Path.of(into).resolve(test);
    for (var dir : tempDirs(instance)) {
      for (var log : logs(dir)) {
        var target = kept.resolve(dir.relativize(log).toString());
        Files.createDirectories(target.getParent());
        Files.copy(log, target);
      }
    }
  }

  /// The `@TempDir` fields' directories of `instance`, its class's and its superclasses'.
  private static List<Path> tempDirs(Object instance) {
    var dirs = new ArrayList<Path>();
    for (Class<?> type = instance.getClass(); type != null; type = type.getSuperclass()) {
      for (Field field : type.getDeclaredFields()) {
        if (field.isAnnotationPresent(TempDir.class) && field.getType() == Path.class) {
          try {
            field.setAccessible(true);
            if (field.get(instance) instanceof Path dir) {
              dirs.add(dir);
            }
          } catch (ReflectiveOperationException | RuntimeException e) {
            // a field it can't read keeps nothing
          }
        }
      }
    }
    return dirs;
  }

  /// The logs mutastic wrote under `dir`: its work directories' `*.log`.
  private static List<Path> logs(Path dir) throws IOException {
    if (!Files.isDirectory(dir)) {
      return List.of();
    }
    try (Stream<Path> found = Files.walk(dir)) {
      return found
          .filter(Files::isRegularFile)
          .filter(path -> path.getFileName().toString().endsWith(".log"))
          .filter(
              path -> path.toString().replace('\\', '/').matches(".*/(build|target)/mutastic/.*"))
          .toList();
    }
  }
}
