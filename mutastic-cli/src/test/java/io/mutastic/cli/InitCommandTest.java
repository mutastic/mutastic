package io.mutastic.cli;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.output.Correction;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// `mutastic init --agents` (decision 76): the notes on stdout and nothing else, written only when
/// asked, in place of an older version's, and never twice.
class InitCommandTest {
  @TempDir Path project;

  private static final String NOTES = InitCommand.notes("dev");

  @Test
  void theNotesArePrintedAndHowToWriteThemSaid() {
    var said = init();

    assertThat(said.exit()).isEqualTo(Main.PASSED);
    assertThat(said.out()).isEqualTo(NOTES);
    assertThat(said.err())
        .isEqualTo(
            "To add them to %s: mutastic init --agents --write %s\n"
                .formatted(agents(), Correction.quoted(project.toString())));
    assertThat(agents()).doesNotExist();
  }

  @Test
  void theNotesStartWithTheirVersionAndEndTheBlock() {
    assertThat(NOTES)
        .startsWith(
            """
            <!-- mutastic dev agent notes: regenerate with `mutastic init --agents` -->
            ## Mutation testing with mutastic
            """)
        .endsWith(
            """
            - Reference: `mutastic <command> --help`, https://docs.mutastic.io/llms.txt
            <!-- end of mutastic agent notes -->
            """);
  }

  @Test
  void writeMakesTheFile() throws Exception {
    var said = init("--write");

    assertThat(said.out())
        .isEqualTo("mutastic: wrote mutastic dev's agent notes to %s\n".formatted(agents()));
    assertThat(said.err()).isEmpty();
    assertThat(agents()).hasContent(NOTES);
  }

  @Test
  void writeAddsThemAtTheEndAfterABlankLine() throws Exception {
    Files.writeString(agents(), "# Our project\nBuild with make.");

    init("--write");

    assertThat(agents()).hasContent("# Our project\nBuild with make.\n\n" + NOTES);
  }

  @Test
  void writeReplacesAnOlderVersionsNotes() throws Exception {
    Files.writeString(agents(), "# Ours\n\n" + InitCommand.notes("1.4.0") + "\n## After\n");

    var said = init("--write");

    assertThat(said.out())
        .isEqualTo("mutastic: replaced 1.4.0's agent notes in %s with dev's\n".formatted(agents()));
    assertThat(agents()).hasContent("# Ours\n\n" + NOTES + "\n## After\n");
  }

  @Test
  void notesThereAlreadyAreLeftAsTheyAre() throws Exception {
    init("--write");

    var again = init("--write");
    var printed = init();

    assertThat(again.out()).isEqualTo("mutastic: %s has these notes already\n".formatted(agents()));
    assertThat(printed.err()).isEqualTo("%s has these notes already\n".formatted(agents()));
    assertThat(agents()).hasContent(NOTES);
  }

  @Test
  void printingSaysAnOlderVersionsNotesAreThere() throws Exception {
    Files.writeString(agents(), InitCommand.notes("1.4.0"));

    assertThat(init().err())
        .isEqualTo(
            "%s has mutastic 1.4.0's agent notes. To replace them: mutastic init --agents --write %s\n"
                .formatted(agents(), Correction.quoted(project.toString())));
  }

  /// Claude Code reads CLAUDE.md, and AGENTS.md only through a line `@AGENTS.md`.
  @Test
  void aClaudeMdThatDoesntReadAgentsMdIsSaid() throws Exception {
    var claude = project.resolve("CLAUDE.md");
    Files.writeString(claude, "# Claude\nBe brief.\n");

    var unread = init("--write");
    Files.writeString(claude, "# Claude\n@AGENTS.md\n");
    var read = init("--write");

    assertThat(unread.err())
        .isEqualTo(
            "Claude Code reads CLAUDE.md: add a line @AGENTS.md to it, or run mutastic init"
                + " --agents --write=CLAUDE.md\n");
    assertThat(read.err()).isEmpty();
  }

  @Test
  void writeToANamedFile() throws Exception {
    var claude = project.resolve("CLAUDE.md");
    Files.writeString(claude, "# Claude\n");

    var said = init("--write=CLAUDE.md");

    assertThat(said.out())
        .isEqualTo("mutastic: wrote mutastic dev's agent notes to %s\n".formatted(claude));
    assertThat(said.err()).isEmpty();
    assertThat(claude).hasContent("# Claude\n\n" + NOTES);
    assertThat(agents()).doesNotExist();
  }

  @Test
  void initWithoutAgentsIsAUsageError() {
    var said = run("init", project.toString());

    assertThat(said.exit()).isEqualTo(Main.USAGE);
    assertThat(said.err()).contains("init needs --agents");
    assertThat(said.out()).isEmpty();
  }

  @Test
  void initTakesNoOtherCommandsOptions() {
    var said = run("init", "--agents", "--format=agent", project.toString());

    assertThat(said.exit()).isEqualTo(Main.USAGE);
    assertThat(said.err()).contains("init doesn't take --format");
  }

  private Path agents() {
    return project.resolve("AGENTS.md");
  }

  private Said init(String... more) {
    var args = new ArrayList<>(List.of("init", "--agents"));
    args.addAll(List.of(more));
    args.add(project.toString());
    return run(args.toArray(String[]::new));
  }

  private record Said(int exit, String out, String err) {}

  private static Said run(String... args) {
    var out = new ByteArrayOutputStream();
    var err = new ByteArrayOutputStream();
    int exit =
        Main.run(
            args,
            new PrintStream(out, true, StandardCharsets.UTF_8),
            new PrintStream(err, true, StandardCharsets.UTF_8),
            new Terminal(false, Map.of()));
    return new Said(
        exit, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
  }
}
