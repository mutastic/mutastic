package io.mutastic.worker;

import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.core.PropertyFailure;
import org.junit.jupiter.api.Test;

/// Each framework's failure, as its source writes it, and the input read from it.
class CaughtInputTest {
  @Test
  void junitQuickcheckNamesItsArguments() {
    var unshrunk =
        new AssertionError(
            """
            Property named 'doubles' failed (expected:<2> but was:<0>)
            With arguments: [1]
            Seeds for reproduction: [-4211]\
            """);
    var shrunk =
        new AssertionError(
            """
            Property named 'doubles' failed (expected:<2> but was:<0>)
            With arguments: [1]
            Original failure message: expected:<568> but was:<0>
            First arguments found to also provoke a failure: [284]
            Seeds for reproduction: [-4211]\
            """);
    var error =
        new AssertionError(
            "Unexpected error in property doubles with args [3, \"a b\"] and seeds [-55, 7]",
            new ArithmeticException("/ by zero"));

    // What it names is as it shrank it, as every framework's is.
    assertThat(CaughtInput.of(unshrunk)).isEqualTo("input\t[1]");
    assertThat(CaughtInput.of(shrunk)).isEqualTo("input\t[1]");
    assertThat(CaughtInput.of(error)).isEqualTo("input\t[3, \"a b\"]");
  }

  @Test
  void quickTheoriesNamesItsSmallestValue() {
    var falsified =
        new AssertionError(
            """
            Property falsified after 1 example(s)\s
            Smallest found falsifying value(s) :-
            [1000, 764,
             -624]
            Other found falsifying value(s) :-\s

            \s
            Seed was 1\
            """);
    var threw =
        new AssertionError(
            """
            Property falsified after 3 example(s)\s
            Smallest found falsifying value(s) :-
            {18, 2}
            Cause was :-
            java.lang.IllegalStateException: no
            \tat com.example.props.Ages.isAdult(Ages.java:9)
            Other found falsifying value(s) :-\s
            {18, 7}
            \s
            Seed was 1\
            """);

    assertThat(CaughtInput.of(falsified)).isEqualTo("input\t[1000, 764, -624]");
    assertThat(CaughtInput.of(threw)).isEqualTo("input\t{18, 2}");
  }

  @Test
  void kotestNamesEachArgumentWithoutWhatItShrankFrom() {
    var failed =
        new AssertionError(
            """
            Property failed after 3 attempts

            \tArg 0: -1 (shrunk from -13)
            \tArg 1: "a (b)"

            Repeat this test by using seed 0

            Caused by: expected:<true> but was:<false>\
            """);

    assertThat(CaughtInput.of(failed)).isEqualTo("input\tArg 0: -1, Arg 1: \"a (b)\"");
  }

  /// A cause's input is found too: a framework's error wrapped by the test's own.
  @Test
  void aCauseNamesTheInputToo() {
    var wrapped =
        new IllegalStateException(
            "checking ages",
            new AssertionError("Property failed after 1 attempts\n\n\tArg 0: 18\n"));

    assertThat(CaughtInput.of(wrapped)).isEqualTo("input\tArg 0: 18");
  }

  @Test
  void aFailureThatNamesNoInputHasNone() {
    assertThat(CaughtInput.of(new AssertionError("expected: <5> but was: <4>")))
        .isEqualTo(CaughtInput.NONE);
    assertThat(CaughtInput.of(new NullPointerException())).isEqualTo(CaughtInput.NONE);
    assertThat(CaughtInput.of(new AssertionError("Property failed after 2 attempts\n")))
        .isEqualTo(CaughtInput.NONE);
  }

