package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.AridRule;
import io.mutastic.api.BuiltIn;
import io.mutastic.api.Mutant;
import io.mutastic.api.Policy;
import io.mutastic.api.Rule;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/// `arid: only calls a method that only writes output`, in every shape javac writes: a call to a
/// method of the module's own whose body only writes output is arid, and so is what's worked out
/// only for it; a call to one that stores a field, calls other code of the module's, recurses,
/// throws or can be overridden, or that's given a value with a side effect, stays counted. The
/// fixture's methods say which by their names, and the claims are checked by running the mutants: a
/// skipped one changes nothing a test can read, and the counted ones that should be caught are.
class OutputMethodsTruthTest {
  private static final String CLASS = "wrappers.Wrapped";
  private static final String LOUDER = "wrappers.Wrapped$Louder";

  /// The operators that take a call away.
  private static final Set<BuiltIn> REMOVALS =
      Set.of(BuiltIn.REMOVE_VOID_CALL, BuiltIn.REMOVE_DISCARDED_CALL);

  private static final Set<String> SKIPS = Set.of(OutputMethods.CALLS, OutputMethods.FEEDS);

  @ParameterizedTest
  @CsvSource({
    "8, -g",
    "8, -g:none",
    "11, -g",
    "11, -g:none",
    "17, -g",
    "17, -g:none",
    "21, -g",
    "21, -g:none",
    "25, -g",
    "25, -g:none"
  })
  void aCallOfAMethodThatOnlyWritesOutputIsAridAndOthersAreCounted(String release, String debug)
      throws Exception {
    var found = found(compiled(release, debug), Policy.NONE);

    var only = callers(found, "only");
    assertThat(only.stream().map(Mutant::methodName).distinct()).hasSize(6);
    assertThat(only)
        .filteredOn(mutant -> REMOVALS.contains(mutant.operator()))
        .hasSize(6)
        .extracting(mutant -> mutant.skipped().orElse("counted"))
        .containsOnly(OutputMethods.CALLS);
    assertThat(only)
        .filteredOn(mutant -> mutant.skipped().equals(Optional.of(OutputMethods.FEEDS)))
        .extracting(Mutant::methodName)
        .contains("onlyChain", "onlyFinal");

    var kept = callers(found, "kept");
    assertThat(kept.stream().map(Mutant::methodName).distinct()).hasSize(7);
    assertThat(kept)
        .filteredOn(mutant -> mutant.skipped().filter(SKIPS::contains).isPresent())
        .extracting(OutputMethodsTruthTest::shown)
        .isEmpty();
    assertThat(kept)
        .filteredOn(mutant -> REMOVALS.contains(mutant.operator()))
        .filteredOn(mutant -> mutant.original().contains("Wrapped."))
        .extracting(Mutant::methodName)
        .containsExactlyInAnyOrder(
            "keptStore",
            "keptProjectCall",
            "keptRecursion",
            "keptOverridden",
            "keptSideEffect",
            "keptProjectArgument",
            "keptThrows");
  }

  /// A skipped mutant, the call taken away or a value only it's given changed, changes nothing a
  /// test can read: what the method gives back, the fields, the stream it's given.
  @ParameterizedTest
  @CsvSource({"8, -g:none", "11, -g", "17, -g:none", "21, -g", "25, -g"})
  void aSkippedOneChangesNothingATestCanRead(String release, String debug) throws Exception {
    var classes = compiled(release, debug);
    var skipped =
        callers(found(classes, Policy.NONE), "only").stream()
            .filter(mutant -> mutant.skipped().filter(SKIPS::contains).isPresent())
            .toList();
    assertThat(skipped.stream().map(Mutant::methodName).distinct()).hasSize(6);
    for (var mutant : skipped) {
      assertThat(seen(mutated(classes, mutant), CLASS, mutant.methodName()))
          .as(shown(mutant))
          .isEqualTo(seen(classes, CLASS, mutant.methodName()));
    }
  }

