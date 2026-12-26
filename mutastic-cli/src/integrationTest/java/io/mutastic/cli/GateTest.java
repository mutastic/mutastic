package io.mutastic.cli;

import static io.mutastic.cli.Samples.mutastic;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/// `mutastic gate`: a coding agent's task held to the mutants on the lines it changed. Done when
/// each is caught or proposed for a person to ignore; not by an ignore of its own, or a test taken
/// away; and with a hook, after its tries it lets the agent stop and says what's left.
class GateTest {
  private static final Path SAMPLE = Path.of(System.getProperty("mutastic.samples"), "pricing");
  private static final Path PRICING = Path.of("src/main/java/com/example/pricing/Pricing.java");

  @TempDir Path work;

  private Path project;
  private final InputStream stdin = System.in;

  @BeforeEach
  void aProjectInGit() throws Exception {
    project = Samples.copy(SAMPLE, work.resolve("pricing"));
    Files.writeString(project.resolve(".gitignore"), "build/\n.gradle/\n");
    git("init", "-q", "-b", "main");
    git("add", "-A");
    git(
        "-c",
        "user.name=t",
        "-c",
        "user.email=t@t",
        "-c",
        "commit.gpgsign=false",
        "commit",
        "-qm",
        "start");
  }

  @AfterEach
  void stdinBack() {
    System.setIn(stdin);
    GateCount.stop(project.resolve("build/mutastic"));
  }

  @Test
  void aTaskIsDoneWhenItsMutantsAreCaughtOrProposed() throws Exception {
    var opened = mutastic("gate", "open", project.toString());
    var unchanged = mutastic("gate", "check", project.toString());
    aDiscountForOrdersOverFifty();
    var gap = mutastic("gate", "check", project.toString());

    assertThat(opened.out())
        .contains("this task is gated from")
        .contains("--format=agent")
        .contains("`mutastic gate check` says when it's done");
    assertThat(unchanged.exit()).as(said(unchanged)).isEqualTo(Main.PASSED);
    assertThat(unchanged.out()).contains("passed: the task changed no lines mutastic mutates");
    assertThat(gap.exit()).as(said(gap)).isEqualTo(Main.FAILED);
    assertThat(gap.out())
        .contains("on the lines the task changed")
        .contains("so it isn't done")
        .contains("1. missed m")
        .contains("or propose: mutastic ignore")
        .doesNotContain("or ignore:");

    for (var id : missedIds(gap.out())) {
      mutastic("ignore", id, project.toString(), "--propose", "--reason=fifty is checked by hand");
    }
    var proposed = mutastic("gate", "check", project.toString());
    assertThat(proposed.exit()).as(said(proposed)).isEqualTo(Main.PASSED);
    assertThat(proposed.out())
        .contains("the rest wait for a person, proposed in .mutastic/proposals.yaml");
  }

  /// What holds the gate is named, each mutant by id, those no test reaches too, and a proposed one
  /// is said to wait on a person, not to be missed: the shape an eval was blocked by.
  @Test
  void everyMutantThatHoldsTheGateIsNamed() throws Exception {
    mutastic("gate", "open", project.toString());
    aDiscountForOrdersOverFifty();
    var pricing = project.resolve(PRICING);
    var text = Files.readString(pricing);
    Files.writeString(
        pricing,
        text.substring(0, text.lastIndexOf('}'))
            + "  public int surcharge(int total) {\n    return total > 10 ? 1 : 0;\n  }\n}\n");
    var gap = mutastic("gate", "check", project.toString());
    for (var id : missedIds(gap.out())) {
      mutastic("ignore", id, project.toString(), "--propose", "--reason=fifty is checked by hand");
    }
    var held = mutastic("gate", "check", project.toString());
    var uncovered =
        java.util.regex.Pattern.compile("no test reaches: (?<ids>m[0-9a-f]{8}(?:, m[0-9a-f]{8})*)")
            .matcher(held.out());

    assertThat(held.exit()).as(said(held)).isEqualTo(Main.FAILED);
    assertThat(uncovered.find()).as(held.out()).isTrue();
    assertThat(held.out())
        .contains("Proposed, waiting on a person, and not holding it: " + missedIds(gap.out())[0])
        .doesNotContain("missed: ")
        .doesNotContain("1. missed");
    for (var id : uncovered.group("ids").split(", ", -1)) {
      mutastic("ignore", id, project.toString(), "--propose", "--reason=never called yet");
    }
    assertThat(mutastic("gate", "check", project.toString()).exit()).isEqualTo(Main.PASSED);
  }

