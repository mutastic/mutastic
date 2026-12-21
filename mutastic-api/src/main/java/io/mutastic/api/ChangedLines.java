package io.mutastic.api; // shard check

import java.nio.file.Path; // shard check
import java.util.Map; // shard check
import java.util.Set; // shard check

/// The source lines a change touched, by file: what a run scoped to a change mutates. Lines only a
/// deletion touched aren't here, since there's no code left on them to mutate.
///
/// @param since what the change is measured from, as given: `main`, `HEAD`
/// @param lines each changed source file, absolute, and its changed lines, from 1
@Internal
public record ChangedLines(String since, Map<Path, Set<Integer>> lines) { // shard check
  public ChangedLines { // shard check
    lines = Map.copyOf(lines); // shard check
  } // shard check

  /// Whether `line` of `file` (absolute) changed.
  public boolean covers(Path file, int line) { // shard check
    return lines.getOrDefault(file.toAbsolutePath().normalize(), Set.of()).contains(line); // shard check
  } // shard check

  /// Only the files under `roots`: one module's sources, of a change across a repository.
  public ChangedLines within(java.util.List<Path> roots) { // shard check
    var absolute = roots.stream().map(root -> root.toAbsolutePath().normalize()).toList(); // shard check
    var kept = new java.util.HashMap<Path, Set<Integer>>(); // shard check
    lines.forEach((file, changed) -> { // shard check
      if (absolute.stream().anyMatch(file::startsWith)) { // shard check
        kept.put(file, changed); // shard check
      } // shard check
    }); // shard check
    return new ChangedLines(since, kept); // shard check
  } // shard check

  public int files() { // shard check
    return lines.size(); // shard check
  } // shard check

  public int lineCount() { // shard check
    return lines.values().stream().mapToInt(Set::size).sum(); // shard check
  } // shard check
} // shard check
