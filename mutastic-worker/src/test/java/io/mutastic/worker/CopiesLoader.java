package io.mutastic.worker;

import io.mutastic.worker.fixture.CounterTest;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/// Defines renamed copies of the fixtures' test classes, as the production loader does.
final class CopiesLoader extends ClassLoader {
  private final Set<String> topLevels;

  /// `topLevels` are the test classes a copy renames references to, by internal name
  /// (`io/mutastic/worker/fixture/CounterTest`).
  CopiesLoader(Set<String> topLevels) {
    super(CopiesLoader.class.getClassLoader());
    this.topLevels = Set.copyOf(topLevels);
  }

  @Override
  protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
    synchronized (getClassLoadingLock(name)) {
      var loaded = findLoadedClass(name);
      if (loaded == null && Renamer.runOf(name) >= 0) {
        try {
          var original =
              Objects.requireNonNull(
                  RootsLoader.classFile(roots(), Renamer.original(name)), "a fixture's class file");
          var bytes = Renamer.rename(original, topLevels, Renamer.runOf(name));
          loaded = defineClass(name, bytes, 0, bytes.length);
        } catch (Exception e) {
          throw new ClassNotFoundException(name, e);
        }
      }
      return loaded != null ? loaded : super.loadClass(name, resolve);
    }
  }

  /// The root the fixtures' class files are in.
  static List<Path> roots() throws Exception {
    var location = CounterTest.class.getProtectionDomain().getCodeSource().getLocation().toURI();
    return List.of(Path.of(location));
  }
}