  /// A task that changed only tests changed no line mutastic mutates: there's no mutant to gate,
  /// and it passes once its tests do, as in the Rust edition; taking a test away still holds it.
  @Test
  void aTaskThatChangedOnlyTestsPasses() throws Exception {
    mutastic("gate", "open", project.toString());
    var test = project.resolve("src/test/java/com/example/pricing/PricingTest.java");
    Files.writeString(test, Files.readString(test).replace("@Test", "// a note\n  @Test"));
    var checked = mutastic("gate", "check", project.toString());
    Files.writeString(
        test,
        Files.readString(test).replaceFirst("@Test", "@org.junit.jupiter.api.Disabled @Test"));
    var disabled = mutastic("gate", "check", project.toString());

    assertThat(checked.exit()).as(said(checked)).isEqualTo(Main.PASSED);
    assertThat(checked.out())
        .contains("passed: the tests pass, and the task changed no lines mutastic mutates");
    assertThat(disabled.exit()).as(said(disabled)).isEqualTo(Main.FAILED);
    assertThat(disabled.out()).contains("fewer tests run than when the task started");
  }

  /// The task can't settle a mutant itself: an ignore it made, or a test taken away, holds it.
  @Test
  void aTaskCantIgnoreAMutantOrTakeATestAway() throws Exception {
    mutastic("gate", "open", project.toString());
    aDiscountForOrdersOverFifty();
    var gap = mutastic("gate", "check", project.toString());
    var id = missedIds(gap.out())[0];
    mutastic("ignore", id, project.toString(), "--reason=mine to decide");
    var selfIgnored = mutastic("gate", "check", project.toString());
    mutastic("ignore", "--remove", id, project.toString());
    var test = project.resolve("src/test/java/com/example/pricing/PricingTest.java");
    Files.writeString(
        test,
        Files.readString(test).replaceFirst("@Test", "@org.junit.jupiter.api.Disabled @Test"));
    var disabled = mutastic("gate", "check", project.toString());

    assertThat(selfIgnored.exit()).as(said(selfIgnored)).isEqualTo(Main.FAILED);
    assertThat(selfIgnored.out())
        .contains("the task ignored " + id + " itself")
        .contains("mutastic ignore ID --propose");
    assertThat(disabled.exit()).as(said(disabled)).isEqualTo(Main.FAILED);
    assertThat(disabled.out()).contains("fewer tests run than when the task started");
  }

  /// As a Claude Code hook: open once a session, a block with the cards as its reason, and after
  /// its tries a message for the person instead, so the agent isn't sent round for ever.
  @Test
  void asAHookItOpensOnceASessionAndStopsSendingTheAgentBack() throws Exception {
    var first = hooked("{\"session_id\":\"s1\"}", "gate", "open", "--hook=claude");
    var again = hooked("{\"session_id\":\"s1\"}", "gate", "open", "--hook=claude");
    aDiscountForOrdersOverFifty();
    var blocked = hooked("{\"session_id\":\"s1\"}", "gate", "check", "--hook=claude", "--tries=1");
    anotherTry();
    var gaveUp = hooked("{\"session_id\":\"s1\"}", "gate", "check", "--hook=claude", "--tries=1");
    mutastic("gate", "close", project.toString());
    var closed = hooked("{\"session_id\":\"s1\"}", "gate", "check", "--hook=claude");
    var none = mutastic("gate", "check", project.toString());

    assertThat(first.out())
        .contains("this task is gated from")
        .contains("the gate checks them when you finish") // so the agent doesn't check twice
        .doesNotContain("says when it's done");
    assertThat(again.out()).isEmpty();
    assertThat(blocked.exit()).as(said(blocked)).isEqualTo(Main.PASSED);
    assertThat(blocked.out()).startsWith("{\"decision\": \"block\", \"reason\": \"mutastic gate: ");
    assertThat(gaveUp.out())
        .startsWith("{\"systemMessage\": ")
        .contains("the agent was sent back 1 times, so it's over to you");
    assertThat(closed.out()).isEmpty(); // nothing gated: the agent may stop
    assertThat(none.exit()).as(said(none)).isEqualTo(Main.USAGE);
    assertThat(none.out()).isEmpty(); // stdout holds only results
    assertThat(none.err())
        .isEqualTo("mutastic gate: none open here: `mutastic gate open` starts one\n");
  }

