package io.mutastic.api;

import java.util.List;

/// A test that caught mutants, failed on its own after them with no mutant in, and passed in a
/// clean copy of the working directory (decision 79): what earlier runs left there made it fail. It
/// doesn't stop the run passing, but none of its catches count, as it may have failed for those
/// files with a mutant in too: each mutant it reached ran again without it.
///
/// @param files the files the run's tests made, changed or deleted in the working directory, which
///   the clean copy left out: by path from it, with `/`, sorted, at most [#MOST_FILES]
/// @param failure what it failed with in the working directory, the exception by class name; empty
///   when the worker didn't say
/// @param rerun the mutants it reached that ran again without it, by id
@Internal
public record LeftFiles(String test, List<String> files, String failure, List<String> rerun) {
  /// The most files named.
  public static final int MOST_FILES = 10;

  /// Sorts `files` and keeps the first [#MOST_FILES]; copies `rerun`.
  public LeftFiles {
    files = List.copyOf(files.stream().sorted().limit(MOST_FILES).toList());
    rerun = List.copyOf(rerun);
  }
}
