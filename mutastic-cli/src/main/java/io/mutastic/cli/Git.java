package io.mutastic.cli;

import io.mutastic.api.ChangedLines;
import io.mutastic.output.Correction;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/// The Java and Kotlin lines a change touched, from git: since the merge-base of `HEAD` and a
/// commit, so `--since=main` on a branch is the branch's own change, uncommitted edits and new
/// files included. Lines a change only deleted aren't there: nothing is left on them to mutate.
final class Git {
  /// `@@ -12,3 +14,5 @@`: five lines from line 14 of the new file.
  private static final Pattern HUNK =
      Pattern.compile("^@@ -\\d+(?:,\\d+)? \\+(?<start>\\d+)(?:,(?<count>\\d+))? @@");

  /// The files mutastic mutates the classes of, in whichever source sets the build compiles them
  /// from: [ChangedLines#within] keeps a module's own.
  static final List<String> SOURCES = List.of("*.java", "*.kt");

  /// The working tree against a commit, which goes last: changed lines only.
  private static final List<String> DIFF =
      List.of("diff", "--unified=0", "--no-color", "--no-ext-diff", "--no-renames");

  private final Path directory;

  /// The git command: `git`, from the `PATH`.
  private final String git;

  Git(Path directory) {
    this(directory, "git");
  }

  Git(Path directory, String git) {
    this.directory = directory;
    this.git = git;
  }

  /// The commit checked out: where a gated task starts.
  String head() {
    return committed(Unavailable.GATE);
  }

  /// What asks git, and why, as a message about git missing starts: `--since asks git what
  /// changed`.
  private String committed(String asking) {
    return run(List.of("rev-parse", "--verify", "--quiet", "HEAD"))
        .orElseThrow(() -> unavailable(asking))
        .strip();
  }

  /// Why git can't say where a change starts, said as what to do: install git, make the directory a
  /// repository, or make the repository's first commit.
  private Unavailable unavailable(String asking) {
    var here = Main.typed(directory);
    var cd = here.isEmpty() ? "" : "cd " + Correction.quoted(here) + " && ";
    var named = here.isEmpty() ? "this directory" : here;
    if (run(List.of("--version")).isEmpty()) {
      return new Unavailable(
          asking,
          "%s, and git isn't installed. To install it: https://git-scm.com/downloads"
              .formatted(asking));
    }
    if (run(List.of("rev-parse", "--show-toplevel")).isEmpty()) {
      return new Unavailable(
          asking,
          ("%s, and %s isn't in a git repository. To make it one, with its files as the first commit:\n"
                  + "  %sgit init && git add -A && git commit -m start")
              .formatted(asking, named, cd));
    }
    return new Unavailable(
        asking,
        ("%s, and the git repository %s is in has no commit yet. To make the first:\n"
                + "  %sgit add -A && git commit -m start")
            .formatted(asking, named, cd));
  }

  /// git can't say where a change starts, for `--since` or the gate: it isn't installed, the
  /// directory isn't in a repository, or the repository has no commit yet. The message says which,
  /// and what to do about it; the command to run without git follows it once the command line is
  /// known ([Failure]): the same without `--since`, or `run` in place of the gate.
  static final class Unavailable extends Main.ConfigException {
    @java.io.Serial private static final long serialVersionUID = 1L;

    static final String SINCE = "--since asks git what changed";
    static final String GATE = "the gate starts a task from a git commit";

    private final boolean gate;

    Unavailable(String asking, String message) {
      super("git", message);
      this.gate = asking.equals(GATE);
    }

    /// Whether the gate asked, rather than `--since`.
    boolean gate() {
      return gate;
    }
  }

