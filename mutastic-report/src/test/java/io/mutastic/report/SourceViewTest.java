package io.mutastic.report;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.BuiltIn;
import io.mutastic.api.Mutant;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SourceViewTest {
  @TempDir Path project;

  private SourceView sources;

  @BeforeEach
  void source() throws Exception {
    var file = project.resolve("src/main/java/com/example/Board.java");
    Files.createDirectories(file.getParent());
    Files.writeString(
        file,
        """
        package com.example;

        public class Board {
          public boolean legal(boolean over, int location) {
            return !over
                && location >= 0
                && location < 9
                && free(location);
          }

          public boolean between(int low, int value, int high) {
            return low < value
                && value < high;
          }

          public int next(int location) {
            int step = location < 4 ? 1 : 2;
            return location < 8 ? location + step : 0;
          }

          private boolean free(int location) {
            return true;
          }

          public boolean slice(int c0, int length) {
            if (c0 < 0 || length < 2) {
              return false;
            }
            return true;
          }
        }
        """);
    sources = new SourceView(project, List.of(project.resolve("src/main/java")));
  }

  /// A line of code kotlinc copied in is a line of the file it was copied from, not its class's.
  @Test
  void aMutantInCodeCopiedInIsOnTheFileItCameFrom() throws Exception {
    var helpers = project.resolve("src/main/java/probe/Helpers.kt");
    Files.createDirectories(helpers.getParent());
    Files.writeString(helpers, "package probe\n\ninline fun bump(x: Int) = x + 10\n");
    var copied =
        new Mutant(
                "probe/ProbeKt",
                "uses",
                "(I)I",
                0,
                3,
                BuiltIn.MATH,
                "IADD",
                "ISUB",
                Optional.empty())
            .at(3, Optional.of("probe/Helpers.kt"));
    var fromTheLibrary = copied.at(865, Optional.of("kotlin/collections/_Collections.kt"));

    assertThat(sources.file(copied)).isEqualTo("src/main/java/probe/Helpers.kt");
    assertThat(sources.line(copied)).contains("inline fun bump(x: Int) = x + 10");
    assertThat(sources.file(fromTheLibrary)).isEqualTo("kotlin/collections/_Collections.kt");
    assertThat(sources.line(fromTheLibrary)).isEmpty();
  }

  @Test
  void findsTheOperatorOnALaterLineOfTheStatement() {
    // javac gives the whole `return` line 5; the `<` is on line 7.
    var place = sources.place(boundary("legal", 5, "IF_ICMPGE", "IF_ICMPGT"));

    assertThat(place).isEqualTo(new SourceView.Place(7, 21, 22));
    assertThat(sources.line(boundary("legal", 5, "IF_ICMPGE", "IF_ICMPGT")))
        .contains("&& location < 9");
  }

  @Test
  void twoLikeOperatorsInTheStatementMeanTheWholeStatement() {
    var place = sources.place(boundary("between", 12, "IF_ICMPGE", "IF_ICMPGT"));

    assertThat(place)
        .isEqualTo(new SourceView.Place(12, 5, 23)); // `return low < value`, javac's line
  }

  @Test
  void neverLooksPastTheEndOfTheStatement() {
    // Line 17 ends its statement, so line 18's `<` isn't taken for it.
    assertThat(sources.place(boundary("next", 17, "IF_ICMPGE", "IF_ICMPGT")))
        .isEqualTo(new SourceView.Place(17, 25, 26));
  }

  @Test
  void readsEachJumpTheWayTheSourceHasIt() {
    // `c0 < 0 || …`: javac jumps into the body when the first test holds, so IFLT is `<` as
    // written. `length < 2`: the usual jump past it, IF_ICMPGE, inverted to `<`.
    var first =
        new Mutant(
            "com/example/Board",
            "slice",
            "(II)Z",
            0,
            26,
            BuiltIn.BOUNDARY,
            "IFLT",
            "IFLE",
            Optional.empty(),
            List.of(),
            List.of("c0", "0"));
    var second =
        new Mutant(
            "com/example/Board",
            "slice",
            "(II)Z",
            1,
            26,
            BuiltIn.BOUNDARY,
            "IF_ICMPGE",
            "IF_ICMPGT",
            Optional.empty(),
            List.of(),
            List.of("length", "2"));

    assertThat(sources.advice(first).change()).isEqualTo("`<` becomes `<=`");
    assertThat(sources.advice(second).change()).isEqualTo("`<` becomes `<=`");
    assertThat(sources.place(first))
        .isEqualTo(new SourceView.Place(26, 5, 32)); // `<` occurs twice: the statement
    // The operands say which `<` each is, so each line is rewritten where its own comparison is.
    assertThat(mutatedLine(first)).hasValue("if (c0 <= 0 || length < 2) {");
    assertThat(mutatedLine(second)).hasValue("if (c0 < 0 || length <= 2) {");
  }

  /// #468's repro: `++seen` keeps its new value with `dup_x1` before `irem`, so the jump into the
  /// body, `IFNE`, has no operands. It goes when the first test holds, and never jumping makes that
  /// test, not the condition, always false.
  @Test
  void aTestWhoseJumpHasNoOperandsIsNamedAndReadTheWayItGoes() throws Exception {
    var never = removed(sampler("if (++seen % 10 != 0 || kept >= 3) {"), "IFNE", "never jump");
    var always = removed(sampler("if (++seen % 10 != 0 || kept >= 3) {"), "IFNE", "always jump");

    assertThat(sources.advice(never).change()).isEqualTo("`++seen % 10 != 0` is always false");
    assertThat(sources.advice(never).headline())
        .isEqualTo("no test needs `++seen % 10 != 0` to be true in `offer()`");
    assertThat(sources.advice(always).change()).isEqualTo("`++seen % 10 != 0` is always true");
    assertThat(sources.place(never)).isEqualTo(new SourceView.Place(8, 21, 23)); // the `!=`
    // Written in, the test would lose its `++`, which the mutant still makes.
    assertThat(mutatedLine(never)).isEmpty();
  }

  /// `IFNE` holds for a `!=` and `IFEQ` for an `==`, wherever the test is: last in an `||`, in an
  /// `&&`, beside a test against `null`, which is a jump of its own.
  @Test
  void aJumpWithNoOperandsGoesTheWayItsOwnTestDoes() throws Exception {
    assertThat(neverJumps("if (kept >= 3 || ++seen % 10 != 0) {", "IFEQ"))
        .isEqualTo("`++seen % 10 != 0` is always true");
    assertThat(neverJumps("if (++seen % 10 == 0 || kept >= 3) {", "IFEQ"))
        .isEqualTo("`++seen % 10 == 0` is always false");
    assertThat(neverJumps("if (++seen % 10 != 0 && kept < 3) {", "IFEQ"))
        .isEqualTo("`++seen % 10 != 0` is always true");
    assertThat(neverJumps("if (kept < 3 && ++seen % 10 == 0) {", "IFNE"))
        .isEqualTo("`++seen % 10 == 0` is always true");
    assertThat(neverJumps("if (++seen % 10 != 0 || name == null) {", "IFNE"))
        .isEqualTo("`++seen % 10 != 0` is always false");
  }

  /// The first test of an `||` jumps into the body as written, though the other test has the
  /// opposite operator: its own test, `kept > 0`, is in the statement and `kept <= 0` isn't (#470).
  @Test
  void eachTestIsReadByItselfNotByTheStatementsOperators() throws Exception {
    sampler("if (kept > 0 || seen <= 2) {");
    var never =
        new Mutant(
            "com/example/Sampler",
            "offer",
            "()Z",
            0,
            8,
            BuiltIn.REMOVE_CONDITIONAL,
            "IFGT",
            "never jump",
            Optional.empty(),
            List.of(),
            List.of("kept", "0"));

    assertThat(sources.advice(never).change()).isEqualTo("`kept > 0` is always false");
    assertThat(mutatedLine(never)).hasValue("if (false || seen <= 2) {");
  }

  /// `seen++;` on a line of its own leaves the jump its operands, read as before.
  @Test
  void aCountAddedToBeforeItsTestKeepsItsOperands() throws Exception {
    var mutant =
        new Mutant(
            "com/example/Sampler",
            "offer",
            "()Z",
            0,
            9,
            BuiltIn.REMOVE_CONDITIONAL,
            "IFNE",
            "never jump",
            Optional.empty(),
            List.of(),
            List.of("seen % 10", "0"));
    sampler("seen++;\n    if (seen % 10 != 0 || kept >= 3) {"); // the `if` on line 9

    assertThat(sources.advice(mutant).change()).isEqualTo("`seen % 10 != 0` is always false");
    assertThat(mutatedLine(mutant)).hasValue("if (false || kept >= 3) {");
  }

  /// Where the jump could be either of two tests, or a `boolean` tested on its own, the card can't
  /// say which way it goes, and doesn't.
  @Test
  void aJumpThatCouldBeMoreThanOneTestSaysNoWay() throws Exception {
    for (var condition :
        List.of(
            "if (++seen % 10 != 0 || ++kept % 3 == 0) {",
            "if (++seen % 10 != 0 || done) {", "if (++seen % 10 != 0 | kept >= 3) {")) {
      var advice = sources.advice(removed(sampler(condition), "IFNE", "never jump"));

      assertThat(advice.change())
          .as(condition)
          .isEqualTo("one check in the condition now always goes the same way");
      assertThat(advice.headline())
          .isEqualTo("no test needs that check to go the other way in `offer()`");
      assertThat(advice.toString()).doesNotContain("always true", "always false", "to be");
    }
  }

  private String neverJumps(String condition, String opcode) throws Exception {
    return sources.advice(removed(sampler(condition), opcode, "never jump")).change();
  }

  /// #468's `Sampler`, the statement given on line 8.
  private int sampler(String statement) throws Exception {
    Files.writeString(
        project.resolve("src/main/java/com/example/Sampler.java"),
        """
        package com.example;

        final class Sampler {
          private int seen;
          private int kept;

          boolean offer() {
            %s
              return false;
            }
            kept++;
            return true;
          }
        }
        """
            .formatted(statement));
    return 8;
  }

  private static Mutant removed(int line, String opcode, String replacement) {
    return new Mutant(
        "com/example/Sampler",
        "offer",
        "()Z",
        0,
        line,
        BuiltIn.REMOVE_CONDITIONAL,
        opcode,
        replacement,
        Optional.empty());
  }

  private static Mutant boundary(String method, int line, String original, String replacement) {
    return new Mutant(
        "com/example/Board",
        method,
        "(ZI)Z",
        0,
        line,
        BuiltIn.BOUNDARY,
        original,
        replacement,
        Optional.empty());
  }

  /// A file of its own, so each line's number is plain to see.
  private Mutant constantOn(String line, String label) throws Exception {
    var file = project.resolve("src/main/java/com/example/Numbers.java");
    Files.createDirectories(file.getParent());
    Files.writeString(file, "package com.example;\n" + line + "\n");
    return new Mutant(
        "com/example/Numbers",
        "run",
        "()I",
        0,
        2,
        BuiltIn.CONSTANT_VALUE,
        "BIPUSH",
        label,
        Optional.empty());
  }

  /// The lines a card shows as the mutant has them, if it shows them.
  private Optional<String> mutatedLine(Mutant mutant) {
    var diff = sources.diff(mutant, sources.advice(mutant));
    return diff.shown() ? Optional.of(String.join("\n", diff.shownAfter())) : Optional.empty();
  }

  @Test
  void aConstantsLineChangesWhereTheNumberIsOnItOnce() throws Exception {
    assertThat(mutatedLine(constantOn("return x >= 100;", "constant 100 to 101")))
        .contains("return x >= 101;");
  }

  @Test
  void aConstantTheSourceNamesLeavesTheLineAlone() throws Exception {
    assertThat(mutatedLine(constantOn("return x >= LIMIT;", "constant 100 to 101"))).isEmpty();
  }

  @Test
  void aConstantThatsOnlyInAStringLeavesTheLineAlone() throws Exception {
    assertThat(mutatedLine(constantOn("return f(\"100\", LIMIT);", "constant 100 to 101")))
        .isEmpty();
    assertThat(mutatedLine(constantOn("return f(\"a\", 100);", "constant 100 to 101")))
        .contains("return f(\"a\", 101);");
  }

  @Test
  void aConstantThereTwiceLeavesTheLineAlone() throws Exception {
    assertThat(mutatedLine(constantOn("return f(100, 100);", "constant 100 to 101"))).isEmpty();
  }

  @Test
  void aLetterIsSaidAsTheSourceHasIt() throws Exception {
    var letter = constantOn("return c == 'a';", "constant 97 to 98");
    assertThat(sources.advice(letter).change()).isEqualTo("the constant `'a'` becomes `'b'`");
    assertThat(mutatedLine(letter)).contains("return c == 'b';");
  }

  @Test
  void onlyALetterOnTheLineIsSaidAsOne() throws Exception {
    assertThat(sources.advice(constantOn("return c == 97;", "constant 97 to 98")).change())
        .isEqualTo("the constant `97` becomes `98`");
    assertThat(sources.advice(constantOn("return c == 'a';", "constant 97 to 0")).change())
        .isEqualTo("the constant `'a'` becomes `0`");
    assertThat(sources.advice(constantOn("return c == ' ';", "constant 32 to 31")).change())
        .isEqualTo("the constant `' '` becomes `31`");
    assertThat(sources.advice(constantOn("return c == '~';", "constant 126 to 127")).change())
        .isEqualTo("the constant `'~'` becomes `127`");
  }

  private String kotlinFileOf(String className) throws Exception {
    var directory = project.resolve("src/main/kotlin/com/example");
    Files.createDirectories(directory);
    Files.writeString(
        directory.resolve("Shelf.kt"), "class Shelf\ndata class Item(val name: String)\n");
    Files.writeString(directory.resolve("Other.kt"), "class Unrelated\nval itemName = 1\n");
    Files.writeString(directory.resolve("notes.txt"), "Lost\n");
    var view =
        new SourceView(
            project,
            List.of(project.resolve("src/main/missing"), project.resolve("src/main/kotlin")));
    return view.file(
        new Mutant(
            "com/example/" + className,
            "m",
            "()V",
            0,
            1,
            BuiltIn.MATH,
            "a",
            "b",
            Optional.empty()));
  }

  @Test
  void aNestedTestClassIsInItsOutermostClasssFile() throws Exception {
    var file = project.resolve("src/test/java/com/example/PricingTest.java");
    Files.createDirectories(file.getParent());
    Files.writeString(file, "class PricingTest { @Nested class Discounts {} }");
    var withTests =
        new SourceView(
            project,
            List.of(project.resolve("src/main/java")),
            List.of(project.resolve("src/test/java")));

    assertThat(withTests.testFile("com.example.PricingTest$Discounts$AtTheEdge"))
        .contains("src/test/java/com/example/PricingTest.java");
    assertThat(withTests.testSource("com.example.PricingTest$Discounts"))
        .contains("class PricingTest { @Nested class Discounts {} }");
  }

  @Test
  void aKotlinClassIsInTheFileOfItsName() throws Exception {
    assertThat(kotlinFileOf("Shelf")).isEqualTo("src/main/kotlin/com/example/Shelf.kt");
    assertThat(kotlinFileOf("Shelf$Inner")).isEqualTo("src/main/kotlin/com/example/Shelf.kt");
  }

  @Test
  void aFilesTopLevelFunctionsAreInThatFile() throws Exception {
    assertThat(kotlinFileOf("ShelfKt")).isEqualTo("src/main/kotlin/com/example/Shelf.kt");
  }

  @Test
  void anotherKotlinClassIsInTheFileThatMentionsIt() throws Exception {
    assertThat(kotlinFileOf("Item")).isEqualTo("src/main/kotlin/com/example/Shelf.kt");
    assertThat(kotlinFileOf("Unrelated")).isEqualTo("src/main/kotlin/com/example/Other.kt");
  }

  @Test
  void aClassNoFileMentionsKeepsThePathItWouldHave() throws Exception {
    assertThat(kotlinFileOf("Lost")).isEqualTo("com/example/Lost.java");
  }
}
