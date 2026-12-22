package io.mutastic.api;

import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

/// The source lines a change touched, by file: what a run scoped to a change mutates. Lines only a
/// deletion touched aren't here, since there's no code left on them to mutate.
///
/// @param since what the change is measured from, as given: `main`, `HEAD`
/// @param lines each changed source file, absolute, and its changed lines, from 1
@Internal
public record ChangedLines(String since, Map<Path, Set<Integer>> lines) {
  /// Copies the map `lines`, so a map changed later doesn't change this one; each file's set of
  /// lines is kept as given.
  public ChangedLines {
    lines = Map.copyOf(lines);
  }

  /// Whether `line` of `file` (absolute) changed.
  public boolean covers(Path file, int line) {
    return lines.getOrDefault(file.toAbsolutePath().normalize(), Set.of()).contains(line);
  }

  /// Only the files under `roots`: one module's sources, of a change across a repository.
  public ChangedLines within(java.util.List<Path> roots) {
    var absolute = roots.stream().map(root -> root.toAbsolutePath().normalize()).toList();
    var kept = new java.util.HashMap<Path, Set<Integer>>();
    lines.forEach((file, changed) -> {
      if (absolute.stream().anyMatch(file::startsWith)) {
        kept.put(file, changed);
      }
    });
    return new ChangedLines(since, kept);
  }

  /// How many source files have changed lines to mutate. A file with only deletions isn't counted.
  public int files() {
    return lines.size();
  }

  /// How many changed lines there are to mutate, across all the files. Deleted lines aren't
  /// counted.
  public int lineCount() {
    return lines.values().stream().mapToInt(Set::size).sum();
  }
}
