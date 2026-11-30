package io.mutastic.engine;

import static java.lang.constant.ConstantDescs.CD_int;
import static java.lang.constant.ConstantDescs.CD_long;
import static java.lang.constant.ConstantDescs.CD_void;

import io.mutastic.api.ClassMutator;
import io.mutastic.api.Mutant;
import io.mutastic.engine.kotlin.KotlinNames;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.MethodModel;
import java.lang.classfile.MethodTransform;
import java.lang.classfile.instruction.LineNumber;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.time.Duration;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/// The coverage pass: which tests reach which lines, what whole numbers they pass to each method,
/// and how long each test takes. It doubles as the baseline, since every test runs.
final class Coverage {
  /// What instrumented code calls: the worker's probes.
  static final ClassDesc WORKER_PROBES = ClassDesc.of("io.mutastic.worker.Probes");

  private static final MethodTypeDesc LINE = MethodTypeDesc.of(CD_void, CD_int);
  private static final MethodTypeDesc VALUE = MethodTypeDesc.of(CD_void, CD_int, CD_long);
  private static final MethodTypeDesc NONE = MethodTypeDesc.of(CD_void);

  /// One recorded parameter: whose, and its name in the source (or `arg0` without debug info).
  private record Parameter(String className, String method, String name) {}

  private final List<Parameter> parameters = new java.util.ArrayList<>();
  private final Map<String, Map<Integer, Set<Long>>> valuesByTest = new HashMap<>();

  private final ClassFile context;
  private final ClassDesc probes;
  private final Map<String, Integer> lineIds = new HashMap<>();
  private final Map<String, Set<Integer>> linesByTest = new HashMap<>();
  private int casesRan = -1;
  private int casesSkipped = -1;

  /// Each test's time, in the order the pass ran them: [#tests] is the full suite in its order.
  private final Map<String, Duration> durations = new java.util.LinkedHashMap<>();

  /// Lines the tests ran only while a class was loading: see [#onlyAtLoad].
  private final Set<Integer> onlyAtLoad = new HashSet<>();

  /// The tests the run's names (`--exclude-tests`) left out, as the worker says them.
  private final Set<String> leftOut = new java.util.LinkedHashSet<>();

  Coverage(ClassFile context) {
    this(context, WORKER_PROBES);
  }

  /// `probes` is the class instrumented code calls; tests pass their own stand-in.
  Coverage(ClassFile context, ClassDesc probes) {
    this.context = context;
    this.probes = probes;
  }

  /// The class with a probe at every line of every method that can have mutants, and its static
  /// initialiser saying when it starts and returns.
  byte[] instrument(ClassModel model) {
    return context.transformClass(
        model,
        (classBuilder, element) -> {
          if (element instanceof MethodModel method && method.code().isPresent()) {
            classBuilder.transformMethod(
                method,
                MethodTransform.transformingCode(probes(model, method, SourceMap.of(model))));
          } else {
            classBuilder.with(element);
          }
        });
  }

  /// The test cases the pass ran and skipped (see [CoveragePass#cases]).
  void recordCases(int ran, int skipped) {
    casesRan = ran;
    casesSkipped = skipped;
  }

  int casesRan() {
    return casesRan;
  }

  int casesSkipped() {
    return casesSkipped;
  }

  void recordTest(String test, Duration took) {
    durations.put(test, took);
  }

  /// A test the run's names left out of the pass, as the worker names it.
  void recordLeftOut(String test) {
    leftOut.add(test);
  }

  /// The tests the run's names left out of the pass.
  Set<String> leftOut() {
    return java.util.Collections.unmodifiableSet(leftOut);
  }

  /// The tests that ran in the pass, as the worker names them.
  Set<String> testsRun() {
    return java.util.Collections.unmodifiableSet(durations.keySet());
  }

  void recordLines(String test, Set<Integer> lines) {
    linesByTest.computeIfAbsent(test, ignored -> new HashSet<>()).addAll(lines);
  }

  void recordOnlyAtLoad(Set<Integer> lines) {
    onlyAtLoad.addAll(lines);
  }

  /// Whether the tests reach the mutant's line only while its class is loading: in a static
  /// initialiser, or a method only one calls. A mutant swapped into a class already loaded never
  /// runs there, so it needs the class loaded anew.
  boolean onlyAtLoad(Mutant mutant) {
    var lineId = lineIds.get(key(mutant));
    return lineId != null && onlyAtLoad.contains(lineId);
  }

