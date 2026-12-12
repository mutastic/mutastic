package io.mutastic.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;

/// Paths are shown from where the person is, here the tests' directory.
class BuildErrorsTest {
  private static final String HERE = Path.of("").toAbsolutePath().normalize().toString();

  /// javac's error, said again under Gradle's "What went wrong", is quoted once, from the person's
  /// directory; Gradle's advice about itself is left out.
  @Test
  void aCompilerErrorIsQuotedOnceWithoutGradlesAdvice() {
    var log =
        """
        HERE/src/main/java/a/Pricing.java:18: error: ';' expected
              return total / 10
                               ^
        1 error

        FAILURE: Build failed with an exception.

        * What went wrong:
        Execution failed for task ':compileJava'.
        > Compilation failed; see the compiler output below.
          HERE/src/main/java/a/Pricing.java:18: error: ';' expected
                return total / 10
                                 ^
          1 error

        * Try:
        > Run with --scan to generate a Build Scan (powered by Develocity).
        """
            .replace("HERE", HERE)
            .lines()
            .toList();
    var build =
        new BuildErrors.Build(
            "Gradle", "pricing", Path.of(HERE, "build/mutastic/gradle.log"), "./gradlew x");

    assertThat(BuildErrors.failed(build, log))
        .isEqualTo(
            """
            pricing doesn't build, before any mutant is in it.
            The error is in src/main/java/a/Pricing.java, line 18: ';' expected.
            Gradle's output is in build/mutastic/gradle.log. To see it in full:
              ./gradlew x\
            """);
  }

  /// javac says what it can't find a line or two after the error: a test pasted into a class that
  /// doesn't import `@Test` names it.
  @Test
  void aMissingSymbolIsNamed() {
    var javac =
        """
        HERE/src/test/java/a/CalculatorTest.java:57: error: cannot find symbol
          @Test
           ^
          symbol:   class Test
          location: class CalculatorTest
        HERE/src/test/java/a/CalculatorTest.java:59: error: cannot find symbol
            assertFalse(new Calculator().isEven(1));
            ^
          symbol:   method assertFalse(boolean)
          location: class CalculatorTest
        HERE/src/test/java/a/CalculatorTest.java:61: error: ';' expected
          symbol:   not this one's
        """
            .replace("HERE", HERE)
            .lines()
            .toList();
    var maven =
        List.of(
            "[ERROR] " + HERE + "/src/test/java/a/CalculatorTest.java:[57,4] cannot find symbol",
            "[ERROR]   symbol:   class Test",
            "[ERROR]   location: class a.CalculatorTest");

    assertThat(BuildErrors.compilerErrors(javac, Path.of(HERE)))
        .containsExactly(
            "src/test/java/a/CalculatorTest.java, line 57: cannot find symbol: class Test",
            "src/test/java/a/CalculatorTest.java, line 59: cannot find symbol: method"
                + " assertFalse(boolean)",
            "src/test/java/a/CalculatorTest.java, line 61: ';' expected");
    assertThat(BuildErrors.compilerErrors(maven, Path.of(HERE)))
        .containsExactly(
            "src/test/java/a/CalculatorTest.java, line 57: cannot find symbol: class Test");
  }

  @Test
  void kotlinAndMavensErrorsAreQuotedAtTheirLine() {
    var kotlin =
        List.of("e: file://" + HERE + "/src/main/kotlin/A.kt:3:5 Unresolved reference 'x'.");
    var maven =
        List.of(
            "[ERROR] COMPILATION ERROR : ",
            "[ERROR] " + HERE + "/core/src/main/java/a/Fees.java:[7,20] ';' expected",
            "[ERROR] " + HERE + "/core/src/main/java/a/Fees.java:[9,4] ';' expected",
            "[ERROR] " + HERE + "/core/src/main/java/a/Fees.java:[11,4] ';' expected",
            "[ERROR] " + HERE + "/core/src/main/java/a/Fees.java:[12,4] ';' expected");
    var build = new BuildErrors.Build("Maven", "m/core", Path.of(HERE, "m.log"), "mvn x");

    assertThat(BuildErrors.compilerErrors(kotlin, Path.of(HERE)))
        .containsExactly("src/main/kotlin/A.kt, line 3: Unresolved reference 'x'.");
    assertThat(BuildErrors.failed(build, maven))
        .startsWith(
            """
            m/core doesn't build, before any mutant is in it. Its first 3 errors, of 4:
              core/src/main/java/a/Fees.java, line 7: ';' expected
            """)
        .contains("  core/src/main/java/a/Fees.java, line 11: ';' expected\n")
        .doesNotContain("line 12");
  }

