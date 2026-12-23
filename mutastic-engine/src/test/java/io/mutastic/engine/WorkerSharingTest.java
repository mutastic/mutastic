package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// Every worker of a run, and every worker one starts in its place, runs the same test classes by
/// their own names, so a class a retry shared (#411) runs so in them all. No worker starts here.
class WorkerSharingTest {
  @TempDir Path root;

  @Test
  void everyWorkerOfARunSharesTheNames() throws Exception {
    var project = OwnNamesProject.in(root);
    var names = new SharedNames();
    var worker =
        new TestWorker(
            project,
            root.resolve("worker.jar"),
            root.resolve("worker.log"),
            new ClassesToWarm(),
            root.resolve("resources"));
    assertThat(worker.sharing(names)).isSameAs(worker);
    assertThat(worker.sharedNames()).isSameAs(names);
    assertThat(worker.project()).isSameAs(project);
    assertThat(worker.another(root.resolve("2.log")).sharedNames()).isSameAs(names);
    var moved = worker.anotherIn(root.resolve("3.log"), root.resolve("copy"));
    assertThat(moved.sharedNames()).isSameAs(names);
    assertThat(moved.project().workingDirectory()).isEqualTo(root.resolve("copy"));

    names.add(project, Set.of("demo.PrintsTest"));
    assertThat(worker.sharedTests())
        .containsExactly("demo.Helper", "demo.Point", "demo.PrintsTest");
  }
}