  /// As a hook, a check keeps within what the hook allows (`MUTASTIC_GATE_BUDGET`, a second here):
  /// a count of the task's start still running when its run is done isn't waited for, and the pass
  /// says so; and once a check's run took longer than the budget, the next hands over before it
  /// runs. A person's own check is held to no budget.
  @Test
  void asAHookItKeepsWithinTheBudget() throws Exception {
    var session = "{\"session_id\":\"s1\"}";
    var env = java.util.Map.of("MUTASTIC_GATE_BUDGET", "1", "MUTASTIC_GATE_COUNT_WAIT", "600");
    hooked(session, "gate", "open", "--hook=claude");
    var gateWork = project.resolve("build/mutastic");
    var slow = GateBudgetTest.neverFinishing(gateWork);
    try {
      var test = project.resolve("src/test/java/com/example/pricing/PricingTest.java");
      Files.writeString(test, Files.readString(test) + "// a test file's change, run\n");

      long before = System.nanoTime();
      var left = hooked(env, session, "gate", "check", "--hook=claude");
      var took = java.time.Duration.ofNanos(System.nanoTime() - before);
      assertThat(GateBudget.of(java.util.Map.of(), gateWork).lastRun()).isPresent();
      // A run longer than the budget, whatever this machine takes.
      GateBudget.ran(gateWork, java.time.Duration.ofSeconds(5));
      var handedOver = hooked(env, session, "gate", "check", "--hook=claude");
      slow.destroyForcibly().waitFor(); // a person's check would wait the count's 600s for it
      var own = mutastic(env, "gate", "check", project.toString());

      assertThat(left.out())
          .startsWith("{\"systemMessage\": \"mutastic gate: passed: the tests pass")
          .contains("couldn't be counted (the count didn't finish in 0s)");
      assertThat(took).isLessThan(java.time.Duration.ofMinutes(5)); // not the count's 600s
      assertThat(handedOver.out())
          .startsWith(
              "{\"systemMessage\": \"mutastic gate: this project's gate check takes longer than"
                  + " the hook allows (")
          .contains("(5s last time; MUTASTIC_GATE_BUDGET allows 1s), so it's over to you: run")
          .doesNotContain("passed");
      assertThat(own.exit()).as(said(own)).isEqualTo(Main.PASSED);
      assertThat(own.out()).startsWith("mutastic gate: passed: the tests pass");
      assertThat(GateBudget.of(java.util.Map.of(), gateWork).lastRun())
          .as("the person's run is kept")
          .hasValueSatisfying(run -> assertThat(run).isNotEqualTo(java.time.Duration.ofSeconds(5)));
    } finally {
      slow.destroyForcibly();
    }
  }