  void recordValues(String test, int parameter, Set<Long> values) {
    valuesByTest
        .computeIfAbsent(test, ignored -> new HashMap<>())
        .computeIfAbsent(parameter, ignored -> new HashSet<>())
        .addAll(values);
  }

  /// The names of the mutant's method's whole-number parameters, in declaration order.
  List<String> parameterNames(Mutant mutant) {
    var method = mutant.methodName() + mutant.descriptor();
    return parameters.stream()
        .filter(
            parameter ->
                parameter.className().equals(mutant.className())
                    && parameter.method().equals(method))
        .map(Parameter::name)
        .toList();
  }

  /// The whole numbers `tests` passed to the mutant's method, by parameter name in declaration
  /// order: `total` → 50, 250. Empty for a method without whole-number parameters.
  Map<String, List<Long>> inputs(Mutant mutant, List<String> tests) {
    var method = mutant.methodName() + mutant.descriptor();
    var seen = new java.util.LinkedHashMap<String, java.util.TreeSet<Long>>();
    for (int id = 0; id < parameters.size(); id++) {
      var parameter = parameters.get(id);
      if (parameter.className().equals(mutant.className()) && parameter.method().equals(method)) {
        var values = seen.computeIfAbsent(parameter.name(), name -> new java.util.TreeSet<>());
        for (String test : tests) {
          values.addAll(valuesByTest.getOrDefault(test, Map.of()).getOrDefault(id, Set.of()));
        }
      }
    }
    var inputs = new java.util.LinkedHashMap<String, List<Long>>();
    seen.forEach(
        (name, values) -> {
          if (!values.isEmpty()) {
            inputs.put(name, List.copyOf(values));
          }
        });
    return inputs;
  }

  /// The methods `test` ran, as `com/example/Lottery#draw(Ljava/util/List;)Ljava/lang/String;`.
  Set<String> methodsRunBy(String test) {
    var ran = linesByTest.getOrDefault(test, Set.of());
    var methods = new java.util.TreeSet<String>();
    lineIds.forEach(
        (key, id) -> {
          if (ran.contains(id)) {
            methods.add(key.substring(0, key.lastIndexOf(':')));
          }
        });
    return methods;
  }

  /// Leaves `tests` out: no mutant runs them.
  void exclude(List<String> tests) {
    var classes = tests.stream().filter(TestIds::isClass).toList();
    java.util.function.Predicate<String> excluded =
        test ->
            tests.contains(test) || classes.stream().anyMatch(cls -> TestIds.inClass(test, cls));
    durations.keySet().removeIf(excluded);
    linesByTest.keySet().removeIf(excluded);
    valuesByTest.keySet().removeIf(excluded);
  }

  Duration timeOf(String test) {
    return durations.getOrDefault(test, Duration.ZERO);
  }

  /// Every test the pass timed.
  List<String> tests() {
    return List.copyOf(durations.keySet());
  }

  int testCount() {
    return durations.size();
  }

  /// Whether the classes have lines to record and no test recorded any: the tests ran, but the
  /// probes never did. A class without line numbers (compiled with `-g:none`) has none to record,
  /// so it shows nothing either way.
  boolean recordedNothing() {
    return !lineIds.isEmpty() && linesByTest.values().stream().allMatch(Set::isEmpty);
  }

  /// The tests that reach the mutant's line, fastest first, so a catch is found soonest. For a line
  /// run only at class load, only the test that loaded the class reached it, but every test that
  /// uses the class depends on what loading it did: those are the tests that reach any of its
  /// lines.
  List<String> coveringTests(Mutant mutant) {
    if (mutant.operator() instanceof ClassMutator mutator) {
      return mutator.reach() == ClassMutator.Reach.METHOD
          ? testsReaching(linesOf(mutant.className(), mutant.methodName() + mutant.descriptor()))
          : everyTestReachersFirst(mutant.className());
    }
    var lineId = lineIds.get(key(mutant));
    if (lineId == null) {
      return List.of();
    }
    return testsReaching(
        onlyAtLoad.contains(lineId) ? linesOf(mutant.className()) : Set.of(lineId));
  }

