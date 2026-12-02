package io.mutastic.cli;

import static io.mutastic.cli.Samples.mutastic;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// Where git can't say where a change starts, for `--since` or the gate: the message tells git
/// missing apart from a directory outside a repository and a repository with no commit, says what
/// to do about each, and ends in the command that runs without git.
class GitTest {
  private static final Path SAMPLE = Path.of(System.getProperty("mutastic.samples"), "pricing");

  @TempDir Path work;

  @Test
  void gitThatIsntInstalledIsSaidSo() {
    assertThatThrownBy(() -> new Git(work, work.resolve("no-git").toString()).head())
        .isInstanceOf(Git.Unavailable.class)
        .hasMessage(
            "the gate starts a task from a git commit, and git isn't installed. To install it:"
                + " https://git-scm.com/downloads");
  }

  @Test
  void aRepositoryWithNoCommitIsToldToMakeTheFirst() throws Exception {
    git("init", "-q");

    assertThatThrownBy(() -> new Git(work).changedSince("main"))
        .isInstanceOf(Git.Unavailable.class)
        .hasMessage(
            """
            --since asks git what changed, and the git repository %1$s is in has no commit yet. \
            To make the first:
              cd %1$s && git add -A && git commit -m start"""
                .formatted(work));
  }

  @Test
  void theGateOutsideGitOffersARunInstead() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("pricing"));

    var open = mutastic("gate", "open", project.toString());

    assertThat(open.exit()).isEqualTo(Main.USAGE);
    assertThat(open.err())
        .endsWith(
            """
            mutastic: the gate starts a task from a git commit, and %1$s isn't in a git \
            repository. To make it one, with its files as the first commit:
              cd %1$s && git init && git add -A && git commit -m start
            Or to test all the code without the gate:
              mutastic run %1$s
            """
                .formatted(project));
  }

  @Test
  void theCommandOfferedLeavesOutOnlySince() throws Exception {
    var project = Samples.copy(SAMPLE, work.resolve("pricing"));

    var run = mutastic("run", project.toString(), "--since", "--threshold=70");

    assertThat(run.err())
        .endsWith(
            "Or to test all the code without --since:\n  mutastic run %s --threshold=70\n"
                .formatted(project));
  }

  private void git(String... args) throws Exception {
    var command = new java.util.ArrayList<>(List.of("git", "-C", work.toString()));
    command.addAll(List.of(args));
    assertThat(new ProcessBuilder(command).inheritIO().start().waitFor()).isZero();
  }
}