  /// The wrappers that do more are caught when their call is taken away: a field stored, the stream
  /// written through other code, an override run, an exception thrown.
  @ParameterizedTest
  @CsvSource({"8, -g:none", "11, -g", "17, -g:none", "21, -g", "25, -g"})
  void aCountedOneATestCanSeeChangesWhatItReads(String release, String debug) throws Exception {
    var classes = compiled(release, debug);
    var seenOn =
        Map.of(
            "keptStore", CLASS,
            "keptProjectCall", CLASS,
            "keptOverridden", LOUDER,
            "keptThrows", CLASS);
    var removed =
        callers(found(classes, Policy.NONE), "kept").stream()
            .filter(mutant -> seenOn.containsKey(mutant.methodName()))
            .filter(mutant -> REMOVALS.contains(mutant.operator()))
            .filter(mutant -> mutant.original().contains("Wrapped."))
            .toList();
    assertThat(removed).hasSize(4);
    for (var mutant : removed) {
      var on = seenOn.get(mutant.methodName());
      assertThat(seen(mutated(classes, mutant), on, mutant.methodName()))
          .as(shown(mutant))
          .isNotEqualTo(seen(classes, on, mutant.methodName()));
    }
  }

  /// `arid: [mutastic:output]` and `@DoMutate` bring them back, as the rule's other skips.
  @Test
  void theOutputRuleBringsThemBack() throws Exception {
    var classes = compiled("25", "-g");
    var skipped =
        found(classes, Policy.NONE).stream()
            .filter(mutant -> mutant.skipped().filter(SKIPS::contains).isPresent())
            .map(Mutant::id)
            .toList();
    assertThat(skipped).isNotEmpty();
    assertThat(AridRule.of(OutputMethods.CALLS)).contains(AridRule.OUTPUT);
    assertThat(AridRule.of(OutputMethods.FEEDS)).contains(AridRule.OUTPUT);

    var kept = new Rule(true, CLASS, "the log is our API", List.of("mutastic:output"));
    assertThat(found(classes, new Policy(List.of(kept), List.of())))
        .filteredOn(mutant -> skipped.contains(mutant.id()))
        .extracting(mutant -> mutant.skipped().orElse("counted"))
        .doesNotContain(OutputMethods.CALLS, OutputMethods.FEEDS);
  }

  /// Without the module, as when a class is read on its own, nothing is known to only write output,
  /// so nothing is skipped as such.
  @Test
  void aClassReadWithoutItsModuleSkipsNoCall() throws Exception {
    var classes = compiled("25", "-g");
    var model = model(classes, CLASS);

    assertThat(new Mutations(ClassFile.of(), all(Policy.NONE)).find(model))
        .filteredOn(mutant -> mutant.skipped().filter(SKIPS::contains).isPresent())
        .isEmpty();
  }

  /// Older kotlinc writes a string template as `Intrinsics.stringPlus(text, value)`, klaxon's
  /// `log("Token: $token")` into `log(s) { if (Debug.verbose) println("[Parser] $s") }`: text
  /// joined with a value's, as a builder's append is, in the method and in what the call is given.
  /// The class is written here as kotlinc wrote klaxon's, and only read.
  @Test
  void olderKotlincsStringPlusOnlyJoinsText() {
    var intrinsics = java.lang.constant.ClassDesc.of("kotlin.jvm.internal.Intrinsics");
    var string = java.lang.constant.ConstantDescs.CD_String;
    var object = java.lang.constant.ConstantDescs.CD_Object;
    var plus = java.lang.constant.MethodTypeDesc.of(string, string, object);
    var self = java.lang.constant.ClassDesc.of("klaxonlike.Parser");
    var logs =
        java.lang.constant.MethodTypeDesc.of(java.lang.constant.ConstantDescs.CD_void, string);
    var printStream = java.lang.constant.ClassDesc.of("java.io.PrintStream");
    var bytes =
        ClassFile.of()
            .build(
                self,
                parser ->
                    parser
                        .withFlags(java.lang.reflect.AccessFlag.FINAL)
                        .withMethodBody(
                            "log",
                            logs,
                            ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC,
                            code ->
                                code.getstatic(
                                        java.lang.constant.ClassDesc.of("java.lang.System"),
                                        "out",
                                        printStream)
                                    .ldc("[Parser] ")
                                    .aload(0)
                                    .invokestatic(intrinsics, "stringPlus", plus)
                                    .invokevirtual(
                                        printStream,
                                        "println",
                                        java.lang.constant.MethodTypeDesc.of(
                                            java.lang.constant.ConstantDescs.CD_void, object))
                                    .return_())
                        .withMethodBody(
                            "parse",
                            java.lang.constant.MethodTypeDesc.of(
                                java.lang.constant.ConstantDescs.CD_void, object),
                            ClassFile.ACC_STATIC,
                            code ->
                                code.ldc("Token: ")
                                    .aload(0)
                                    .invokestatic(intrinsics, "stringPlus", plus)
                                    .invokestatic(self, "log", logs)
                                    .return_()));
    var model = ClassFile.of().parse(bytes);
    var mutations = new Mutations(ClassFile.of(), all(Policy.NONE));
    mutations.prepare(List.of(model));

    assertThat(mutations.find(model))
        .filteredOn(mutant -> mutant.methodName().equals("parse"))
        .filteredOn(
            mutant ->
                REMOVALS.contains(mutant.operator())
                    || mutant.operator() == BuiltIn.STRING_CONSTANT)
        .extracting(mutant -> mutant.operator() + " " + mutant.skipped().orElse("counted"))
        .contains(
            BuiltIn.REMOVE_VOID_CALL + " " + OutputMethods.CALLS,
            BuiltIn.STRING_CONSTANT + " " + OutputMethods.FEEDS)
        .allSatisfy(each -> assertThat(each).doesNotEndWith("counted"));
  }