  /// Every test, those that reach a line of the class first, each set fastest first.
  private List<String> everyTestReachersFirst(String className) {
    var reachers = testsReaching(linesOf(className));
    var rest =
        durations.keySet().stream()
            .filter(test -> !reachers.contains(test))
            .sorted(fastestFirst())
            .toList();
    return java.util.stream.Stream.concat(reachers.stream(), rest.stream()).toList();
  }

  private List<String> testsReaching(Set<Integer> reaching) {
    return linesByTest.entrySet().stream()
        .filter(
            entry ->
                durations.containsKey(entry.getKey())
                    && entry.getValue().stream().anyMatch(reaching::contains))
        .map(Map.Entry::getKey)
        .sorted(fastestFirst())
        .toList();
  }

  private Comparator<String> fastestFirst() {
    return Comparator.comparing((String test) -> durations.get(test))
        .thenComparing(Comparator.naturalOrder());
  }

  private Set<Integer> linesOf(String className) {
    return linesOf(className, "");
  }

  /// The lines of the class, or of the method when `method` (with its descriptor) isn't empty.
  private Set<Integer> linesOf(String className, String method) {
    var prefix = className + "#" + method;
    var lines = new HashSet<Integer>();
    lineIds.forEach(
        (key, id) -> {
          if (key.startsWith(prefix)) {
            lines.add(id);
          }
        });
    return lines;
  }

  /// What every test took between them in the coverage pass: as long as a run with every class
  /// loaded anew should need, whichever tests it runs, as a test that shared a Spring context in
  /// the pass starts its own in that run.
  Duration timeOfEveryTest() {
    return timeOf(List.copyOf(durations.keySet()));
  }

  /// What these tests took between them in the coverage pass.
  Duration timeOf(List<String> tests) {
    return tests.stream()
        .map(test -> durations.getOrDefault(test, Duration.ZERO))
        .reduce(Duration.ZERO, Duration::plus);
  }

  /// The mutant's method, as [TestTimes] keeps the methods a test reached:
  /// `com/example/Pricing#discount(I)I`.
  static String methodKey(Mutant mutant) {
    return mutant.className() + "#" + mutant.methodName() + mutant.descriptor();
  }

  /// What the pass measured, for [TestTimes]: each line's covering tests' time between them, as
  /// [#coveringTests] finds them, a line run only at class load taking the time of the tests that
  /// reach any line of its class.
  TestTimes.Measured measured() {
    var keys = new HashMap<Integer, String>();
    lineIds.forEach((key, id) -> keys.put(id, key));
    var reached = new Reached();
    linesByTest.forEach(
        (test, ran) -> {
          var took = durations.get(test);
          if (took != null) {
            reached.by(took, ran.stream().map(keys::get).toList());
          }
        });
    onlyAtLoad.stream()
        .map(keys::get)
        .forEach(key -> reached.lines.put(key, reached.classTime(classOf(key))));
    var classes = new HashSet<String>();
    lineIds.keySet().forEach(key -> classes.add(classOf(key)));
    return new TestTimes.Measured(classes, reached.lines, reached.methods, timeOfEveryTest());
  }

  /// What the tests reached, added up as each is told: each line's and each class's tests' time
  /// between them, and the methods any of them ran.
  private static final class Reached {
    final Map<String, Duration> lines = new HashMap<>();
    final Set<String> methods = new HashSet<>();
    private final Map<String, Duration> classes = new HashMap<>();

    /// A test that took `took` and ran the lines with these keys.
    void by(Duration took, List<String> keys) {
      keys.forEach(key -> lines.merge(key, took, Duration::plus));
      keys.stream().map(Coverage::methodOf).distinct().forEach(methods::add);
      keys.stream()
          .map(Coverage::classOf)
          .distinct()
          .forEach(name -> classes.merge(name, took, Duration::plus));
    }

    /// What the tests that reach any line of the class took between them.
    Duration classTime(String className) {
      return classes.getOrDefault(className, Duration.ZERO);
    }
  }

  /// `com/example/Pricing#discount(I)I` of a line's key.
  private static String methodOf(String key) {
    return key.substring(0, key.lastIndexOf(':'));
  }

  /// `com/example/Pricing` of a line's key.
  private static String classOf(String key) {
    return key.substring(0, key.indexOf('#'));
  }