  /// One line, no tab, the test class's copy named as the build names it, and at most 300
  /// characters, then `…`.
  @Test
  void anInputIsOneShortLine() {
    Renamer.renamed("a.BTest", "a.BTest", 7);
    var renamed =
        new AssertionError("Property failed after 1 attempts\n\tArg 0: a.BTest__m7@1f\tx");
    var longList = new StringBuilder("[");
    for (int i = 0; i < 200; i++) {
      longList.append(i).append(", ");
    }
    var tooLong = new AssertionError("With arguments: " + longList + "]");

    assertThat(CaughtInput.of(renamed)).isEqualTo("input\tArg 0: a.BTest@1f x");
    var cut = CaughtInput.of(tooLong).substring("input\t".length());
    assertThat(cut.codePointCount(0, cut.length())).isEqualTo(CaughtInput.LONGEST + 1);
    assertThat(cut).startsWith("[0, 1, 2").endsWith("…");
  }

  /// proptastic's failure: the assertion's own message, a blank line, then its report, the
  /// counterexample the fact under the header, as the build's shrinking left it: shrunk or not,
  /// from a pinned example or a flaky input, it's named as said.
  @Test
  void proptasticNamesItsCounterexample() {
    var unshrunk =
        proptastic(
            """
            reversesTwice failed after 3 tries (seed 0x0)
              counterexample: xs = [-7, 12]
                      pin it: .example(List.of(-7, 12))\
            """);
    var shrunk =
        proptastic(
            """
            reversesTwice failed after 3 tries (seed 0x0)
              shrunk counterexample: xs = [0, 1]
                             pin it: .example(List.of(0, 1))
                              rerun: PROPTASTIC_SEED=0x0 ./gradlew test --tests 'ListsTest.reversesTwice'\
            """);
    var example =
        proptastic(
            """
            reversesTwice failed on example 2 of 2 (via "mutastic: m1")
              counterexample: xs = [3]\
            """);
    var flaky =
        proptastic(
            """
            reversesTwice failed on try 4, then passed when that input ran again (seed 0x1f)
              counterexample: xs = [9]
                      pin it: .example(List.of(9))
              ! flaky: the same input passed and failed\
            """);

    assertThat(CaughtInput.of(unshrunk)).isEqualTo("input\txs = [-7, 12]");
    assertThat(CaughtInput.of(shrunk)).isEqualTo("input\txs = [0, 1]");
    assertThat(CaughtInput.of(example)).isEqualTo("input\txs = [3]");
    assertThat(CaughtInput.of(flaky)).isEqualTo("input\txs = [9]");
  }

  /// Stacked, when a value spans lines or is wider than the line: each key on its own line, its
  /// value four spaces in below, joined onto one line.
  @Test
  void proptasticsStackedCounterexampleIsJoined() {
    var stacked =
        proptastic(
            """
            sortsAsTheJdkDoes failed after 1 try (seed 0x0)
              counterexample:
                xs = [1475577793, -89898502,
                      23]
                n = 4
              pin it:
                .example(List.of(1475577793, -89898502, 23), 4)\
            """);

    assertThat(CaughtInput.of(stacked)).isEqualTo("input\txs = [1475577793, -89898502, 23] n = 4");
  }

  /// A test its framework shows by another name has that name after its own, quoted and escaped as
  /// a Java string: its counterexample is read as a plain header's is, whatever the quotes hold.
  @Test
  void proptasticsHeaderWithADisplayNameIsRead() {
    var named =
        proptastic(
            """
            keepsSizeNamed ("sorting keeps every element") failed after 3 tries (seed 0x5eed)
              shrunk counterexample: xs = [0, 0]
                             pin it: .example(List.of(0, 0))\
            """);
    var escaped =
        proptastic(
            """
            keepsSize ("keeps \\"every\\" one \\\\ ) failed on") failed on example 1 of 1
              counterexample: xs = [3]\
            """);
    var stacked =
        proptastic(
            """
            sortsAsTheJdkDoes ("sorts \\u2066as\\u2069 the JDK does") failed after 1 try (seed 0x0)
              counterexample:
                xs = [1475577793,
                      23]\
            """);
    var plain =
        proptastic(
            """
            keepsSize failed after 3 tries (seed 0x5eed)
              counterexample: xs = [9]\
            """);

    assertThat(CaughtInput.of(named)).isEqualTo("input\txs = [0, 0]");
    assertThat(CaughtInput.of(escaped)).isEqualTo("input\txs = [3]");
    assertThat(CaughtInput.of(stacked)).isEqualTo("input\txs = [1475577793, 23]");
    assertThat(CaughtInput.of(plain)).isEqualTo("input\txs = [9]");
  }

