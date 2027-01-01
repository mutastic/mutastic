package io.mutastic.cli;

import io.mutastic.output.Correction;
import io.mutastic.report.Here;
import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/// `mutastic init --agents [DIR]`: notes for a coding agent's always-loaded instructions (decision
/// 76). AGENTS.md is read by most agents, CLAUDE.md by Claude Code. The binary writes the text, so
/// it matches its version: an agent told only that mutastic exists finds `--since` and `next` in
/// the help and doesn't use them.
final class InitCommand {
  private InitCommand() {}

  /// The notes, `VERSION` the mutastic writing them. Their first line names it, so a later run
  /// tells a stale copy; their last ends the block a later `--write` replaces.
  static final String NOTES =
      """
      <!-- mutastic VERSION agent notes: regenerate with `mutastic init --agents` -->
      ## Mutation testing with mutastic
      mutastic makes small changes to the code (mutants) and reports each one no test
      notices: a missed mutant, named by an id.
      - While changing code: `mutastic run --since=HEAD --format=agent` checks only the
        lines you changed (uncommitted and new files included). After committing, use the
        commit you started from; on a branch, `--since=origin/main` checks the whole branch.
      - A full `mutastic run` can take a long time on a large project; use it when asked.
      - To close a miss: add or change a test (not production code; never delete,
        disable or loosen a test), then `mutastic verify <id> .` until it passes.
      - To understand one: `mutastic explain <id> .`
      - To improve existing tests: `mutastic next --format=agent`, close that one,
        then run `next` again until it says nothing is left.
      - If a mutant can't be caught: `mutastic ignore <id> --propose --as=equivalent
        --reason="Differs only when … That can't happen because …" .`; a person accepts it.
      - CI: `mutastic baseline .` records today's misses; `mutastic run --fail-on-new`
        then fails only on new ones.
      - Reference: `mutastic <command> --help`, https://docs.mutastic.io/llms.txt
      <!-- end of mutastic agent notes -->
      """;

  /// The file most agents read, in DIR, unless `--write=FILE` names another.
  static final String AGENTS = "AGENTS.md";

  /// Claude Code's, which reads AGENTS.md only through a line `@AGENTS.md`.
  static final String CLAUDE = "CLAUDE.md";

  /// A block of notes: from its first line, which names the version that wrote it, to its last.
  private static final Pattern BLOCK =
      Pattern.compile(
          "(?m)^<!-- mutastic (?<version>\\S+)[^\\n]*? agent notes[^\\n]*\\n(?:[^\\n]*\\n)*?"
              + "<!-- end of mutastic agent notes -->[ \\t]*(?:\\r?\\n|\\z)");

  /// A notes block's first line, whatever follows it.
  private static final Pattern FIRST_LINE =
      Pattern.compile("(?m)^<!-- mutastic [^\\n]* agent notes");

  /// Claude Code's line that reads AGENTS.md.
  private static final Pattern READS_AGENTS = Pattern.compile("(?m)^[ \\t]*@AGENTS\\.md[ \\t]*$");

  /// The notes for `version`.
  static String notes(String version) {
    return NOTES.replace("VERSION", version);
  }

  /// Prints the notes, or with `--write` writes them, as `args` (the command line, `init` first)
  /// ask, for the directory `command` names.
  static int run(Main.Command command, List<String> args, PrintStream out, PrintStream err) {
    var asked = Asked.of(command, args);
    var notes = notes(Main.version());
    var file = asked.file();
    if (asked.write().isEmpty()) {
      out.print(notes);
      err.print(howToWrite(asked, read(file), notes));
      return Main.PASSED;
    }
    out.print(written(file, notes) + "\n");
    if (file.getFileName().toString().equals(AGENTS)) {
      claudeReadsItsOwn(file.resolveSibling(CLAUDE)).ifPresent(err::println);
    }
    return Main.PASSED;
  }