  /// With no compiler error, what the tool says went wrong: Gradle's section, Maven's errors
  /// without its advice, or the end of what a wrapper said before any build began.
  @Test
  void otherwiseWhatWentWrongIsQuoted() {
    var gradle =
        List.of(
            "FAILURE: Build failed with an exception.",
            "* What went wrong:",
            "Could not resolve all files for configuration ':compileClasspath'.",
            "* Try:",
            "> Run with --stacktrace option to get the stack trace.");
    var maven =
        List.of(
            "[ERROR] Failed to execute goal on project core: Could not resolve dependencies",
            "[ERROR] ",
            "[ERROR] To see the full stack trace of the errors, re-run Maven with the -e switch.",
            "[ERROR] -> [Help 1]");

    assertThat(BuildErrors.whatWentWrong(gradle))
        .hasValue("  Could not resolve all files for configuration ':compileClasspath'.");
    assertThat(BuildErrors.whatWentWrong(maven))
        .hasValue("  Failed to execute goal on project core: Could not resolve dependencies");
    assertThat(BuildErrors.whatWentWrong(List.of("Exception: x.lck (Operation not permitted)")))
        .hasValue("  Exception: x.lck (Operation not permitted)");
  }

  @Test
  void theCommandIsTypedFromWhereThePersonIs() {
    assertThat(BuildErrors.command(HERE + "/gradlew", Path.of(HERE), "-p", List.of("testClasses")))
        .isEqualTo("./gradlew testClasses");
    assertThat(
            BuildErrors.command(
                HERE + "/a/gradlew", Path.of(HERE, "a"), "-p", List.of("testClasses")))
        .isEqualTo("a/gradlew -p a testClasses");
    assertThat(BuildErrors.command("mvn", Path.of(HERE, "m"), "-f", List.of("test")))
        .isEqualTo("mvn -f m test");
    assertThat(
            BuildErrors.command(
                List.of("sh", HERE + "/gradlew"), Path.of(HERE), "-p", List.of("testClasses")))
        .isEqualTo("sh ./gradlew testClasses");
  }

  /// A path with a space, a quote or anything else a shell reads is typed in quotes, so a shell
  /// reads it as one word and expands nothing in it; for cmd, a `.bat` or `.cmd` in double quotes.
  @Test
  void aPathAShellWouldSplitIsQuoted() {
    assertThat(BuildErrors.typed("./gradlew")).isEqualTo("./gradlew");
    assertThat(BuildErrors.typed("/work/app/gradlew")).isEqualTo("/work/app/gradlew");
    assertThat(BuildErrors.typed("/Users/me/My Projects/gradlew"))
        .isEqualTo(
            Wrappers.WINDOWS
                ? "\"/Users/me/My Projects/gradlew\""
                : "'/Users/me/My Projects/gradlew'");
    assertThat(BuildErrors.typed("C:\\My Projects\\gradlew.bat"))
        .isEqualTo("\"C:\\My Projects\\gradlew.bat\"");
    assertThat(BuildErrors.typed("C:\\Users\\RUNNER~1\\app\\mvnw.cmd"))
        .isEqualTo("C:\\Users\\RUNNER~1\\app\\mvnw.cmd");
    if (!Wrappers.WINDOWS) {
      assertThat(BuildErrors.typed("/w/it's $HOME/gradlew"))
          .isEqualTo("'/w/it'\\''s $HOME/gradlew'");
    }
  }

  @Test
  @DisabledOnOs(value = OS.WINDOWS, disabledReason = "paths from a drive's root")
  void aCommandInADirectoryWithASpaceQuotesItsPaths() {
    assertThat(
            BuildErrors.command(
                List.of("sh", "/My Projects/gradlew"),
                Path.of("/My Projects/app"),
                "-p",
                List.of("testClasses")))
        .isEqualTo("sh '/My Projects/gradlew' -p '/My Projects/app' testClasses");
  }