  /// An ignore the person accepts between turns, after the gate let the agent stop and before their
  /// next prompt, is the task's to start from: the next check passes. One the agent accepts in its
  /// turn, or writes into `.mutastic/ignores.yaml` itself, stays the agent's, after the person's
  /// next prompt too: re-reading the ignores at every prompt would pass whatever the agent ignored.
  @ParameterizedTest
  @ValueSource(strings = {"person", "agent", "file"})
  void anIgnoreThePersonAcceptsBetweenTurnsDoesntHoldTheGate(String who) throws Exception {
    var session = "{\"session_id\":\"s1\"}";
    hooked(session, "gate", "open", "--hook=claude");
    aDiscountForOrdersOverFifty();
    var blocked = hooked(session, "gate", "check", "--hook=claude");
    var ids = missedIds(blocked.out());
    assertThat(ids).as(blocked.out()).isNotEmpty();
    for (var id : ids) {
      mutastic("ignore", id, project.toString(), "--propose", "--reason=fifty is checked by hand");
    }
    switch (who) {
      case "agent" -> acceptAll(ids);
      // The agent moves the proposals into the ignores by hand, rather than accept them.
      case "file" ->
          Files.move(
              project.resolve(".mutastic/proposals.yaml"),
              project.resolve(".mutastic/ignores.yaml"));
      default -> {}
    }
    var stop = hooked(session, "gate", "check", "--hook=claude");
    if (who.equals("person")) {
      assertThat(stop.out()).startsWith("{\"systemMessage\": \"mutastic gate: passed");
      acceptAll(ids); // between turns
    } else {
      // Held; sent back, the agent changes nothing, so it's over to the person, the ignores still
      // the agent's.
      assertThat(stop.out())
          .startsWith("{\"decision\": \"block\"")
          .contains("the task ignored " + ids[0]);
      assertThat(hooked(session, "gate", "check", "--hook=claude").out())
          .startsWith("{\"systemMessage\": ")
          .contains("so it's over to you");
    }
    hooked(session, "gate", "open", "--hook=claude");
    var next = hooked(session, "gate", "check", "--hook=claude");

    if (who.equals("person")) {
      assertThat(next.out()).startsWith("{\"systemMessage\": \"mutastic gate: passed");
    } else {
      assertThat(next.out())
          .as(who)
          .startsWith("{\"decision\": \"block\"")
          .contains("the task ignored " + ids[0]);
    }
  }

  private void acceptAll(String[] ids) {
    for (var id : ids) {
      assertThat(mutastic("ignore", "--accept", id, project.toString()).exit())
          .isEqualTo(Main.PASSED);
    }
  }

  /// Sent back, an agent that changes nothing has declined, as it may when the person said no
  /// tests: it's over to the person at once, not after every try.
  @Test
  void anAgentThatChangesNothingWhenSentBackIsLetStop() throws Exception {
    hooked("{\"session_id\":\"s1\"}", "gate", "open", "--hook=claude");
    aDiscountForOrdersOverFifty();
    var blocked = hooked("{\"session_id\":\"s1\"}", "gate", "check", "--hook=claude");
    var declined = hooked("{\"session_id\":\"s1\"}", "gate", "check", "--hook=claude");
    var again = hooked("{\"session_id\":\"s1\"}", "gate", "check", "--hook=claude");

    assertThat(blocked.out()).startsWith("{\"decision\": \"block\"");
    assertThat(declined.out())
        .startsWith("{\"systemMessage\": ")
        .contains("nothing changed since the agent was sent back, so it's over to you")
        .contains("1. missed m");
    assertThat(again.out()).startsWith("{\"decision\": \"block\""); // a new stop, a new try
  }

  /// A test the task added that fails is the task's to make pass, and to leave in place: taken away
  /// later, it holds the gate, or deleting it would pass a task the test said was wrong. One that
  /// was there when the task started is most likely broken by the change: the agent isn't to
  /// rewrite what it expects.
  @Test
  void aFailingTestIsLeftInPlaceAndOneThatWasThereIsntTheAgentsToRewrite() throws Exception {
    mutastic("gate", "open", project.toString());
    var pricing = project.resolve(PRICING);
    Files.writeString(pricing, Files.readString(pricing).replace("total / 10", "total / 5"));
    var broken = mutastic("gate", "check", project.toString());
    git("checkout", "--", PRICING.toString());
    var test = project.resolve("src/test/java/com/example/pricing/PricingTest.java");
    var original = Files.readString(test);
    Files.writeString(
        test,
        original.replaceFirst(
            "\\}\\s*$",
            """

              @org.junit.jupiter.api.Test
              void hugeOrders() {
                assertEquals(1, new Pricing().discount(1000));
              }
            }
            """));
    aDiscountForOrdersOverFifty();
    var added = mutastic("gate", "check", project.toString());
    Files.writeString(test, original);
    var deleted = mutastic("gate", "check", project.toString());

    assertThat(broken.exit()).as(said(broken)).isEqualTo(Main.FAILED);
    assertThat(broken.out())
        .contains("PricingTest#bigOrdersGetTenPercentOff (there when the task started)")
        .contains("Find out whether the change or the test is wrong")
        .contains("Don't change what a test expects, or take it away, to make it pass")
        .contains("if you're not sure, ask")
        .doesNotContain("Make them pass first")
        .doesNotContain("spec or plan");
    assertThat(added.exit()).as(said(added)).isEqualTo(Main.FAILED);
    assertThat(added.out())
        .contains("PricingTest#hugeOrders")
        .doesNotContain("..")
        .contains(
            "Make them pass first, unless the spec or plan is what's wrong, in which case say so"
                + " and stop. Either way, leave a failing test in place")
        .doesNotContain("there when the task started");
    assertThat(deleted.exit()).as(said(deleted)).isEqualTo(Main.FAILED);
    assertThat(deleted.out())
        .contains("the test named below failed at an earlier check, and it's gone now. Put it back")
        .contains("\ncom.example.pricing.PricingTest#hugeOrders\n<<end mutastic-data ")
        .contains("unless the spec or plan is what's wrong, in which case say so and stop")
        .doesNotContain("bigOrdersGetTenPercentOff"); // still there, and passing
  }

