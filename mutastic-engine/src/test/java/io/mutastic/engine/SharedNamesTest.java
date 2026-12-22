package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.Project;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// The test classes a run's workers run by their own names: read from the class files, then grown
/// by a test seen to fail as a copy and pass by its own name (#411).
class SharedNamesTest {
  @TempDir Path root;
  private Project project;

  @BeforeEach
  void compile() throws Exception {
    project = OwnNamesProject.in(root);
  }

  @Test
  void theClassFilesSayWhichRunByTheirOwnNames() {
    assertThat(new SharedNames().of(project)).containsExactly("demo.Point");
  }

  /// Where the code reads a class's name anywhere, a class a test hands it runs by its own name.
  @Test
  void whereTheCodeReadsNamesSoDoesAClassATestHandsIt() throws Exception {
    var naming = OwnNamesProject.in(root.resolve("naming"), true);
    assertThat(new SharedNames().of(naming)).containsExactly("demo.Point", "demo.Shape");
  }

  @Test
  void aClassSeenToNeedItsNameIsAddedWithTheCopiedClassesItRefersTo() {
    var names = new SharedNames();
    assertThat(names.add(project, Set.of("demo.PrintsTest")))
        .containsExactly("demo.Helper", "demo.PrintsTest");
    assertThat(names.of(project)).containsExactly("demo.Helper", "demo.Point", "demo.PrintsTest");
  }

  @Test
  void aClassAlreadyRunByItsOwnNameAddsNothing() {
    var names = new SharedNames();
    assertThat(names.add(project, Set.of("demo.Point"))).isEmpty();
    assertThat(names.of(project)).containsExactly("demo.Point");
  }
}