  /// What `init` was asked: `--agents`, which it needs, and `--write`, with its file if one is
  /// named; for the directory as typed.
  ///
  /// @param write empty without `--write`, `""` for DIR's AGENTS.md, else the file named
  record Asked(Path directory, Optional<String> write) {
    static Asked of(Main.Command command, List<String> args) {
      var given = BuildArgs.own(args);
      if (!given.contains("--agents")) {
        throw new Main.UsageException(
            "init needs --agents, the notes for a coding agent's instructions:\n"
                + "  mutastic init --agents");
      }
      if (!command.module().equals(":")) {
        throw new Main.UsageException(
            "extra-words",
            "init doesn't take %s: mutastic %s"
                .formatted(command.module(), Main.Subcommand.INIT.synopsis));
      }
      if (!Files.isDirectory(command.directory())) {
        throw new Main.UsageException(
            "there's no directory %s for the notes".formatted(command.directory()));
      }
      var write =
          given.stream()
              .filter(arg -> arg.equals("--write") || arg.startsWith("--write="))
              .reduce((first, last) -> last)
              .map(arg -> arg.equals("--write") ? "" : arg.substring("--write=".length()));
      return new Asked(command.directory(), write);
    }

    /// The file the notes go in: DIR's AGENTS.md, or the one `--write=FILE` names, in DIR.
    Path file() {
      return directory.resolve(write.filter(named -> !named.isEmpty()).orElse(AGENTS));
    }
  }

  /// What a run without `--write` says on stderr: whether the file has the notes, an older
  /// version's, or none, and the command that writes them.
  private static String howToWrite(Asked asked, String text, String notes) {
    var shown = Here.shown(asked.file());
    var command = "mutastic init --agents --write" + directoryAsTyped(asked.directory());
    var block = BLOCK.matcher(text);
    if (!block.find()) {
      return "To add them to %s: %s\n".formatted(shown, command);
    }
    if (block.group().equals(notes)) {
      return "%s has these notes already\n".formatted(shown);
    }
    return "%s has mutastic %s's agent notes. To replace them: %s\n"
        .formatted(shown, block.group("version"), command);
  }

  /// ` samples/pricing`, quoted for a shell where it needs it; nothing for the directory here.
  private static String directoryAsTyped(Path directory) {
    var typed = Main.typed(directory.toAbsolutePath().normalize());
    return typed.isEmpty() ? "" : " " + Correction.quoted(typed);
  }

  /// The notes in a file: the version that wrote them, and the line they start on.
  record Block(String version, int line) {}

  /// The notes in `file`, if it has any.
  static Optional<Block> blockIn(Path file) {
    var text = read(file);
    var block = BLOCK.matcher(text);
    return block.find()
        ? Optional.of(
            new Block(
                block.group("version"),
                1
                    + (int)
                        text.substring(0, block.start())
                            .chars()
                            .filter(each -> each == '\n')
                            .count()))
        : Optional.empty();
  }

  /// Writes the notes into `file`, in place of a block there, else at its end after a blank line,
  /// or as the file; and says which it did.
  private static String written(Path file, String notes) {
    var text = read(file);
    var shown = Here.shown(file);
    var block = BLOCK.matcher(text);
    if (block.find()) {
      if (block.group().equals(notes)) {
        return "mutastic: %s has these notes already".formatted(shown);
      }
      write(file, text.substring(0, block.start()) + notes + text.substring(block.end()));
      return "mutastic: replaced %s's agent notes in %s with %s's"
          .formatted(block.group("version"), shown, Main.version());
    }
    write(file, text.isEmpty() ? notes : text + (text.endsWith("\n") ? "\n" : "\n\n") + notes);
    return "mutastic: wrote mutastic %s's agent notes to %s".formatted(Main.version(), shown);
  }

  /// What to tell a person whose CLAUDE.md has neither the notes nor `@AGENTS.md`: Claude Code
  /// reads only that file, so notes in AGENTS.md would go unread.
  static Optional<String> claudeReadsItsOwn(Path claude) {
    if (!Files.isRegularFile(claude)) {
      return Optional.empty();
    }
    var text = read(claude);
    if (FIRST_LINE.matcher(text).find() || READS_AGENTS.matcher(text).find()) {
      return Optional.empty();
    }
    return Optional.of(
        "Claude Code reads CLAUDE.md: add a line @AGENTS.md to it, or run mutastic init --agents"
            + " --write=CLAUDE.md");
  }

  /// The file's text, or nothing when it isn't there.
  private static String read(Path file) {
    try {
      return Files.isRegularFile(file) ? Files.readString(file, StandardCharsets.UTF_8) : "";
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static void write(Path file, String text) {
    try {
      Files.writeString(file, text, StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