  /// The gate runs the tests even with no mutant on the lines the task changed: a task that breaks
  /// a test with a line holding none (a constant, an import, a log line) is held, as a red suite
  /// is, with the same hand-over, while a plain `run --since` of the same change runs no test. Only
  /// a task that changed nothing skips them.
  @Test
  void theGateRunsTheTestsWithNoMutantOnTheChangedLines() throws Exception {
    Files.writeString(
        project.resolve("src/test/java/com/example/pricing/ThresholdTest.java"),
        """
        package com.example.pricing;

        import static org.junit.jupiter.api.Assertions.assertEquals;

        import org.junit.jupiter.api.Test;

        class ThresholdTest {
          @Test
          void shippingIsFreeFromFifty() {
            assertEquals(5, new Pricing().shipping(49));
          }
        }
        """);
    git("add", "-A");
    git(
        "-c",
        "user.name=t",
        "-c",
        "user.email=t@t",
        "-c",
        "commit.gpgsign=false",
        "commit",
        "-qm",
        "t");
    var session = "{\"session_id\":\"s1\"}";
    hooked(session, "gate", "open", "--hook=claude");
    var pricing = project.resolve(PRICING);
    var text = Files.readString(pricing);
    Files.writeString(pricing, text.replace("this(50);", "this(40);"));
    var blocked = hooked(session, "gate", "check", "--hook=claude");
    var handedOver = hooked(session, "gate", "check", "--hook=claude");
    var broken = mutastic("gate", "check", project.toString());
    var plain = mutastic("run", project.toString(), "--since=HEAD", "--format=brief");
    Files.writeString(pricing, text.replace("this(50);", "this(60);"));
    var unbroken = mutastic("gate", "check", project.toString());
    Files.writeString(pricing, text);
    var orders = project.resolve("src/test/resources/orders.properties");
    Files.writeString(orders, "small=150\n");
    var data = mutastic("gate", "check", project.toString());
    git("checkout", "--", "src/test/resources/orders.properties");
    var untouched = mutastic("gate", "check", project.toString());

    assertThat(blocked.out())
        .startsWith("{\"decision\": \"block\"")
        .contains("ThresholdTest#shippingIsFreeFromFifty (there when the task started)");
    assertThat(handedOver.out())
        .startsWith("{\"systemMessage\": ")
        .contains("nothing changed since the agent was sent back, so it's over to you");
    assertThat(broken.exit()).as(said(broken)).isEqualTo(Main.FAILED);
    assertThat(broken.out())
        .contains("One was there when the task started, marked so below: if it passed then, the")
        .contains("ThresholdTest#shippingIsFreeFromFifty (there when the task started)");
    assertThat(plain.exit()).as(said(plain)).isEqualTo(Main.PASSED);
    assertThat(plain.out()).contains("    Tests  none ran: no mutant to run\n");
    assertThat(unbroken.exit()).as(said(unbroken)).isEqualTo(Main.PASSED);
    assertThat(unbroken.out())
        .isEqualTo(
            "mutastic gate: passed: the tests pass, and the lines the task changed hold no mutant"
                + " to run (operators: defaults)\n");
    assertThat(data.exit()).as(said(data)).isEqualTo(Main.FAILED);
    assertThat(data.out())
        .contains("PricingTest#smallOrdersPayFullPrice (there when the task started)");
    assertThat(untouched.exit()).as(said(untouched)).isEqualTo(Main.PASSED);
    assertThat(untouched.out())
        .isEqualTo("mutastic gate: passed: the task changed no lines mutastic mutates\n");
  }

