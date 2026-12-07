package io.mutastic.engine;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/// The files in the tests' working directory, before the coverage pass, to tell which the tests
/// made, changed or deleted there (decision 37). Every worker starts in that one directory, so a
/// file the tests keep there by a relative path, as persistasaurus keeps its SQLite execution log,
/// is one workers side by side delete or rewrite under each other: a test that fails for that would
/// read as a catch no test made. Such a run's mutants run on one worker.
///
/// mutastic's own work directory is left out, as are version control's, and the files the run's own
/// output goes to: `mutastic run > out.jsonl` grows that file all through the pass. A directory of
/// more than [#MOST] files isn't listed: nothing is said of it.
final class WorkingFiles {
  /// The most files listed: past it, the directory isn't compared.
  static final int MOST = 50_000;

  /// Directories never listed: version control's; the build tools' own, which their daemons may
  /// still be writing to as the pass runs (Gradle's `.gradle`, Kotlin's `.kotlin`); and the
  /// packages a JavaScript build fetches.
  private static final Set<String> LEFT_OUT =
      Set.of(".git", ".hg", ".svn", ".gradle", ".kotlin", ".mvn", "node_modules");

  /// Where this process's stdout and stderr can be read as the files they're open on, on Linux and
  /// macOS; Windows has no such path, and leaves nothing out.
  private static final List<String> OWN_STREAMS = List.of("/dev/stdout", "/dev/stderr");

  /// An output known only by its inode. On macOS `/dev/stdout` reads as the file it's open on with
  /// that file's inode but the device of `/dev` itself, so its key matches no file's
  /// (mutastic#439); the inode alone still tells the file among the working directory's, short of
  /// another device mounted inside it.
  record Inode(long number) {}

  /// When a file was last changed, and its size: either differs once it's rewritten.
  private record Stamp(long size, java.nio.file.attribute.FileTime modified) {}

  private final Path directory;
  private final List<Path> own;

  /// The files the run's own output goes to, by their [BasicFileAttributes#fileKey()]: a device and
  /// an inode, whatever path names them; or by their [Inode] alone, where the stream's path doesn't
  /// give the file's device.
  private final Set<Object> outputs;

  /// Whether an output is known only by its inode: then each file's inode is read to compare.
  private final boolean byInode;

  private final Optional<Map<String, Stamp>> before;

  private WorkingFiles(Path directory, List<Path> own, Set<Object> outputs) {
    this.directory = directory;
    this.own = own.stream().flatMap(each -> within(directory, each).stream()).toList();
    this.outputs = outputs;
    this.byInode = outputs.stream().anyMatch(Inode.class::isInstance);
    this.before = listed();
  }

  /// Where `own` is from `directory`, with links followed, as `/var` is `/private/var` on macOS:
  /// empty when it isn't inside it, as on another drive on Windows.
  private static Optional<Path> within(Path directory, Path own) {
    var from = real(directory);
    var to = real(own);
    return to.startsWith(from) ? Optional.of(from.relativize(to)) : Optional.empty();
  }

  private static Path real(Path path) {
    try {
      return path.toRealPath();
    } catch (IOException e) {
      return path.toAbsolutePath().normalize();
    }
  }

  /// The files in `directory` now, all but those in `own`, mutastic's work directory as it may be
  /// named.
  static WorkingFiles of(Path directory, List<Path> own) {
    return of(directory, own, ownOutputs());
  }

  /// As [#of(Path, List)], leaving out the files whose keys are `outputs` as the run's own output.
  static WorkingFiles of(Path directory, List<Path> own, Set<Object> outputs) {
    return new WorkingFiles(directory, own, outputs);
  }

  /// The keys of the files this process's stdout and stderr are open on, where they're files: none
  /// for a terminal or a pipe, or where the system can't say.
  static Set<Object> ownOutputs() {
    var keys = new HashSet<Object>();
    for (var stream : OWN_STREAMS) {
      try {
        var path = Path.of(stream);
        var attributes = Files.readAttributes(path, BasicFileAttributes.class);
        var key = attributes.fileKey();
        if (attributes.isRegularFile() && key != null) {
          keys.add(keyOf(path, key));
        }
      } catch (IOException | InvalidPathException | UnsupportedOperationException e) {
        // No such path here, as on Windows: nothing to leave out.
      }
    }
    return Set.copyOf(keys);
  }

  /// How `stream`, whose key is `key`, is known among the files: by `key`, unless it says the
  /// device of the directory it's in, `/dev`, rather than the file's, as on macOS, and then by its
  /// [Inode].
  private static Object keyOf(Path stream, Object key) throws IOException {
    var parent = stream.getParent();
    if (parent == null || !device(stream).equals(device(parent))) {
      return key;
    }
    return new Inode(((Number) Files.getAttribute(stream, "unix:ino")).longValue());
  }

  private static Object device(Path path) throws IOException {
    return Files.getAttribute(path, "unix:dev");
  }