  private CodeTransform probes(ClassModel model, MethodModel method, SourceMap lines) {
    var methodKey = method.methodName().stringValue() + method.methodType().stringValue();
    var recorded = wholeNumberParameters(model.thisClass().asInternalName(), method, methodKey);
    boolean initialiser = method.methodName().equalsString("<clinit>");
    return new CodeTransform() {
      @Override
      public void atStart(CodeBuilder builder) {
        if (initialiser) {
          builder.invokestatic(probes, "loading", NONE);
        }
        passParameterValues(builder, recorded);
      }

      @Override
      public void accept(CodeBuilder builder, CodeElement element) {
        if (initialiser && element instanceof ReturnInstruction) {
          builder.invokestatic(probes, "loaded", NONE);
        }
        builder.with(element);
        if (element instanceof LineNumber lineNumber) {
          builder.loadConstant(lineIdOf(model, methodKey, lines, lineNumber.line()));
          builder.invokestatic(probes, "line", LINE);
        }
      }
    };
  }

  /// The id of a line of the class file, by where the line really is.
  private int lineIdOf(ClassModel model, String methodKey, SourceMap lines, int line) {
    return lineId(key(model.thisClass().asInternalName(), methodKey, place(model, lines, line)));
  }

  /// Passes each recorded parameter's value to the probes, widened to a `long`.
  private void passParameterValues(CodeBuilder builder, List<int[]> recorded) {
    for (int[] parameter : recorded) { // {id, slot, 1 if long}
      builder.loadConstant(parameter[0]);
      if (parameter[2] == 1) {
        builder.lload(parameter[1]);
      } else {
        builder.iload(parameter[1]).i2l();
      }
      builder.invokestatic(probes, "value", VALUE);
    }
  }

  /// The method's `int`, `long`, `short`, `byte` and `char` parameters, each as {id, slot, 1 if
  /// long}. Booleans are left out: two values tell nothing an input list would.
  private List<int[]> wholeNumberParameters(
      String className, MethodModel method, String methodKey) {
    var names = parameterNames(method);
    var recorded = new java.util.ArrayList<int[]>();
    int slot = method.flags().has(java.lang.reflect.AccessFlag.STATIC) ? 0 : 1;
    var types = method.methodTypeSymbol().parameterList();
    for (int index = 0; index < types.size(); index++) {
      var descriptor = types.get(index).descriptorString();
      if ("IJSBC".contains(descriptor) && descriptor.length() == 1) {
        var parameter =
            new Parameter(
                className,
                methodKey,
                KotlinNames.parameter(names.getOrDefault(slot, "arg" + index)));
        int id = parameters.indexOf(parameter);
        if (id < 0) {
          parameters.add(parameter);
          id = parameters.size() - 1;
        }
        recorded.add(new int[] {id, slot, descriptor.equals("J") ? 1 : 0});
      }
      slot += descriptor.equals("J") || descriptor.equals("D") ? 2 : 1;
    }
    return recorded;
  }

  /// Names from the LocalVariableTable, which javac writes unless debug info is off.
  private static Map<Integer, String> parameterNames(MethodModel method) {
    var names = new HashMap<Integer, String>();
    method
        .code()
        .flatMap(code -> code.findAttribute(java.lang.classfile.Attributes.localVariableTable()))
        .ifPresent(
            table ->
                table.localVariables().stream()
                    .filter(variable -> variable.startPc() == 0)
                    .forEach(
                        variable -> names.put(variable.slot(), variable.name().stringValue())));
    return names;
  }

  private int lineId(String key) {
    return lineIds.computeIfAbsent(key, ignored -> lineIds.size());
  }

  /// Keyed by method as well as line: a record's header line holds its constructor, accessors and
  /// generated methods, so a test that only constructs one would otherwise "cover" them all.
  static String key(Mutant mutant) {
    var file = mutant.inlinedFrom().map(path -> path + "@").orElse("");
    return key(mutant.className(), mutant.methodName() + mutant.descriptor(), file + mutant.line());
  }

  private static String key(String className, String method, String place) {
    return className + "#" + method + ":" + place;
  }

  /// A line of the class file as a mutant on it says it: where kotlinc's map says it really is.
  private static String place(ClassModel model, SourceMap lines, int line) {
    return lines
        .copied(line)
        .map(
            place ->
                InlinedCode.otherFile(place, model).map(file -> file + "@").orElse("")
                    + place.line())
        .orElse(String.valueOf(line));
  }
}
