package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.engine.ClaimFixture.Inputs;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/// The lines a card shows as the mutant has them are the mutant's: written into the method, they
/// give the code of the claim beside it, which each fixture's own truth test holds to what the
/// mutant does; or, compiled and run, they do what the mutant does on every input.
///
/// A test for each fixture, not one for them all: mutastic runs a test for each mutant it reaches,
/// and one over every fixture ran all of them for a change only one fixture's operator makes. Each
/// test checks at least the cards its fixture has now, over a hundred together.
class ShownChangeTruthTest {
  /// A fixture with claims, and an operator whose changes it writes out.
  private record Fixture(String file, String operator, Inputs inputs) {
    Fixture(String file, String operator) {
      this(file, operator, Inputs.TEXTS);
    }
  }

  @Test
  void increments() throws Exception {
    checked(
        12, new Fixture("arithmetic/Increments.java", "mutastic/flip-increment", Inputs.NUMBERS));
  }

  @Test
  void negations() throws Exception {
    checked(
        10, new Fixture("arithmetic/Negations.java", "mutastic/remove-negation", Inputs.NUMBERS));
  }

  @Test
  void bitwise() throws Exception {
    checked(18, new Fixture("arithmetic/Bitwise.java", "mutastic/bitwise", Inputs.NUMBERS));
  }

  @Test
  void keptOperands() throws Exception {
    checked(
        19, new Fixture("arithmetic/KeptOperands.java", "mutastic/keep-operand", Inputs.NUMBERS));
  }

  @Test
  void constantValues() throws Exception {
    checked(
        88,
        new Fixture("arithmetic/ConstantValues.java", "mutastic/constant-value", Inputs.NUMBERS));
  }

  @Test
  void booleans() throws Exception {
    checked(7, new Fixture("constants/Booleans.java", "mutastic/boolean-constant", Inputs.NUMBERS));
  }

  @Test
  void otherArithmetic() throws Exception {
    checked(
        77,
        new Fixture(
            "arithmetic/OtherArithmetic.java", "mutastic/other-arithmetic", Inputs.NUMBERS));
  }

  @Test
  void checked() throws Exception {
    checked(
        18, new Fixture("arithmetic/Checked.java", "library/unchecked-arithmetic", Inputs.NUMBERS));
  }

  @Test
  void divisions() throws Exception {
    checked(8, new Fixture("arithmetic/Divisions.java", "library/plain-division", Inputs.NUMBERS));
  }

  @Test
  void switchArms() throws Exception {
    checked(7, new Fixture("switches/Arms.java", "mutastic/remove-switch-arm", Inputs.NUMBERS));
  }

  @Test
  void discards() throws Exception {
    checked(
        11,
        new Fixture("discards/Discards.java", "mutastic/remove-discarded-call", Inputs.NUMBERS),
        new Fixture("discards/Discards.java", "mutastic/remove-void-call", Inputs.NUMBERS));
  }

  @Test
  void assignments() throws Exception {
    checked(
        20, new Fixture("stores/Assignments.java", "mutastic/remove-assignment", Inputs.NUMBERS));
  }

  @Test
  void leftovers() throws Exception {
    var shown =
        checked(
            6,
            new Fixture(
                "discards/Leftovers.java", "mutastic/remove-discarded-call", Inputs.NUMBERS),
            new Fixture("discards/Leftovers.java", "mutastic/remove-void-call", Inputs.NUMBERS),
            new Fixture("discards/Leftovers.java", "mutastic/remove-assignment", Inputs.NUMBERS));

    assertThat(shown)
        .as("a removed part that still runs, shown as what's left")
        .anyMatch(card -> card.startsWith("anArgument ") && card.endsWith(": seen.addAndGet(b);"))
        .anyMatch(card -> card.startsWith("aReceiver ") && card.endsWith(": listIn(made);"))
        .anyMatch(
            card -> card.startsWith("aVoidCallsArgument ") && card.endsWith(": seen.getAndAdd(b);"))
        .anyMatch(
            card -> card.startsWith("afterAComment ") && card.endsWith(": seen.addAndGet(b);"))
        .anyMatch(card -> card.startsWith("inAConditional ") && card.endsWith(": "))
        .anyMatch(
            card ->
                card.startsWith("aBracketedValue ") && card.endsWith(": seen.incrementAndGet();"));
  }