  /// The working tree as git would commit it, untracked files included and ignored ones not: the
  /// same hash for the same files. A scratch index takes the files, so the real one is untouched.
  String tree() {
    try {
      var index = Files.createTempFile("mutastic-gate", ".index");
      try {
        var real =
            Path.of(output(List.of("rev-parse", "--git-path", "index"), "no git index").strip());
        // The copy keeps the index's time: git trusts a file whose size and time it has, unless
        // the file is as new as the index. A copy made now would hide a change made in the same
        // second that kept the size, where git compares times to the second.
        Files.copy(
            directory.resolve(real),
            index,
            java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            java.nio.file.StandardCopyOption.COPY_ATTRIBUTES);
        var scratch = Map.of("GIT_INDEX_FILE", index.toString());
        if (run(List.of("add", "--all"), scratch).isEmpty()) {
          throw new Main.ConfigException("git", "git couldn't read the working tree");
        }
        return run(List.of("write-tree"), scratch).orElse("").strip();
      } finally {
        Files.deleteIfExists(index);
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /// The repository's top directory, absolute.
  Path toplevel() {
    return Path.of(output(List.of("rev-parse", "--show-toplevel"), "no git repository").strip())
        .toAbsolutePath()
        .normalize();
  }

  /// The files of `tree`, as [#tree] gives one, into a tar file: a copy of the working tree that
  /// leaves it as it is.
  void archive(String tree, Path tar) {
    output(
        List.of("archive", "--format=tar", "-o", tar.toAbsolutePath().toString(), tree),
        "git couldn't copy the working tree");
  }

  /// Whether the working tree is the commit `base`'s, file for file: a task that changed nothing
  /// can't have broken a test.
  boolean untouchedSince(String base) {
    return run(List.of("rev-parse", base + "^{tree}"))
        .map(String::strip)
        .filter(tree()::equals)
        .isPresent();
  }

  /// A file as it was at a commit, by its path from this directory: none if it wasn't there, or
  /// this directory isn't.
  Optional<String> at(String commit, Path file) {
    return run(List.of("show", commit + ":./" + file.toString().replace('\\', '/')));
  }

  /// The diff of everything under this directory, from a commit to the working tree: no context,
  /// and empty if git can't make it.
  String diff(String commit) {
    return run(List.of(
            "diff",
            "--unified=0",
            "--no-color",
            "--no-ext-diff",
            "--no-renames",
            commit,
            "--",
            "."))
        .orElse("");
  }

  /// The lines changed since `since`, or since the repository's default branch for `""`.
  ChangedLines changedSince(String since) {
    committed(Unavailable.SINCE);
    var root = toplevel();
    var reference = since.isEmpty() ? defaultBranch() : since;
    var base =
        output(List.of("merge-base", reference, "HEAD"), "git knows no commit " + reference)
            .strip();
    var lines = new HashMap<Path, Set<Integer>>();
    diff(root, base, lines);
    untracked(root, lines);
    return new ChangedLines(reference, lines);
  }

  /// Each source file's added lines in the diff from `base` to the working tree.
  private void diff(Path root, String base, Map<Path, Set<Integer>> lines) {
    var args = new ArrayList<>(DIFF);
    args.add(base);
    args.add("--");
    args.addAll(SOURCES);
    var diff = output(args, "git couldn't diff");
    Set<Integer> changed = new TreeSet<>(); // the current file's, until a file starts
    for (String line : diff.lines().toList()) {
      if (line.startsWith("+++ ")) {
        var name = line.substring(4);
        changed = new TreeSet<>();
        if (!name.equals("/dev/null")) {
          lines.put(root.resolve(name.substring(2)).normalize(), changed);
        }
      } else {
        added(line, changed);
      }
    }
    lines.values().removeIf(Set::isEmpty);
  }

  /// The lines a hunk header says it added: `@@ -12,3 +14,5 @@` adds 14 to 18.
  private static void added(String line, Set<Integer> changed) {
    var hunk = HUNK.matcher(line);
    if (hunk.find()) {
      int start = Integer.parseInt(hunk.group("start"));
      int count = hunk.group("count") == null ? 1 : Integer.parseInt(hunk.group("count"));
      for (int number = start; number < start + count; number++) {
        changed.add(number);
      }
    }
  }

  /// New source files git doesn't track yet: every line of them is the change.
  private void untracked(Path root, Map<Path, Set<Integer>> lines) {
    var args =
        new ArrayList<>(List.of("ls-files", "--others", "--exclude-standard", "--full-name"));
    args.add("--");
    args.addAll(SOURCES);
    for (String name :
        output(args, "git couldn't list new files")
            .lines()
            .filter(name -> !name.isBlank())
            .toList()) {
      var file = root.resolve(name).normalize();
      try {
        var count = Files.readAllLines(file, StandardCharsets.UTF_8).size();
        var changed = new TreeSet<Integer>();
        for (int number = 1; number <= count; number++) {
          changed.add(number);
        }
        lines.put(file, changed);
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }
  }

  /// `origin/HEAD`, as the remote names its default branch, else `main`, else `master`.
  private String defaultBranch() {
    for (String candidate : List.of("origin/HEAD", "main", "master")) {
      if (succeeds(List.of("rev-parse", "--verify", "--quiet", candidate))) {
        return candidate;
      }
    }
    throw new Main.ConfigException(
        "git",
        "--since without a commit means the default branch, and this repository has no origin/HEAD,"
            + " main or master: name one, as --since=develop");
  }

  /// The remote's default branch, as git names it: the branch `origin/HEAD` points to,
  /// `origin/main` say; else `origin/main`, else `origin/master`, whichever git knows. None when it
  /// knows none. An `origin/HEAD` that is a plain commit points to no branch, so it falls back too:
  /// `rev-parse --abbrev-ref` would call it `origin`.
  Optional<String> remoteDefault() {
    var pointed =
        run(List.of("symbolic-ref", "--quiet", "--short", "refs/remotes/origin/HEAD"))
            .map(String::strip)
            .filter(name -> !name.isEmpty());
    if (pointed.isPresent()) {
      return pointed;
    }
    return java.util.stream.Stream.of("origin/main", "origin/master")
        .filter(candidate -> succeeds(List.of("rev-parse", "--verify", "--quiet", candidate)))
        .findFirst();
  }

  /// Whether `HEAD` has commits since its merge-base with `base`: a branch with work of its own.
  /// None when git can't say.
  Optional<Boolean> aheadOf(String base) {
    var head = run(List.of("rev-parse", "--verify", "--quiet", "HEAD")).map(String::strip);
    var mergeBase = run(List.of("merge-base", base, "HEAD")).map(String::strip);
    if (head.isEmpty() || mergeBase.isEmpty()) {
      return Optional.empty();
    }
    return Optional.of(!head.get().equals(mergeBase.get()));
  }

  private boolean succeeds(List<String> args) {
    return run(args).isPresent();
  }

  private String output(List<String> args, String failure) {
    return run(args)
        .orElseThrow(() -> new Main.ConfigException("git", failure + " (in " + directory + ")"));
  }

  /// What git printed, or none if it failed (or isn't there).
  private Optional<String> run(List<String> args) {
    return run(args, Map.of());
  }

  private Optional<String> run(List<String> args, Map<String, String> environment) {
    var command = new ArrayList<>(List.of(git, "-C", directory.toString()));
    command.addAll(args);
    try {
      var builder = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD);
      builder.environment().putAll(environment);
      var process = builder.start();
      var out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
      return process.waitFor() == 0 ? Optional.of(out) : Optional.empty();
    } catch (IOException e) {
      return Optional.empty();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return Optional.empty();
    }
  }
}