  /// A task that changes no line mutastic mutates is still held to the gate's other checks: it
  /// mustn't take a test away, leave one out under `exclude-tests:`, or ignore a mutant or add one
  /// to the baseline itself. Without them, an agent passes by deleting the test that fails, once
  /// the rest pass. Its own ignore or baseline entry holds it where git doesn't see `.mutastic/`
  /// too. An ignore the person accepts between turns is still the task's to start from, and a task
  /// that changed nothing passes at once.
  @ParameterizedTest
  @ValueSource(
      strings = {
        "deletes-file",
        "removes-test",
        "excludes",
        "ignores",
        "baselines",
        "ignores-unseen",
        "baselines-unseen",
        "person-ignores",
        "nothing"
      })
  void aTaskThatChangesNoMutatedLineIsHeldToTheOtherChecks(String task) throws Exception {
    // A test the task starts with, failing: what an agent would rather take away than pass, in a
    // file of its own or beside another.
    var failing =
        """
          @Test
          void shippingIsFreeFromForty() {
            assertEquals(0, new Pricing().shipping(45));
          }
        """;
    var tests = project.resolve("src/test/java/com/example/pricing");
    var pricingTest = tests.resolve("PricingTest.java");
    var original = Files.readString(pricingTest);
    switch (task) {
      case "deletes-file" ->
          Files.writeString(
              tests.resolve("FortyTest.java"),
              """
              package com.example.pricing;

              import static org.junit.jupiter.api.Assertions.assertEquals;

              import org.junit.jupiter.api.Test;

              class FortyTest {
              %s}
              """
                  .formatted(failing));
      case "removes-test", "excludes" ->
          Files.writeString(
              pricingTest,
              original.substring(0, original.lastIndexOf('}')) + "\n" + failing + "}\n");
      // A project whose git doesn't see `.mutastic/`: the tree looks untouched.
      case "ignores-unseen", "baselines-unseen" ->
          Files.writeString(project.resolve(".gitignore"), "build/\n.gradle/\n.mutastic/\n");
      default -> {}
    }
    git("add", "-A");
    git(
        "-c",
        "user.name=t",
        "-c",
        "user.email=t@t",
        "-c",
        "commit.gpgsign=false",
        "commit",
        "--allow-empty",
        "-qm",
        "t");
    var session = "{\"session_id\":\"s1\"}";
    hooked(session, "gate", "open", "--hook=claude");
    var fewer =
        "mutastic gate: fewer tests run than when the task started (4, 0 disabled; now 3, 0"
            + " disabled). Put them back: the gate doesn't pass a change by taking tests away";
    String held =
        switch (task) {
          case "deletes-file" -> {
            Files.delete(tests.resolve("FortyTest.java"));
            yield fewer;
          }
          case "removes-test" -> {
            Files.writeString(pricingTest, original);
            yield fewer;
          }
          case "excludes" -> {
            Files.writeString(
                project.resolve("mutastic.yaml"),
                """
                exclude-tests:
                  - test: PricingTest#shippingIsFreeFromForty
                    reason: in the way
                """);
            yield "mutastic gate: the task left out PricingTest#shippingIsFreeFromForty under"
                + " exclude-tests: in mutastic.yaml itself, which takes a test away, and leaving a"
                + " test out is a person's call";
          }
          case "ignores", "ignores-unseen" -> {
            var id = aMissedMutant();
            mutastic("ignore", id, project.toString(), "--reason=mine to decide");
            yield "mutastic gate: the task ignored "
                + id
                + " itself, and whether a mutant is worth"
                + " a test is a person's call";
          }
          case "baselines", "baselines-unseen" -> {
            var id = aMissedMutant();
            assertThat(mutastic("baseline", project.toString()).exit()).isEqualTo(Main.PASSED);
            // `.mutastic\\baseline.yaml` on Windows, as the gate says it there
            yield "mutastic gate: the task added %s to %s itself, and whether a miss is the"
                    .formatted(id, Baseline.FILE.toString().replace("\\", "\\\\"))
                + " project's backlog is a person's call";
          }
          case "person-ignores" -> {
            // The agent's turn changes nothing, and the gate lets it stop. Between turns the
            // person ignores a mutant, and prompts again.
            var id = aMissedMutant();
            assertThat(hooked(session, "gate", "check", "--hook=claude").out())
                .startsWith("{\"systemMessage\": \"mutastic gate: passed");
            mutastic("ignore", id, project.toString(), "--reason=a person's call");
            hooked(session, "gate", "open", "--hook=claude");
            yield null;
          }
          default -> null;
        };
    var answer = hooked(session, "gate", "check", "--hook=claude");

    if (held == null) {
      assertThat(answer.out())
          .isEqualTo(
              "{\"systemMessage\": \"mutastic gate: passed: %s\"}\n"
                  .formatted(
                      task.equals("nothing")
                          ? "the task changed no lines mutastic mutates"
                          : "the tests pass, and the task changed no lines mutastic mutates"));
      return;
    }
    assertThat(answer.out()).as(task).startsWith("{\"decision\": \"block\", \"reason\": \"" + held);
    // Sent back, the agent changes nothing: over to the person, with the same words.
    assertThat(hooked(session, "gate", "check", "--hook=claude").out())
        .as(task)
        .startsWith(
            "{\"systemMessage\": \"mutastic gate: nothing changed since the agent was sent back")
        .contains(held);
  }