  /// A display name that isn't one Java string literal, its quotes unclosed or a quote in it
  /// unescaped, or not in parentheses, isn't proptastic's header.
  @Test
  void aDisplayNameThatIsNotAStringLiteralIsNotAHeader() {
    var unescapedQuote =
        proptastic(
            """
            keepsSize ("keeps "every" one") failed after 3 tries (seed 0x0)
              counterexample: xs = [1]\
            """);
    var unclosed =
        proptastic(
            """
            keepsSize ("keeps every one) failed after 3 tries (seed 0x0)
              counterexample: xs = [1]\
            """);
    var trailingBackslash =
        proptastic(
            """
            keepsSize ("keeps every one\\") failed after 3 tries (seed 0x0)
              counterexample: xs = [1]\
            """);
    var noParentheses =
        proptastic(
            """
            keepsSize "keeps every one" failed after 3 tries (seed 0x0)
              counterexample: xs = [1]\
            """);

    assertThat(CaughtInput.of(unescapedQuote)).isEqualTo(CaughtInput.NONE);
    assertThat(CaughtInput.of(unclosed)).isEqualTo(CaughtInput.NONE);
    assertThat(CaughtInput.of(trailingBackslash)).isEqualTo(CaughtInput.NONE);
    assertThat(CaughtInput.of(noParentheses)).isEqualTo(CaughtInput.NONE);
  }

  /// From 1,000 tries proptastic groups the count's thousands, in the test JVM's locale.
  @Test
  void proptasticsCountOfThousandsOfTriesIsRead() {
    var comma =
        proptastic(
            """
            reversesTwice failed after 1,234 tries (seed 0x5eed)
              counterexample: xs = [-7, 12]\
            """);
    var millions =
        proptastic(
            """
            reversesTwice failed after 1,000,000 tries (seed 0x5eed)
              shrunk counterexample: xs = [0, 1]\
            """);
    var dot =
        proptastic(
            """
            reversesTwice failed after 1.234 tries (seed 0x5eed)
              counterexample: xs = [3]\
            """);
    var narrowSpace =
        proptastic(
            """
            reversesTwice failed after 12 345 tries (seed 0x5eed)
              counterexample: xs = [9]\
            """);
    var notGroupsOfThree =
        proptastic(
            """
            reversesTwice failed after 1,23 tries (seed 0x5eed)
              counterexample: xs = [9]\
            """);

    assertThat(CaughtInput.of(comma)).isEqualTo("input\txs = [-7, 12]");
    assertThat(CaughtInput.of(millions)).isEqualTo("input\txs = [0, 1]");
    assertThat(CaughtInput.of(dot)).isEqualTo("input\txs = [3]");
    assertThat(CaughtInput.of(narrowSpace)).isEqualTo("input\txs = [9]");
    assertThat(CaughtInput.of(notGroupsOfThree)).isEqualTo(CaughtInput.NONE);
  }

  /// The same words in a test's own failure, or anywhere but under proptastic's header, aren't its
  /// counterexample.
  @Test
  void aCounterexampleLineOutsideProptasticsReportIsNotRead() {
    var mimic =
        new AssertionError(
            """
            reversesTwice failed after 3 tries (seed 0x0)
              counterexample: from the user\
            """);
    var noHeader = proptastic("  counterexample: n = 3");

    assertThat(CaughtInput.of(mimic)).isEqualTo(CaughtInput.NONE);
    assertThat(CaughtInput.of(noHeader)).isEqualTo(CaughtInput.NONE);
  }

  /// proptastic's failure for `report`, after the assertion's own message, as it throws it.
  private static PropertyFailure proptastic(String report) {
    var original = new AssertionError("expected: <[1, 0]> but was: <[0, 1]>");
    return new PropertyFailure(original.getMessage() + "\n\n" + report, original);
  }
}
