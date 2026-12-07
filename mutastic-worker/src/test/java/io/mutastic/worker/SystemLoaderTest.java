package io.mutastic.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.mutastic.worker.fixture.CounterTest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// The worker's system class loader, run here directly: the JVM makes it before any agent starts,
/// so the coverage agent never sees it run in a worker.
///
/// Its unit tests; [SystemLoaderSignedTest] has those that sign a jar with `keytool` and
/// `jarsigner`.
class SystemLoaderTest {
  private static final String COUNTER = "io.mutastic.worker.fixture.CounterTest";

  @TempDir Path temp;

  /// Before the worker has a production loader there's nothing behind the class path; after, the
  /// JDK's lookups reach the project's classes and resources, and only the project's own.
  @Test
  void findsTheProjectOnceTheWorkerHasLoadedIt() throws Exception {
    var system = new SystemLoader(ClassLoader.getPlatformClassLoader());
    var resource = "io/mutastic/worker/fixture/CounterTest.class";
    SystemLoader.project(null);
    assertThatThrownBy(() -> system.loadClass(COUNTER)).isInstanceOf(ClassNotFoundException.class);
    assertThat(system.getResource(resource)).isNull();
    assertThat(Collections.list(system.getResources(resource))).isEmpty();

    var production =
        new ProductionLoader(
            List.of(),
            Map.of(),
            roots(),
            new TestSplit(Set.of(), Set.of(COUNTER)),
            ClassLoader.getPlatformClassLoader());
    SystemLoader.project(production);
    try {
      assertThat(system.loadClass(COUNTER).getClassLoader()).isSameAs(production);
      assertThat(system.getResource(resource)).isNotNull();
      assertThat(Collections.list(system.getResources(resource))).hasSize(1);
    } finally {
      SystemLoader.project(null);
    }
  }

  /// A `-javaagent` jar the JVM adds: its classes and resources are the system loader's own.
  @Test
  void anAgentsJarIsItsOwn() throws Exception {
    var jar = temp.resolve("agent.jar");
    try (var out = new JarOutputStream(Files.newOutputStream(jar))) {
      out.putNextEntry(new JarEntry("io/mutastic/worker/fixture/CounterTest.class"));
      out.write(Files.readAllBytes(roots().get(0).resolve(COUNTER.replace('.', '/') + ".class")));
      out.putNextEntry(new JarEntry("agent.properties"));
      out.write("premain=yes".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    var system = new SystemLoader(ClassLoader.getPlatformClassLoader());
    system.appendToClassPathForInstrumentation(jar.toString());

    assertThat(system.loadClass(COUNTER).getClassLoader()).isSameAs(system);
    assertThat(system.getResource("agent.properties")).isNotNull();
    assertThat(Collections.list(system.getResources("agent.properties"))).hasSize(1);
    assertThat(system.getResource("nowhere.properties")).isNull();
  }

  /// A class the project names for a JDK service is the production loader's, by its own name, for
  /// every run: the instance the JDK makes and the class a test reads are the same.
  @Test
  void aServiceClassIsSharedByEveryRun() throws Exception {
    var production =
        new ProductionLoader(
            List.of(),
            Map.of(),
            roots(),
            new TestSplit(Set.of(), Set.of(COUNTER)),
            ClassLoader.getPlatformClassLoader());
    var first = new TestLoader(roots(), production, 1);
    var second = new TestLoader(roots(), production, 2);

    assertThat(first.copyOf(COUNTER)).isEqualTo(COUNTER);
    assertThat(first.loadClass(COUNTER)).isSameAs(second.loadClass(COUNTER));
    assertThat(first.loadClass(COUNTER).getClassLoader()).isSameAs(production);
  }

  /// A name with a character no path may have, as commons-lang's fuzz test asks for, is no class or
  /// resource of a library directory: not found, as the JDK's loader says.
  @Test
  void aNameNoPathCanHaveIsNotFoundInALibraryDirectory() throws Exception {
    var directory = Files.createDirectories(temp.resolve("classes"));
    var system = new SystemLoader(ClassLoader.getPlatformClassLoader(), directory.toString());

    assertThatThrownBy(() -> Class.forName("a\u0000b", false, system))
        .isInstanceOf(ClassNotFoundException.class);
    assertThat(system.getResource("a\u0000b")).isNull();
  }

  /// A library's class is the system loader's own, with the jar it came from, so a library that
  /// looks a class up by its own loader finds the project's, as it does on a build's class path.
  @Test
  void aLibraryIsItsOwnAndFindsTheProject() throws Exception {
    var jar = jarOf(temp.resolve("library.jar"), PROVIDER, PROVIDER + "$Rot13");
    var system = new SystemLoader(ClassLoader.getPlatformClassLoader(), jar.toString());
    var production =
        new ProductionLoader(
            List.of(), Map.of(), roots(), new TestSplit(Set.of(), Set.of(COUNTER)), system);
    SystemLoader.project(production);
    try {
      var library = system.loadClass(PROVIDER);

      assertThat(library.getClassLoader()).isSameAs(system);
      assertThat(library.getProtectionDomain().getCodeSource().getLocation())
          .isEqualTo(jar.toUri().toURL());
      assertThat(Class.forName(COUNTER, false, library.getClassLoader()).getClassLoader())
          .isSameAs(production);
    } finally {
      SystemLoader.project(null);
    }
  }

  /// A name neither the libraries nor the project have isn't found, from either side: the project
  /// asks back here for what it hasn't got, and this doesn't ask it again.
  @Test
  void aNameNoOneHasIsntFoundFromEitherSide() throws Exception {
    var system = new SystemLoader(ClassLoader.getPlatformClassLoader(), "");
    var production =
        new ProductionLoader(
            List.of(), Map.of(), roots(), new TestSplit(Set.of(), Set.of()), system);
    SystemLoader.project(production);
    try {
      assertThatThrownBy(() -> system.loadClass("com.example.Nowhere"))
          .isInstanceOf(ClassNotFoundException.class);
      assertThatThrownBy(() -> production.loadClass("com.example.Nowhere"))
          .isInstanceOf(ClassNotFoundException.class);
    } finally {
      SystemLoader.project(null);
    }
  }

  /// The providers a project names, comments and blank lines left out; only for the JDK's services.
  @Test
  void readsTheProvidersTheProjectNames() throws IOException {
    var services = Files.createDirectories(temp.resolve("META-INF/services"));
    Files.writeString(
        services.resolve("java.lang.System$LoggerFinder"),
        "# the test's finder\n\ncom.example.RecordingFinder  # records\n");
    Files.writeString(services.resolve("org.example.Plugin"), "com.example.NotTheJdks\n");

    assertThat(TestSplit.providersIn(List.of(temp, temp.resolve("missing"))))
        .containsExactly("com.example.RecordingFinder");
  }

  private static final String PROVIDER = "io.mutastic.worker.fixture.Rot13Provider";

  /// A jar of these classes, from the test classes.
  private static Path jarOf(Path jar, String... classes) throws Exception {
    try (var out = new JarOutputStream(Files.newOutputStream(jar))) {
      for (var name : classes) {
        var entry = name.replace('.', '/') + ".class";
        out.putNextEntry(new JarEntry(entry));
        out.write(Files.readAllBytes(roots().get(0).resolve(entry)));
      }
    }
    return jar;
  }

  private static List<Path> roots() throws Exception {
    return List.of(
        Path.of(CounterTest.class.getProtectionDomain().getCodeSource().getLocation().toURI()));
  }
}