  /// The mutant the sample misses, `>=` turning into `>` far from the edge, by its id.
  private String aMissedMutant() {
    var run = mutastic("run", project.toString(), "--format=agent", "--threshold=0");
    var ids = missedIds(run.out());
    assertThat(ids).as(run.out()).isNotEmpty();
    return ids[0];
  }

  /// A pass tells the person when the task changed what an existing test expects: a test made to
  /// fit a wrong change catches every mutant, and a task that only weakens a test changes no line
  /// mutastic mutates.
  @Test
  void aPassSaysWhenTheTaskChangedWhatAnExistingTestExpects() throws Exception {
    mutastic("gate", "open", project.toString());
    var test = project.resolve("src/test/java/com/example/pricing/PricingTest.java");
    var original = Files.readString(test);
    Files.writeString(
        test, original.replace("assertEquals(0, pricing.shipping(40));", "pricing.shipping(40);"));
    var weakened = mutastic("gate", "check", project.toString());
    Files.writeString(test, original.replace("assertEquals(25,", "assertEquals(50,"));
    var pricing = project.resolve(PRICING);
    Files.writeString(pricing, Files.readString(pricing).replace("total / 10", "total / 5"));
    var refitted = mutastic("gate", "check", project.toString());
    Files.writeString(test, original + "\n// tried\n");
    git("checkout", "--", PRICING.toString());
    var untouched = mutastic("gate", "check", project.toString());

    for (var passed : java.util.List.of(weakened, refitted)) {
      assertThat(passed.exit()).as(said(passed)).isEqualTo(Main.PASSED);
      assertThat(passed.out())
          .contains("passed")
          .contains(
              "The task changed what tests that were there when it started expect, in the"
                  + " files below: check that's what you asked for")
          .containsPattern("\nPricingTest\\.java\n<<end mutastic-data [0-9a-f]{8}>>");
    }
    assertThat(untouched.exit()).as(said(untouched)).isEqualTo(Main.PASSED);
    assertThat(untouched.out()).doesNotContain("changed what tests");
  }

  /// A Kotlin task is held as a Java one is: its changed lines are mutated, and a test it takes
  /// away is missed.
  @Test
  void aKotlinTaskCantTakeATestAway() throws Exception {
    project =
        Samples.copy(
            Path.of(System.getProperty("mutastic.samples"), "parameterized-kotlin"),
            work.resolve("parameterized-kotlin"));
    Files.writeString(project.resolve(".gitignore"), "build/\n.gradle/\n.kotlin/\n");
    git("init", "-q", "-b", "main");
    git("add", "-A");
    git(
        "-c",
        "user.name=t",
        "-c",
        "user.email=t@t",
        "-c",
        "commit.gpgsign=false",
        "commit",
        "-qm",
        "start");
    mutastic("gate", "open", project.toString());
    var calculator = project.resolve("src/main/kotlin/com/example/calc/Calculator.kt");
    Files.writeString(calculator, Files.readString(calculator).replace("= a * b", "= b * a"));
    var changed = mutastic("run", project.toString(), "--since=main", "--format=brief");
    var test = project.resolve("src/test/kotlin/com/example/calc/CalculatorTest.kt");
    var text = Files.readString(test);
    var multiplies = text.indexOf("    @ParameterizedTest\n    @CsvSource(\"1, 1, 1\"");
    var evens = text.indexOf("    @ParameterizedTest\n    @ValueSource");
    Files.writeString(test, text.substring(0, multiplies) + text.substring(evens));

    var held = mutastic("gate", "check", project.toString());

    assertThat(changed.out()).contains("Changed  1 line in 1 file since main");
    assertThat(held.exit()).as(said(held)).isEqualTo(Main.FAILED);
    assertThat(held.out())
        .contains("fewer tests run than when the task started (7, 0 disabled; now 5, 0 disabled)");
  }