  @Test
  void returns() throws Exception {
    checked(45, new Fixture("returns/Returns.java", "mutastic/return-value", Inputs.NUMBERS));
  }

  @Test
  void omitted() throws Exception {
    checked(7, new Fixture("calls/Omitted.java", "mutastic/omit-call"));
  }

  @Test
  void swapped() throws Exception {
    checked(10, new Fixture("calls/Swapped.java", "mutastic/swap-arguments"));
  }

  @Test
  void dropped() throws Exception {
    checked(7, new Fixture("calls/Dropped.java", "mutastic/drop-vararg"));
  }

  @Test
  void lessArguments() throws Exception {
    checked(8, new Fixture("calls/LessArguments.java", "library/omit-argument"));
  }

  @Test
  void librarySwaps() throws Exception {
    checked(
        28,
        new Fixture("library/Swaps.java", "library/swap-string"),
        new Fixture("library/Swaps.java", "library/swap-index-of"),
        new Fixture("library/Swaps.java", "library/swap-math"));
  }

  @Test
  void orderings() throws Exception {
    checked(9, new Fixture("library/Orderings.java", "library/reverse-ordering"));
  }

  @Test
  void ends() throws Exception {
    checked(12, new Fixture("library/Ends.java", "library/swap-ends"));
  }

  @Test
  void gathering() throws Exception {
    checked(
        9,
        new Fixture("streams/Gathering.java", "stream/swap-window", Inputs.NUMBERS),
        new Fixture("streams/Gathering.java", "stream/swap-fold-scan", Inputs.NUMBERS));
  }

  @Test
  void endless() throws Exception {
    checked(16, new Fixture("rules/Endless.java", "stream/remove-stage"));
  }

  @Test
  void optionals() throws Exception {
    checked(
        8,
        new Fixture("rules/Optionals.java", "optional/swap-present"),
        new Fixture("rules/Optionals.java", "optional/empty"),
        new Fixture("rules/Optionals.java", "optional/remove-filter"),
        new Fixture("rules/Optionals.java", "optional/always-default"),
        new Fixture("rules/Optionals.java", "optional/no-default"));
  }

  @Test
  void predicates() throws Exception {
    checked(
        10,
        new Fixture("rules/Predicates.java", "predicate/swap-connector"),
        new Fixture("rules/Predicates.java", "predicate/remove-negate"),
        new Fixture("rules/Predicates.java", "predicate/remove-not"),
        new Fixture("rules/Predicates.java", "stream/remove-other-stage"));
  }

  @Test
  void strings() throws Exception {
    checked(10, new Fixture("text/Strings.java", "mutastic/string-constant"));
  }

  @Test
  void regexes() throws Exception {
    checked(19, new Fixture("text/Regexes.java", "mutastic/regex-constant"));
  }

  @Test
  void thrown() throws Exception {
    checked(
        9,
        new Fixture("exceptions/Throws.java", "mutastic/remove-throw"),
        new Fixture("exceptions/Throws.java", "mutastic/drop-catch-type"));
  }

  /// Checks the cards of each of one file's operators, and that there are at least `cards` of them:
  /// the cards checked, each the mutant's method and what it shows.
  private static List<String> checked(int cards, Fixture... fixtures) throws Exception {
    var shown = new ArrayList<String>();
    var failures = new ArrayList<String>();
    for (var fixture : fixtures) {
      new ClaimFixture(fixture.file(), fixture.operator(), fixture.inputs())
          .shownChangesThatAreNotTheMutants(shown)
          .forEach(failure -> failures.add(fixture.operator() + " " + failure));
    }

    var file = fixtures[0].file();
    assertThat(failures).as("%s: cards that show lines that aren't the mutant's", file).isEmpty();
    assertThat(shown)
        .as("%s: the cards whose lines were checked", file)
        .hasSizeGreaterThanOrEqualTo(cards);
    return shown;
  }
}
