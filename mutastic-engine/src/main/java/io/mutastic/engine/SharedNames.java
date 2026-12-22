package io.mutastic.engine;

import io.mutastic.api.Project;
import java.util.Set;
import java.util.TreeSet;
import org.jspecify.annotations.Nullable;

/// The test classes every worker of one run runs by their own names, not as copies: read from the
/// class files once ([SharedTests]), and grown when a test is seen to fail as a copy and pass by
/// its class's own name ([OwnNameRetry]). Every worker a run starts after that is told the larger
/// set.
final class SharedNames {
  private @Nullable Set<String> names;

  /// The classes, by binary name.
  synchronized Set<String> of(Project project) {
    var known = names;
    if (known == null) {
      known = SharedTests.in(project.classes(), project.testClasses());
      names = known;
    }
    return known;
  }

  /// Adds the copied classes of `topLevels`, and what they refer to; the names added.
  synchronized Set<String> add(Project project, Set<String> topLevels) {
    var before = of(project);
    var after =
        SharedTests.alsoSharing(project.classes(), project.testClasses(), before, topLevels);
    names = after;
    var added = new TreeSet<>(after);
    added.removeAll(before);
    return added;
  }
}