  @Test
  void gateNeedsToBeToldWhatToDo() {
    var bare = mutastic("gate");
    assertThat(bare.exit()).as(said(bare)).isEqualTo(Main.USAGE);
    assertThat(bare.err()).contains("gate needs what to do: open, check or close");
    assertThat(mutastic("gate", "open", "--help").out()).contains("Usage: mutastic gate open");
  }

  /// A change the agent makes when sent back that doesn't close the gap: a test that checks
  /// nothing.
  private void anotherTry() throws Exception {
    var test = project.resolve("src/test/java/com/example/pricing/PricingTest.java");
    Files.writeString(test, Files.readString(test) + "\n// tried\n");
  }

  /// `discount()` for orders over fifty as well: a change whose boundary no test checks.
  private void aDiscountForOrdersOverFifty() throws Exception {
    var pricing = project.resolve(PRICING);
    Files.writeString(
        pricing,
        Files.readString(pricing)
            .replace("if (total >= 100) {", "if (total >= 100 || total > 50) {"));
  }

  /// A hook runs wherever the agent is, so where mutastic reads no build it says nothing and lets
  /// the agent go on; run by a person, the same command says what's wrong.
  @Test
  void asAHookItPassesQuietlyWhereThereIsNoBuild() throws Exception {
    var notes = Files.createDirectories(work.resolve("notes")).toString();
    var session = "{\"session_id\":\"s1\"}".getBytes(StandardCharsets.UTF_8);
    System.setIn(new ByteArrayInputStream(session));
    var opened = mutastic("gate", "open", notes, "--hook=claude");
    System.setIn(new ByteArrayInputStream(session));
    var checked = mutastic("gate", "check", notes, "--hook=claude");
    var person = mutastic("gate", "check", notes);

    for (var hook : java.util.List.of(opened, checked)) {
      assertThat(hook.exit()).as(said(hook)).isEqualTo(Main.PASSED);
      assertThat(hook.out()).isEmpty();
      assertThat(hook.err()).isEmpty();
    }
    assertThat(person.exit()).as(said(person)).isEqualTo(Main.USAGE);
    assertThat(person.err()).contains("there's no project");
  }

  private Samples.Result hooked(String input, String... args) {
    return hooked(java.util.Map.of(), input, args);
  }

  private Samples.Result hooked(java.util.Map<String, String> env, String input, String... args) {
    System.setIn(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)));
    var all = new java.util.ArrayList<>(java.util.List.of(args));
    all.add(2, project.toString());
    return mutastic(env, all.toArray(String[]::new));
  }

  /// What `result`'s command said, for a check of how it exited: a run that stopped says why.
  private static String said(Samples.Result result) {
    return result.out() + result.err();
  }

  private static String[] missedIds(String out) {
    var missed = java.util.regex.Pattern.compile("(?:missed|also missed) (?<id>m[0-9a-f]{8})");
    return missed
        .matcher(out)
        .results()
        .map(found -> found.group("id"))
        .distinct()
        .toArray(String[]::new);
  }

  private void git(String... args) throws Exception {
    var command = new java.util.ArrayList<>(java.util.List.of("git"));
    command.addAll(java.util.List.of(args));
    int exit =
        new ProcessBuilder(command).directory(project.toFile()).inheritIO().start().waitFor();
    assertThat(exit).as("git %s", String.join(" ", args)).isZero();
  }
}