  /// Each file the tests made, changed or deleted since, by its path from the directory, in order.
  List<String> written() {
    var after = listed();
    if (before.isEmpty() || after.isEmpty()) {
      return List.of();
    }
    var then = before.get();
    var now = after.get();
    var written = new ArrayList<String>();
    now.forEach(
        (file, stamp) -> {
          if (!stamp.equals(then.get(file))) {
            written.add(file);
          }
        });
    then.keySet().stream().filter(file -> !now.containsKey(file)).forEach(written::add);
    return written.stream().sorted().toList();
  }

  /// A clean copy of the directory, made in `into` (decision 79): every file but those the tests
  /// made, changed or deleted since it was listed, mutastic's work directory, the directories never
  /// listed and the run's own output. The files it left out, by path from the directory, in order;
  /// empty, with nothing copied, when none changed or the directory had too many files to list.
  Optional<List<String>> copyCleanTo(Path into) {
    var changed = written();
    if (changed.isEmpty()) {
      return Optional.empty();
    }
    try {
      Files.walkFileTree(directory, new Copying(into, Set.copyOf(changed)));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return Optional.of(changed);
  }

  /// `tests write execution_log.db in the working directory, so mutants ran one at a time`, naming
  /// up to two files and how many more.
  static String note(List<String> written) {
    var named =
        switch (written.size()) {
          case 1 -> written.getFirst();
          case 2 -> written.get(0) + " and " + written.get(1);
          default ->
              "%s, %s and %d more".formatted(written.get(0), written.get(1), written.size() - 2);
        };
    return "tests write %s in the working directory, so mutants ran one at a time".formatted(named);
  }

  /// Every file in the directory, by its path from it with `/` between names, and its stamp: empty
  /// when there are more than [#MOST].
  private Optional<Map<String, Stamp>> listed() {
    var files = new TreeMap<String, Stamp>();
    try {
      Files.walkFileTree(directory, new Listing(files));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return files.size() > MOST ? Optional.empty() : Optional.of(files);
  }

  /// Whether `dir` is one the listing leaves out: mutastic's work directory, or one never listed.
  private boolean leftOut(Path dir) {
    var name = dir.getFileName();
    return !dir.equals(directory)
        && (own.contains(directory.relativize(dir))
            || (name != null && LEFT_OUT.contains(name.toString())));
  }

  /// Whether `file`, with `attributes`, is a file the run's own output goes to.
  private boolean isOutput(Path file, BasicFileAttributes attributes) {
    var key = attributes.fileKey();
    if (key == null) {
      return false;
    }
    return outputs.contains(key) || (byInode && outputs.contains(new Inode(inode(file))));
  }

  /// `file`'s inode, or -1 where the system can't say.
  private static long inode(Path file) {
    try {
      return ((Number) Files.getAttribute(file, "unix:ino", LinkOption.NOFOLLOW_LINKS)).longValue();
    } catch (IOException | UnsupportedOperationException | IllegalArgumentException e) {
      return -1;
    }
  }

  /// `file`'s path from the directory, with `/` between names.
  private String relative(Path file) {
    return directory.relativize(file).toString().replace('\\', '/');
  }

  /// The walk [#listed] makes, which stops once it has more than [#MOST] files.
  private final class Listing extends SimpleFileVisitor<Path> {
    private final Map<String, Stamp> files;

    Listing(Map<String, Stamp> files) {
      this.files = files;
    }

    @Override
    public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes) {
      return leftOut(dir) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
    }

    @Override
    public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
      if (isOutput(file, attributes)) {
        return FileVisitResult.CONTINUE;
      }
      files.put(relative(file), new Stamp(attributes.size(), attributes.lastModifiedTime()));
      return files.size() > MOST ? FileVisitResult.TERMINATE : FileVisitResult.CONTINUE;
    }

    @Override
    public FileVisitResult visitFileFailed(Path file, IOException e) {
      // A file deleted while the walk ran, or one it can't read: nothing to compare.
      return FileVisitResult.CONTINUE;
    }
  }

  /// The walk [#copyCleanTo] makes: each directory the listing reads and each file in it but those
  /// `changed`, copied into `into` as it is, a link as a link. A file that can't be copied is left
  /// out too: a test that needs it fails there, and so still fails on its own.
  private final class Copying extends SimpleFileVisitor<Path> {
    private final Path into;
    private final Set<String> changed;

    Copying(Path into, Set<String> changed) {
      this.into = into;
      this.changed = changed;
    }

    @Override
    public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes)
        throws IOException {
      if (leftOut(dir) || dir.equals(into)) {
        return FileVisitResult.SKIP_SUBTREE;
      }
      Files.createDirectories(into.resolve(directory.relativize(dir).toString()));
      return FileVisitResult.CONTINUE;
    }

    @Override
    public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
      var relative = relative(file);
      if (isOutput(file, attributes) || changed.contains(relative)) {
        return FileVisitResult.CONTINUE;
      }
      try {
        Files.copy(
            file,
            into.resolve(relative),
            java.nio.file.StandardCopyOption.COPY_ATTRIBUTES,
            java.nio.file.LinkOption.NOFOLLOW_LINKS);
      } catch (IOException e) {
        // left out, as the comment above says
      }
      return FileVisitResult.CONTINUE;
    }

    @Override
    public FileVisitResult visitFileFailed(Path file, IOException e) {
      return FileVisitResult.CONTINUE;
    }
  }
}