  private static List<Mutant> callers(List<Mutant> found, String prefix) {
    return found.stream().filter(mutant -> mutant.methodName().startsWith(prefix)).toList();
  }

  private static String shown(Mutant mutant) {
    return "%s %s %s %s %s"
        .formatted(
            mutant.methodName(),
            mutant.operator(),
            mutant.original(),
            mutant.replacement(),
            mutant.skipped().orElse("counted"));
  }

  /// What a test can read of the method, for each of a few values, on a fresh `type`: what it gives
  /// back or throws, `count` and `next`, and what the stream it's given shows. The console is
  /// caught, and isn't among it.
  private static List<Object> seen(Map<String, byte[]> classes, String type, String method)
      throws Exception {
    var loaded = Javac.loader(classes).loadClass(type);
    var wrapped = loaded.getClassLoader().loadClass(CLASS);
    var called = wrapped.getDeclaredMethod(method, int.class);
    called.setAccessible(true);
    var count = wrapped.getDeclaredField("count");
    count.setAccessible(true);
    var next = wrapped.getDeclaredField("next");
    next.setAccessible(true);
    var results = new ArrayList<Object>();
    var console = System.out;
    var errors = System.err;
    try (var quiet = new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8)) {
      System.setOut(quiet);
      System.setErr(quiet);
      for (int a : new int[] {-1, 0, 3}) {
        var given = new ByteArrayOutputStream();
        try (var stream = new PrintStream(given, true, StandardCharsets.UTF_8)) {
          var constructor = loaded.getDeclaredConstructor(PrintStream.class);
          constructor.setAccessible(true);
          var instance = constructor.newInstance(stream);
          results.add(invoked(called, instance, a));
          results.add(count.get(instance));
          results.add(next.get(instance));
        }
        results.add(given.toString(StandardCharsets.UTF_8));
      }
    } finally {
      System.setOut(console);
      System.setErr(errors);
    }
    return results;
  }

  private static Object invoked(java.lang.reflect.Method called, Object instance, int a)
      throws IllegalAccessException {
    try {
      return Objects.requireNonNull(called.invoke(instance, a));
    } catch (InvocationTargetException e) {
      return e.getCause().getClass().getName();
    }
  }

  private static Map<String, byte[]> mutated(Map<String, byte[]> classes, Mutant mutant)
      throws IOException {
    var changed = new HashMap<>(classes);
    changed.put(
        CLASS,
        new Mutations(ClassFile.of(), all(Policy.NONE)).apply(model(classes, CLASS), mutant));
    return changed;
  }

  private static ClassModel model(Map<String, byte[]> classes, String name) {
    return ClassFile.of().parse(Objects.requireNonNull(classes.get(name), name));
  }

  private static Map<String, byte[]> compiled(String release, String debug) throws IOException {
    var source =
        Javac.Source.read(ClaimFixture.ROOT.resolve("wrappers").resolve("Wrapped.java"), CLASS);
    return Javac.compile(List.of(source), List.of(), "--release", release, debug);
  }

  private static Policy all(Policy policy) {
    return policy.withOperators(List.of("all"), List.of());
  }

  /// Every mutant of the fixture's class, every operator's, with the module seen first, as a run
  /// sees it.
  private static List<Mutant> found(Map<String, byte[]> classes, Policy policy) {
    var mutations = new Mutations(ClassFile.of(), all(policy));
    mutations.prepare(Stream.of(CLASS, LOUDER).map(name -> model(classes, name)).toList());
    return mutations.find(model(classes, CLASS));
  }
}