  /// What likely made the build fail comes after what went wrong, before where its output is.
  @Test
  void whatLikelyMadeItFailIsSaidBeforeTheLog() {
    var build = new BuildErrors.Build("Gradle", "shop", Path.of("w/gradle.log"), "gradle build");

    assertThat(
            BuildErrors.failed(
                build,
                List.of("* What went wrong:", "Could not find method x()", "", "* Try:"),
                java.util.Optional.of("It ran with Gradle 8.2.1 from the PATH.")))
        .contains("Could not find method x()")
        .contains("x()\nIt ran with Gradle 8.2.1 from the PATH.\nGradle's output is in ")
        .endsWith("To see it in full:\n  gradle build");
    assertThat(
            BuildErrors.failed(
                build,
                List.of("/abs/Pricing.java:18: error: ';' expected"),
                java.util.Optional.of("It ran with Gradle 8.2.1 from the PATH.")))
        .doesNotContain("It ran with");
  }

  /// javac refusing a Java it no longer compiles is the JDK's doing, not the build tool's:
  /// joda-time, written for Java 5, run with the Maven on the PATH, was blamed on that Maven.
  @Test
  void aJavaTheJdkNoLongerCompilesBlamesTheJdk() {
    var log =
        List.of(
            "[ERROR] COMPILATION ERROR : ",
            "[ERROR] Source option 5 is no longer supported. Use 8 or later.",
            "[ERROR] Target option 5 is no longer supported. Use 8 or later.");

    assertThat(BuildErrors.retiredJava("Maven", log))
        .hasValue(
            "The build compiles for Java 5, which its JDK's javac no longer compiles: it's the JDK,"
                + " not Maven. Raise the build's source and target, or its release, to 8 or later,"
                + " as javac says.");
    assertThat(BuildErrors.retiredJava("Gradle", List.of("error: release version 6 not supported")))
        .hasValue(
            "The build compiles for Java 6, which its JDK's javac no longer compiles: it's the JDK,"
                + " not Gradle. Raise the build's source and target, or its release, to one it"
                + " compiles.");
    assertThat(BuildErrors.retiredJava("Maven", List.of("[ERROR] cannot find symbol"))).isEmpty();
  }

  /// A JDK the toolchain asks for that the tool found none of: which, what to do, the run again
  /// with the argument that says where one is, after any typed after `--`, and how to give it to
  /// every run.
  @Test
  void aMissingToolchainIsSaidWithTheRunThatTellsTheToolWhereOneIs() {
    var log = Path.of(HERE, "build/mutastic/gradle.log");
    var jdk = new BuildErrors.Toolchain("21", java.util.Optional.empty());
    var typed = BuildArguments.typed(List.of("--offline"));
    var run = BuildErrors.run("app", ":core", typed, "-Dpaths=<path/to/jdk-21>");

    assertThat(run).isEqualTo("mutastic run app :core -- --offline -Dpaths=<path/to/jdk-21>");
    assertThat(BuildErrors.run("", ":", BuildArguments.NONE, "-Dx"))
        .isEqualTo("mutastic run -- -Dx");
    assertThat(
            BuildErrors.noToolchain(
                new BuildErrors.Missing(
                    "Gradle", jdk, "", "Install one, or tell Gradle where it is:"),
                run,
                typed,
                log))
        .isEqualTo(
            """
            the build needs JDK 21 for its toolchain, and Gradle found none.
            Install one, or tell Gradle where it is:
              mutastic run app :core -- --offline -Dpaths=<path/to/jdk-21>
            For every run, add it to build: args: in mutastic.yaml, or to MUTASTIC_BUILD_ARGS.\
             Gradle's output is in build/mutastic/gradle.log.\
            """);
  }

  /// Arguments from the variable or the file are replaced by any after `--`, so the message says to
  /// add it there.
  @Test
  void aRunWhoseArgumentsCameFromTheVariableIsToldToAddItThere() {
    var jdk = new BuildErrors.Toolchain("[17,)", java.util.Optional.of("temurin"));

    assertThat(jdk.named()).isEqualTo("a JDK of version [17,) (temurin)");
    assertThat(
            BuildErrors.noToolchain(
                new BuildErrors.Missing("Maven", jdk, " in ~/.m2/toolchains.xml", "Add it:"),
                "mutastic run -- -t <file>",
                BuildArguments.quiet(List.of("-Pci")),
                Path.of(HERE, "target/mutastic/maven.log")))
        .startsWith(
            "the build needs a JDK of version [17,) (temurin) for its toolchain, and Maven found"
                + " none in ~/.m2/toolchains.xml.\n")
        .contains(
            "\nAfter --, it replaces the arguments in MUTASTIC_BUILD_ARGS or mutastic.yaml: add it"
                + " there instead. Maven's output is in target/mutastic/maven.log.");
  }
}
