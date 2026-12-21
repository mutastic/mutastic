package io.mutastic.engine; // shard check

import static java.util.Objects.requireNonNull; // shard check

import io.mutastic.api.BuiltIn; // shard check
import io.mutastic.api.ClassMutator; // shard check
import io.mutastic.api.Filter; // shard check
import io.mutastic.api.Mutant; // shard check
import io.mutastic.api.Mutator; // shard check
import io.mutastic.api.Operator; // shard check
import io.mutastic.api.Policy; // shard check
import io.mutastic.api.Project; // shard check
import io.mutastic.api.Rule; // shard check
import io.mutastic.api.Skip; // shard check
import io.mutastic.engine.kotlin.Compose; // shard check
import io.mutastic.engine.kotlin.Coroutines; // shard check
import io.mutastic.engine.kotlin.KotlinChecks; // shard check
import io.mutastic.engine.kotlin.KotlinDefaults; // shard check
import io.mutastic.engine.kotlin.KotlinGenerated; // shard check
import io.mutastic.engine.kotlin.KotlinNames; // shard check
import java.lang.classfile.ClassFile; // shard check
import java.lang.classfile.ClassModel; // shard check
import java.lang.classfile.ClassTransform; // shard check
import java.lang.classfile.CodeBuilder; // shard check
import java.lang.classfile.CodeElement; // shard check
import java.lang.classfile.CodeTransform; // shard check
import java.lang.classfile.Instruction; // shard check
import java.lang.classfile.MethodModel; // shard check
import java.lang.classfile.Opcode; // shard check
import java.lang.classfile.TypeKind; // shard check
import java.lang.classfile.attribute.RuntimeInvisibleTypeAnnotationsAttribute; // shard check
import java.lang.classfile.attribute.RuntimeVisibleTypeAnnotationsAttribute; // shard check
import java.lang.classfile.instruction.BranchInstruction; // shard check
import java.lang.classfile.instruction.ConstantInstruction; // shard check
import java.lang.classfile.instruction.ExceptionCatch; // shard check
import java.lang.classfile.instruction.FieldInstruction; // shard check
import java.lang.classfile.instruction.IncrementInstruction; // shard check
import java.lang.classfile.instruction.InvokeDynamicInstruction; // shard check
import java.lang.classfile.instruction.InvokeInstruction; // shard check
import java.lang.classfile.instruction.LabelTarget; // shard check
import java.lang.classfile.instruction.LineNumber; // shard check
import java.lang.classfile.instruction.LocalVariable; // shard check
import java.lang.classfile.instruction.LocalVariableType; // shard check
import java.lang.classfile.instruction.OperatorInstruction; // shard check
import java.lang.classfile.instruction.ReturnInstruction; // shard check
import java.lang.classfile.instruction.StoreInstruction; // shard check
import java.lang.reflect.AccessFlag; // shard check
import java.util.ArrayList; // shard check
import java.util.HashMap; // shard check
import java.util.HashSet; // shard check
import java.util.List; // shard check
import java.util.Map; // shard check
import java.util.Optional; // shard check
import java.util.Set; // shard check
import java.util.regex.Pattern; // shard check
import java.util.stream.Collectors; // shard check
import org.jspecify.annotations.Nullable; // shard check

/// Finds the mutants in a class and applies one at a time, with only `java.lang.classfile`.
final class Mutations { // shard check
  /// mutastic's own operators whose mutants are verified as a plugin's are: each is built to load,
  /// but on what another compiler writes, or what a method here doesn't foresee, the mutant is
  /// skipped rather than stopping the run.
  private static final Set<Operator> VERIFIED =
      Set.of(
          BuiltIn.REMOVE_ASSIGNMENT, // shard check
          BuiltIn.OMIT_CALL, // shard check
          BuiltIn.SWAP_ARGUMENTS, // shard check
          BuiltIn.NULL_PARAMETER, // shard check
          BuiltIn.DROP_VARARG, // shard check
          BuiltIn.REMOVE_SWITCH_ARM, // shard check
          BuiltIn.REPLACE_BODY, // shard check
          BuiltIn.DROP_CATCH_TYPE, // shard check
          BuiltIn.REMOVE_THROW, // shard check
          BuiltIn.STRING_CONSTANT, // shard check
          BuiltIn.REGEX_CONSTANT); // shard check

  /// mutastic's own operators on an instruction that isn't a site of the other kinds, which can't
  /// be counted in with them without moving their ids.
  private static final Set<Operator> ON_ANY_INSTRUCTION =
      Set.of(
          BuiltIn.REMOVE_ASSIGNMENT, // shard check
          BuiltIn.REMOVE_FIELD_WRITE, // shard check
          BuiltIn.NULL_PARAMETER, // shard check
          BuiltIn.FLIP_INCREMENT, // shard check
          BuiltIn.CONSTANT_VALUE, // shard check
          BuiltIn.BOOLEAN_CONSTANT, // shard check
          BuiltIn.REMOVE_SWITCH_ARM, // shard check
          BuiltIn.REPLACE_BODY, // shard check
          BuiltIn.DROP_CATCH_TYPE, // shard check
          BuiltIn.REMOVE_THROW, // shard check
          BuiltIn.STRING_CONSTANT, // shard check
          BuiltIn.REGEX_CONSTANT); // shard check

  private final ClassFile context; // shard check
  private final Policy policy; // shard check
  private final Supertypes supertypes; // shard check

  private static final String NULL_PARAMETER = "null parameter"; // shard check

  /// What [Operands] calls a local the class file has no name for, `local1`, alone or in a longer
  /// text: `local1.held`.
  private static final Pattern UNNAMED_LOCAL = Pattern.compile("\\blocal(?<slot>\\d+)\\b"); // shard check

  /// The operators this run uses on what's in a method, as the policy chooses.
  private final List<Operator> operators; // shard check

  private final AnnotatedSkips annotated = new AnnotatedSkips(); // shard check

  /// The filters that judge code arid or the like, built in first, then the project's own; the
  /// first with a reason decides.
  private final List<Filter> judges; // shard check

  /// The module's classes by internal name, once [#prepare] has seen them.
  private Map<String, ClassModel> module = Map.of(); // shard check

  /// The module's methods that only write output, once [#prepare] has seen them.
  private OutputMethods outputMethods = OutputMethods.NONE; // shard check

  /// Finds the mutants of the operators that change a class as a whole.
  private final WholeClasses wholeClasses; // shard check

  /// Judges an inline function's own body, by what the tests' classes hold as well as the module's.
  private final InlineBodies inlineBodies = new InlineBodies(); // shard check

  /// Whether each class read verifies as it is, by identity: asked once per class, not per mutant.
  private final Map<ClassModel, Boolean> verifiesAsItIs =
      java.util.Collections.synchronizedMap(new java.util.IdentityHashMap<>()); // shard check

  Mutations(ClassFile context) { // shard check
    this(context, Policy.NONE); // shard check
  } // shard check

  /// What can't be found among the JDK's classes isn't known to be anything.
  Mutations(ClassFile context, Policy policy) { // shard check
    this(context, policy, Supertypes.in(ClassLoader.getPlatformClassLoader())); // shard check
  } // shard check

  Mutations(ClassFile context, Policy policy, Supertypes supertypes) { // shard check
    this.context = context; // shard check
    this.policy = policy; // shard check
    this.supertypes = supertypes; // shard check
    var chosen = OperatorSet.active(policy); // shard check
    this.operators =
        chosen.stream().filter(operator -> !(operator instanceof ClassMutator)).toList(); // shard check
    var all =
        new ArrayList<Filter>(
            List.of(
                new KotlinGenerated(), // shard check
                new LombokEquals(), // shard check
                inlineBodies, // shard check
                new TrivialAccessors(), // shard check
                new DebugRepresentations(this::keptDebugRepresentation))); // shard check
    all.addAll(policy.filters()); // shard check
    this.judges = List.copyOf(all); // shard check
    this.wholeClasses = new WholeClasses(chosen, this::decidedByTheProject); // shard check
  } // shard check

  List<Mutant> find(ClassModel model) { // shard check
    var mutants = new ArrayList<Mutant>(); // shard check
    var threads = ThreadSettings.Facts.of(model); // shard check
    for (MethodModel method : model.methods()) { // shard check
      var here = operatorsIn(model, method); // shard check
      if (!here.isEmpty()) { // shard check
        method
            .code() // shard check
            .ifPresent(code -> { // shard check
              var scan = scan(new Scanned(model, threads), method, code, here); // shard check
              var found = scan.mutants(); // before its twin keys, which it finds
              var made = viable(model, located(model, method, mergeFinallyCopies(found, code))); // shard check
              mutants.addAll(Twins.marked(made, scan.twinKeys())); // shard check
            }); // shard check
      } // shard check
    } // shard check
    mutants.addAll(viable(model, wholeClasses.find(model))); // shard check
    return mutants; // shard check
  } // shard check

  /// The class a method's in, and what it shows of how it treats its threads.
  private record Scanned(ClassModel model, ThreadSettings.Facts threads) {} // shard check

  private MethodScan scan(
      Scanned scanned, // shard check
      MethodModel method, // shard check
      java.lang.classfile.CodeModel code, // shard check
      List<Operator> here) { // shard check
    var model = scanned.model(); // shard check
    return new MethodScan(
        model, // shard check
        method, // shard check
        code.elementList(), // shard check
        new Judged(filtered(model, method), kept(model, method), judges), // shard check
        here, // shard check
        new Wrappers(module), // shard check
        supertypes, // shard check
        module, // shard check
        scanned.threads(), // shard check
        outputRules(), // shard check
        outputMethods); // shard check
  } // shard check

  /// The project's `output:` rules: its own calls that only write output.
  private List<Rule> outputRules() { // shard check
    return policy.rules().stream().filter(rule -> rule.kind() == Rule.Kind.OUTPUT).toList(); // shard check
  } // shard check

  /// The mutants at where their code really is, and those in code copied in from outside the module
  /// skipped. After `finally`'s copies are merged, which goes by the class file's own line numbers:
  /// two lines of a loop kotlinc copied in may be the same line of the source, and aren't copies.
  private List<Mutant> located(ClassModel model, MethodModel method, List<Mutant> found) { // shard check
    return InlinedCode.located(model, method, module.keySet(), found); // shard check
  } // shard check

  /// The operators that change this method: all of them in code the user wrote, and in a
  /// constructor or static initialiser only a regular expression's, as a `Pattern` is usually a
  /// field, and left out of those it would have next to nothing to change.
  private List<Operator> operatorsIn(ClassModel model, MethodModel method) { // shard check
    if (mutable(model, method)) { // shard check
      return operators; // shard check
    } // shard check
    return method.methodName().stringValue().startsWith("<") // shard check
            && operators.contains(BuiltIn.REGEX_CONSTANT) // shard check
        ? List.of(BuiltIn.REGEX_CONSTANT) // shard check
        : List.of(); // shard check
  } // shard check

  /// The mutants, with any of a plugin's or rules file's that wouldn't load skipped as unviable:
  /// mutastic's own operators are built to verify, and are checked only as each runs ([#applied]),
  /// but a rule can't know every call it will meet. A removed assignment is checked too: javac's
  /// table of variables says it has a value, but another compiler's might not be so exact.
  private List<Mutant> viable(ClassModel model, List<Mutant> found) { // shard check
    var checked = new ArrayList<Mutant>(found.size()); // shard check
    for (Mutant mutant : found) { // shard check
      var unviable =
          (isAdded(mutant.operator()) || VERIFIED.contains(mutant.operator())) // shard check
                  && mutant.skipped().isEmpty() // shard check
              ? whyUnviable(model, mutant) // shard check
              : Optional.<String>empty(); // shard check
      checked.add(unviable.map(why -> mutant.skippedFor("unviable: " + why)).orElse(mutant)); // shard check
    } // shard check
    return checked; // shard check
  } // shard check

  /// Why the mutant's class wouldn't load, if it wouldn't: for a ghost, which proves nothing then.
  Optional<String> unviable(ClassModel model, Mutant mutant) { // shard check
    return whyUnviable(model, mutant); // shard check
  } // shard check

  private static boolean isAdded(Operator operator) { // shard check
    return operator instanceof Mutator || operator instanceof ClassMutator; // shard check
  } // shard check

  /// Why the mutated class wouldn't load, if it wouldn't: its stack maps can't be built, or it
  /// doesn't verify.
  private Optional<String> whyUnviable(ClassModel model, Mutant mutant) { // shard check
    try { // shard check
      var errors = verify(mutatedForVerifying(model, mutant)); // shard check
      return errors.isEmpty() // shard check
          ? Optional.empty() // shard check
          : Optional.of(firstLine(errors.getFirst().getMessage())); // shard check
    } catch (IllegalArgumentException | IllegalStateException e) { // shard check
      return Optional.of(firstLine(e.getMessage())); // shard check
    } // shard check
  } // shard check

  private static String firstLine(@Nullable String message) { // shard check
    return String.valueOf(message).lines().findFirst().orElse("doesn't verify"); // shard check
  } // shard check

  /// Lets the filters see the whole module, before any of its mutants are found.
  void prepare(java.util.Collection<ClassModel> module) { // shard check
    var classes = List.copyOf(module); // shard check
    this.module =
        classes.stream() // shard check
            .collect(Collectors.toMap(model -> model.thisClass().asInternalName(), model -> model)); // shard check
    judges.forEach(filter -> filter.prepare(classes)); // shard check
    this.outputMethods = new OutputMethods(this.module, outputRules()); // shard check
  } // shard check

  /// Tells the operators that change a class as a whole of the project, before any of its classes,
  /// and the annotations where its sources are.
  void prepareFor(Project project) { // shard check
    annotated.prepareFor(project); // shard check
    inlineBodies.prepareFor(project); // shard check
    wholeClasses.prepareFor(project); // shard check
  } // shard check

  /// What the project itself says of a member of `model`: an annotation on the code, or a rule in
  /// `mutastic.yaml`. The filters aren't asked: they judge code, and a trivial getter is arid for
  /// what it runs, not for the annotation on it.
  private Optional<String> decidedByTheProject(ClassModel model, ClassMutator.Member member) { // shard check
    var method =
        model.methods().stream() // shard check
            .filter(candidate ->
                candidate.methodName().equalsString(member.name()) // shard check
                    && candidate.methodType().equalsString(member.descriptor())) // shard check
            .findFirst(); // shard check
    var annotation =
        method.isPresent() // shard check
            ? annotated.skip(model, method.get()) // shard check
            : annotated.skipClass(model, member.name()); // shard check
    return annotation
        .or(() ->
            method.isPresent() // shard check
                ? skippedByRule(model, method.get()) // shard check
                : skippedByRule(model, member.name())) // shard check
        .map(Skip::toString); // shard check
  } // shard check

  /// Why the method's mutants shouldn't run, if they shouldn't. Most specific first: an annotation
  /// on the code, then a rule in `mutastic.yaml`, then the filters. `@DoMutate` or a `mutate:` rule
  /// keeps code a filter would call arid, never code that is generated or equivalent.
  private Optional<String> filtered(ClassModel model, MethodModel method) { // shard check
    var decided = annotated.skip(model, method).or(() -> skippedByRule(model, method)); // shard check
    if (decided.isPresent()) { // shard check
      return decided.map(Skip::toString); // shard check
    } // shard check
    var kept = kept(model, method); // shard check
    return judges.stream() // shard check
        .map(filter -> filter.skip(model, method)) // shard check
        .flatMap(Optional::stream) // shard check
        .map(Skip::toString) // shard check
        .filter(reason -> !kept.keeps(reason)) // shard check
        .findFirst(); // shard check
  } // shard check

  /// A `skip:` rule's, unless the code itself says `@DoMutate`.
  private Optional<Skip> skippedByRule(ClassModel model, MethodModel method) { // shard check
    if (Annotations.has(model, method, "DoMutate")) { // shard check
      return Optional.empty(); // shard check
    } // shard check
    return skippedByRule(model, method.methodName().stringValue()); // shard check
  } // shard check

  private Optional<Skip> skippedByRule(ClassModel model, String member) { // shard check
    return rule(model, member, false) // shard check
        .map(rule ->
            new Skip(Skip.Kind.USER, "%s (rule `%s`)".formatted(rule.reason(), rule.written()))); // shard check
  } // shard check

  /// What the project keeps of the method's mutants where mutastic would call them arid: a whole
  /// method a filter judges, or one site in it, a log call or a wait. Every arid skip, or only the
  /// rules an `arid:` list names, of `@DoMutate` and of every `mutate:` rule that covers it.
  private KeptArid kept(ClassModel model, MethodModel method) { // shard check
    var kept =
        Annotations.find(model, method, Set.of("DoMutate")) // shard check
            .map(found -> KeptArid.of(found.arid())) // shard check
            .orElse(KeptArid.NONE); // shard check
    var className = model.thisClass().asInternalName().replace('/', '.'); // shard check
    var member = method.methodName().stringValue(); // shard check
    for (var rule : policy.rules()) { // shard check
      if (rule.mutate() && rule.covers(className, member)) { // shard check
        kept = kept.and(KeptArid.of(rule.arid())); // shard check
      } // shard check
    } // shard check
    return kept; // shard check
  } // shard check

  /// Whether the project keeps the method's `toString()` or `hashCode()`, or a helper of theirs.
  private boolean keptDebugRepresentation(ClassModel model, MethodModel method) { // shard check
    return kept(model, method).keeps(io.mutastic.api.AridRule.DEBUG_REPRESENTATIONS); // shard check
  } // shard check

  private Optional<Rule> rule(ClassModel model, String member, boolean mutate) { // shard check
    var className = model.thisClass().asInternalName().replace('/', '.'); // shard check
    return policy.rules().stream() // shard check
        .filter(rule -> (mutate ? rule.mutate() : rule.skip()) && rule.covers(className, member)) // shard check
        .findFirst(); // shard check
  } // shard check

  /// What's decided for a whole method before its code is walked: the filters' reason, if any, what
  /// the project keeps of arid skips, and the filters, for what each says of one mutant.
  private record Judged(Optional<String> filtered, KeptArid kept, List<Filter> judges) {} // shard check

  /// Walks one method's code in order, counting its sites and finding the mutants at each. A skip
  /// the code itself shows (generated, equivalent) comes before a filter's.
  private static final class MethodScan { // shard check
    private final ClassModel model; // shard check
    private final MethodModel method; // shard check
    private final List<CodeElement> code; // shard check
    private final Map<Integer, String> resourceCloses; // shard check
    private final Set<Integer> cleanups; // shard check
    private final Set<Integer> nonNullChecks; // shard check
    private final Set<Integer> coroutineMachinery; // shard check
    private final Set<Integer> composeMachinery; // shard check
    private final Set<Integer> defaultStandIns; // shard check
    private final Operands operands; // shard check
    private final Stores stores; // shard check
    private final OutputCalls outputs; // shard check
    private final Map<Integer, String> outputMethodCalls; // shard check
    private final Optional<String> filtered; // shard check
    private final KeptArid kept; // shard check

    /// The filters, for what each says of one mutant.
    private final List<Filter> judges; // shard check

    private final List<Operator> operators; // shard check
    private final Wrappers wrappers; // shard check
    private final Supertypes supertypes; // shard check
    private final ThreadSettings threads; // shard check

    /// The module's classes by internal name: empty until [Mutations#prepare] has seen them.
    private final Map<String, ClassModel> module; // shard check

    private final Set<Integer> stringSwitchLines = new HashSet<>(); // shard check
    private final List<Mutant> mutants = new ArrayList<>(); // shard check

    /// What each mutant found does, by id, for [Twins]: only those of a shape twins are known in,
    /// once [#mutants] has found them.
    private final Map<String, Set<String>> twinKeys = new HashMap<>(); // shard check

    private int line = -1; // shard check
    private int ordinal; // shard check
    private int callOrdinal; // shard check
    private int index; // shard check
    private @Nullable Instruction previous; // shard check

    /// Which of the operands of the instruction being scanned are the method's inputs.
    private List<String> workedOnInputs = List.of(); // shard check

    MethodScan(
        ClassModel model, // shard check
        MethodModel method, // shard check
        List<CodeElement> code, // shard check
        Judged judged, // shard check
        List<Operator> operators, // shard check
        Wrappers wrappers, // shard check
        Supertypes supertypes, // shard check
        Map<String, ClassModel> module, // shard check
        ThreadSettings.Facts threads, // shard check
        List<Rule> outputRules, // shard check
        OutputMethods outputMethods) { // shard check
      this.model = model; // shard check
      this.module = module; // shard check
      this.wrappers = wrappers; // shard check
      this.supertypes = supertypes; // shard check
      this.method = method; // shard check
      this.code = code; // shard check
      this.filtered = judged.filtered(); // shard check
      this.kept = judged.kept(); // shard check
      this.judges = judged.judges(); // shard check
      this.operators = operators; // shard check
      this.resourceCloses = TryWithResources.closes(model, code); // shard check
      this.cleanups = LombokCode.cleanups(code); // shard check
      this.nonNullChecks = LombokCode.nonNullChecks(model, method, code); // shard check
      this.coroutineMachinery = Coroutines.machinery(model, method, code); // shard check
      boolean kotlin = KotlinGenerated.isKotlin(model); // shard check
      this.composeMachinery = kotlin ? Compose.machinery(method, code) : Set.of(); // shard check
      this.defaultStandIns = kotlin ? KotlinDefaults.places(code) : Set.of(); // shard check
      this.operands = method.code().map(Operands::new).orElseThrow(); // shard check
      this.stores = new Stores(code); // shard check
      this.outputs = new OutputCalls(code, method, outputRules, module); // shard check
      this.outputMethodCalls = outputMethods.in(code, method); // shard check
      this.threads = new ThreadSettings(code, threads); // shard check
    } // shard check

    Map<String, Set<String>> twinKeys() { // shard check
      return twinKeys; // shard check
    } // shard check

    List<Mutant> mutants() { // shard check
      for (int at = 0; at < code.size(); at++) { // shard check
        switch (code.get(at)) { // shard check
          case LineNumber lineNumber -> line = lineNumber.line(); // shard check
          case LabelTarget _ -> { // shard check
            previous = null; // a jump lands here: the instruction before isn't the only way in
            operands.jumpTarget(); // shard check
          } // shard check
          case Instruction instruction -> scan(instruction, at); // shard check
          default -> {} // shard check
        } // shard check
      } // shard check
      return mutants; // shard check
    } // shard check

    private void scan(Instruction instruction, int at) { // shard check
      var workedOn = operandsOf(instruction, at); // shard check
      workedOnInputs = inputsOf(workedOn, at); // shard check
      if (isSwitch(instruction) && isCall(previous, "java/lang/String", "hashCode")) { // shard check
        stringSwitchLines.add(line); // javac's switch on a String: hashCode, then equals
      } // shard check
      var found = new ArrayList<Found>(); // shard check
      for (Operator operator : operators) { // shard check
        switch (operator) { // shard check
          case io.mutastic.api.BuiltIn builtIn -> builtInChanges(builtIn, instruction, at, found); // shard check
          case Mutator mutator -> addedChanges(mutator, instruction, at, found); // shard check
          case ClassMutator _ ->
              throw new IllegalStateException("changes a class as a whole: see WholeClasses"); // shard check
        } // shard check
      } // shard check
      found.forEach(each -> add(each, instruction, at, workedOn)); // shard check
      if (instruction instanceof InvokeInstruction) { // shard check
        callOrdinal++; // shard check
      } else if (isSite(instruction)) { // shard check
        ordinal++; // shard check
      } // shard check
      index++; // shard check
      previous = instruction; // shard check
    } // shard check

    /// The mutant of a change found, and what it does, for [Twins].
    private void add(Found found, Instruction instruction, int at, List<String> workedOn) { // shard check
      var mutant = mutant(found, instruction, at, workedOn); // shard check
      mutants.add(mutant); // shard check
      var keys = Twins.keys(code, at, found.operator(), found.label()); // shard check
      if (!keys.isEmpty()) { // shard check
        twinKeys.computeIfAbsent(mutant.id(), id -> new HashSet<>()).addAll(keys); // shard check
      } // shard check
    } // shard check

    /// Which of `workedOn` are the method's inputs, as they're named there: none for a for-each
    /// loop's test, which compares what javac made.
    private List<String> inputsOf(List<String> workedOn, int at) { // shard check
      if (ArrayForEach.arraySlot(code, at).isPresent()) { // shard check
        return List.of(); // shard check
      } // shard check
      var inputs =
          KotlinGenerated.isKotlin(model) // shard check
              ? KotlinNames.operands(operands.inputs()) // shard check
              : operands.inputs(); // shard check
      return inputs.stream().filter(workedOn::contains).toList(); // shard check
    } // shard check

    /// What the instruction works on, as the source names it.
    private List<String> operandsOf(Instruction instruction, int at) { // shard check
      var found = operands.of(instruction); // shard check
      // A for-each loop's test compares two locals javac made: the loop is what the source has.
      var array = ArrayForEach.arraySlot(code, at); // shard check
      if (array.isPresent()) { // shard check
        return List.of(ArrayForEach.operand(operands.storedIn(array.getAsInt()))); // shard check
      } // shard check
      return KotlinGenerated.isKotlin(model) ? KotlinNames.operands(found) : found; // shard check
    } // shard check

    /// One change an operator makes at the instruction: its site, counted as the operator counts
    /// them, and its label.
    private record Found(
        Operator operator, int site, String label, Optional<String> skippedByOperator, int line) { // shard check
      /// A change on the line the scan has reached.
      Found(Operator operator, int site, String label, Optional<String> skippedByOperator) { // shard check
        this(operator, site, label, skippedByOperator, -1); // shard check
      } // shard check
    } // shard check

    private void builtInChanges(
        io.mutastic.api.BuiltIn builtIn, Instruction instruction, int at, List<Found> found) { // shard check
      switch (builtIn) { // shard check
        case RETURN_VALUE -> returnChanges(instruction, at, found); // shard check
        case BOUNDARY, COMPARISON, OTHER_COMPARISON -> { // shard check
          for (Mutator.Change change : Comparisons.changes(builtIn, code, at)) { // shard check
            found.add(new Found(builtIn, ordinal, change.label(), change.skipped())); // shard check
          } // shard check
        } // shard check
        case LOGICAL_CONNECTOR ->
            addIf(
                Connectors.at(code, at).isPresent(), // shard check
                new Found(builtIn, ordinal, Connectors.SWAPPED, Optional.empty()), // shard check
                found); // shard check
        case REMOVE_DISCARDED_CALL, OMIT_CALL, SWAP_ARGUMENTS, DROP_VARARG ->
            callChange(builtIn, instruction, at, found); // shard check
        case NULL_PARAMETER -> parameterChanges(found); // shard check
        case REMOVE_ASSIGNMENT -> assignmentChange(at, found); // shard check
        case REMOVE_FIELD_WRITE -> fieldWriteChange(instruction, found); // shard check
        default -> instructionChanges(builtIn, instruction, at, found); // shard check
      } // shard check
    } // shard check

    /// A call operator that reads the code around the call.
    private void callChange(BuiltIn builtIn, Instruction instruction, int at, List<Found> found) { // shard check
      switch (builtIn) { // shard check
        case REMOVE_DISCARDED_CALL ->
            addIf(
                isDiscarded(code, at), // shard check
                new Found(builtIn, callOrdinal, "remove call", Optional.empty()), // shard check
                found); // shard check
        case OMIT_CALL -> omittedCall(instruction, at, found); // shard check
        case SWAP_ARGUMENTS -> swappedArguments(at, found); // shard check
        default ->
            addIf(
                DroppedElement.at(code, at), // shard check
                new Found(builtIn, callOrdinal, DroppedElement.DROP, Optional.empty()), // shard check
                found); // shard check
      } // shard check
    } // shard check

    private static void addIf(boolean applies, Found change, List<Found> found) { // shard check
      if (applies) { // shard check
        found.add(change); // shard check
      } // shard check
    } // shard check

    private void swappedArguments(int at, List<Found> found) { // shard check
      SwappedArguments.at(code, at) // shard check
          .ifPresent(change ->
              found.add(
                  new Found(
                      BuiltIn.SWAP_ARGUMENTS, callOrdinal, change.label(), change.skipped()))); // shard check
    } // shard check

    /// A call that only wraps a value, unless its result is thrown away: taking away one of those
    /// is [BuiltIn#REMOVE_DISCARDED_CALL]'s change.
    private void omittedCall(Instruction instruction, int at, List<Found> found) { // shard check
      if (instruction instanceof InvokeInstruction call && !isDiscarded(code, at)) { // shard check
        wrappers
            .change(model, call) // shard check
            .ifPresent(change ->
                found.add(new Found(BuiltIn.OMIT_CALL, callOrdinal, change, Optional.empty()))); // shard check
      } // shard check
    } // shard check

    /// Each parameter holding an object, at the method's first instruction, unless nothing reads
    /// the value it comes in with. The label holds the slot, for [MutantTransform#atStart].
    private void parameterChanges(List<Found> found) { // shard check
      if (index == 0) { // shard check
        for (var parameter : stores.objectParameters(method)) { // shard check
          found.add(
              new Found(
                  BuiltIn.NULL_PARAMETER, // shard check
                  index, // shard check
                  "%s %d %s".formatted(NULL_PARAMETER, parameter.slot(), parameter.name()), // shard check
                  stores.parameterIsRead(parameter.slot()) // shard check
                      ? Optional.empty() // shard check
                      : Optional.of("equivalent: nothing reads the value it comes in with"))); // shard check
        } // shard check
      } // shard check
    } // shard check

    /// An assignment to a variable that has a value already, unless nothing reads the new one.
    private void assignmentChange(int at, List<Found> found) { // shard check
      stores
          .reassigned(at) // shard check
          .ifPresent(name ->
              found.add(
                  new Found(
                      BuiltIn.REMOVE_ASSIGNMENT, // shard check
                      index, // shard check
                      "remove assignment to " + name, // shard check
                      stores.valueIsRead(at) // shard check
                          ? Optional.empty() // shard check
                          : Optional.of("equivalent: nothing reads the value it's given")))); // shard check
    } // shard check

    private void fieldWriteChange(Instruction instruction, List<Found> found) { // shard check
      if (instruction instanceof FieldInstruction field && isFieldWrite(field)) { // shard check
        var label = "remove write to " + field.name().stringValue(); // shard check
        found.add(new Found(BuiltIn.REMOVE_FIELD_WRITE, index, label, Optional.empty())); // shard check
      } // shard check
    } // shard check

    /// An operator whose change is one instruction's, on its own kind of instruction.
    private void instructionChanges(
        io.mutastic.api.BuiltIn builtIn, Instruction instruction, int at, List<Found> found) { // shard check
      switch (builtIn) { // shard check
        case FLIP_INCREMENT -> incrementChange(instruction, at, found); // shard check
        case CONSTANT_VALUE -> { // shard check
          for (Mutator.Change change : new Constants(code, stores, method).changes(at)) { // shard check
            found.add(new Found(builtIn, index, change.label(), change.skipped())); // shard check
          } // shard check
        } // shard check
        case KEEP_OPERAND -> { // shard check
          for (String label : Arithmetic.operandsKept(code, at)) { // shard check
            found.add(new Found(builtIn, ordinal, label, Optional.empty())); // shard check
          } // shard check
        } // shard check
        case BITWISE -> { // shard check
          for (String label : Bitwise.changes(code, at)) { // shard check
            found.add(new Found(builtIn, ordinal, label, Optional.empty())); // shard check
          } // shard check
        } // shard check
        default -> wholeCodeChanges(builtIn, instruction, at, found); // shard check
      } // shard check
    } // shard check

    /// An operator that reads more of the method than the code just around its site.
    private void wholeCodeChanges(
        BuiltIn builtIn, Instruction instruction, int at, List<Found> found) { // shard check
      switch (builtIn) { // shard check
        case REPLACE_BODY -> bodyChanges(found); // shard check
        case STRING_CONSTANT ->
            addChanges(builtIn, TextConstants.strings(at, stores, supertypes, outputs), found); // shard check
        case REGEX_CONSTANT -> addChanges(builtIn, TextConstants.regexes(code, at), found); // shard check
        case BOOLEAN_CONSTANT ->
            addChanges(builtIn, BooleanConstants.change(code, at, stores).stream().toList(), found); // shard check
        case DROP_CATCH_TYPE -> { // shard check
          for (String label : Exceptions.droppedCatches(code, at)) { // shard check
            found.add(new Found(builtIn, index, label, Optional.empty())); // shard check
          } // shard check
        } // shard check
        case REMOVE_THROW -> addChanges(builtIn, Exceptions.removedThrow(code, at, stores), found); // shard check
        case REMOVE_SWITCH_ARM -> { // shard check
          for (var arm : SwitchArms.at(code, at)) { // shard check
            found.add(new Found(builtIn, index, arm.label(), arm.skipped(), arm.line())); // shard check
          } // shard check
        } // shard check
        default -> siteChanges(builtIn, instruction, found); // shard check
      } // shard check
    } // shard check

    private void addChanges(BuiltIn builtIn, List<Mutator.Change> changes, List<Found> found) { // shard check
      for (Mutator.Change change : changes) { // shard check
        found.add(new Found(builtIn, index, change.label(), change.skipped())); // shard check
      } // shard check
    } // shard check

    /// The whole method's changes, once, at its first instruction.
    private void bodyChanges(List<Found> found) { // shard check
      if (index == 0) { // shard check
        for (Mutator.Change change : MethodBodies.changes(model, method, code)) { // shard check
          found.add(new Found(BuiltIn.REPLACE_BODY, index, change.label(), change.skipped())); // shard check
        } // shard check
      } // shard check
    } // shard check

    /// A step of a source variable the other way, unless nothing reads what it leaves. A step of
    /// `0` has no other way, and `-32768` has no `32768` to become; the table of local variables
    /// says what's a variable, so an enhanced `for`'s own index isn't one.
    private void incrementChange(Instruction instruction, int at, List<Found> found) { // shard check
      if (instruction instanceof IncrementInstruction step && Arithmetic.flips(step)) { // shard check
        stores
            .variableAt(step.slot(), at) // shard check
            .ifPresent(name ->
                found.add(
                    new Found(
                        BuiltIn.FLIP_INCREMENT, // shard check
                        index, // shard check
                        Arithmetic.flipped(name, step), // shard check
                        stores.slotIsRead(step.slot(), at) // shard check
                            ? Optional.empty() // shard check
                            : Optional.of("equivalent: nothing reads the value it leaves")))); // shard check
      } // shard check
    } // shard check

    /// An operator that swaps one instruction for another, or removes a call, whatever's around it.
    private void siteChanges(
        io.mutastic.api.BuiltIn builtIn, Instruction instruction, List<Found> found) { // shard check
      boolean call = instruction instanceof InvokeInstruction; // shard check
      if ((call || isSite(instruction)) && builtIn.onCalls() == call) { // shard check
        for (String label : Operators.replacements(builtIn, instruction)) { // shard check
          found.add(new Found(builtIn, call ? callOrdinal : ordinal, label, Optional.empty())); // shard check
        } // shard check
      } // shard check
    } // shard check

    /// A return's changes, which depend on the method's type and the code just before it.
    private void returnChanges(Instruction instruction, int at, List<Found> found) { // shard check
      if (instruction instanceof ReturnInstruction returning
          && returning.typeKind() != TypeKind.VOID) { // shard check
        var returned = method.methodTypeSymbol().returnType(); // shard check
        for (Mutator.Change change : ReturnValues.changes(model, returned, code, at)) { // shard check
          found.add(new Found(BuiltIn.RETURN_VALUE, ordinal, change.label(), change.skipped())); // shard check
        } // shard check
      } // shard check
    } // shard check

    /// A plugin's or rules file's operator: a call operator at a call, counted as calls are; any
    /// other at every instruction, counted in order.
    private void addedChanges(Mutator mutator, Instruction instruction, int at, List<Found> found) { // shard check
      boolean call = instruction instanceof InvokeInstruction; // shard check
      if (mutator.onCalls() && !call) { // shard check
        return; // shard check
      } // shard check
      var place = new Mutator.Site(model, method, code, at, instruction); // shard check
      for (Mutator.Change change : mutator.changes(place)) { // shard check
        found.add(
            new Found(
                mutator, // shard check
                mutator.onCalls() ? callOrdinal : index, // shard check
                change.label(), // shard check
                change.skipped())); // shard check
      } // shard check
    } // shard check

    private Mutant mutant(Found found, Instruction instruction, int at, List<String> workedOn) { // shard check
      var operator = found.operator(); // shard check
      var skipped = skipped(found, instruction, at, workedOn); // shard check
      var mutant =
          new Mutant(
              model.thisClass().asInternalName(), // shard check
              method.methodName().stringValue(), // shard check
              method.methodType().stringValue(), // shard check
              found.site(), // shard check
              found.line() >= 0 ? found.line() : line, // shard check
              operator, // shard check
              // A handler's first instruction isn't what changes, and differs between finally's
              // copies.
              operator == BuiltIn.DROP_CATCH_TYPE ? "catch" : describe(instruction), // shard check
              found.label(), // shard check
              skipped, // shard check
              List.of(), // shard check
              workedOn, // shard check
              Optional.empty(), // shard check
              workedOnInputs); // shard check
      return skipped.isPresent() ? mutant : judged(mutant, instruction, at); // shard check
    } // shard check

    /// The mutant, skipped when a filter says so of it alone ([Filter#skipMutant]) and the project
    /// doesn't keep it: the first filter with a reason the project doesn't keep decides.
    private Mutant judged(Mutant mutant, Instruction instruction, int at) { // shard check
      var site = new Mutator.Site(model, method, code, at, instruction); // shard check
      for (Filter filter : judges) { // shard check
        var reason = filter.skipMutant(site, mutant).map(skip -> reasonOf(filter, skip, mutant)); // shard check
        if (reason.isPresent() && !kept.keeps(reason.get())) { // shard check
          return mutant.skippedFor(reason.get()); // shard check
        } // shard check
      } // shard check
      return mutant; // shard check
    } // shard check

    /// `user: only feeds a log line`: a skip says why, or the run stops.
    private static String reasonOf(Filter filter, Skip skip, Mutant mutant) { // shard check
      if (skip.reason().isBlank()) { // shard check
        throw new Engine.SkipWithoutReason(filter.id(), mutant.id()); // shard check
      } // shard check
      return skip.toString(); // shard check
    } // shard check

    /// Why a mutant shouldn't run, if it shouldn't: code the compiler or Lombok wrote, then what
    /// the code shows, then the filters'. In code the project keeps (`@DoMutate`, a `mutate:` rule)
    /// an arid reason doesn't count, and the next reason, if any, does.
    private Optional<String> skipped(
        Found found, Instruction instruction, int at, List<String> workedOn) { // shard check
      var closing =
          Optional.ofNullable(resourceCloses.get(at)) // shard check
              .or(() -> cleanups.contains(at) ? Optional.of(LombokCode.CLEANUP) : Optional.empty()); // shard check
      if (closing.isPresent()) { // shard check
        return closing; // shard check
      } // shard check
      return java.util.stream.Stream.<java.util.function.Supplier<Optional<String>>>of(
              () -> machinery(found.operator(), at), // shard check
              found::skippedByOperator, // shard check
              () -> stringSwitch(instruction), // shard check
              () -> outputs.reason(at), // shard check
              () -> KotlinChecks.reason(code, at), // shard check
              () -> aroundTheSite(found, at), // shard check
              () ->
                  ImpliedOr.reason(
                      found.operator(), found.label(), new ImpliedOr.Site(model, code, at)), // shard check
              () -> GuardedEdge.reason(found.operator(), found.label(), code, at), // shard check
              () -> claimed(found, at, workedOn), // shard check
              () -> filteredHere(at)) // shard check
          .map(java.util.function.Supplier::get) // shard check
          .flatMap(Optional::stream) // shard check
          .filter(reason -> !kept.keeps(reason)) // shard check
          .findFirst(); // shard check
    } // shard check

    /// What the code around the site shows: a capacity, a wait, a thread's settings, a gatherer's
    /// size, a log line, a call of a method that only writes output.
    private Optional<String> aroundTheSite(Found found, int at) { // shard check
      return SiteSkips.reason(found.operator(), found.label(), code, at) // shard check
          .or(() -> threads.reason(found.operator(), found.label(), at)) // shard check
          .or(() -> GathererSizes.reason(found.operator(), found.label(), code, at)) // shard check
          .or(() -> LoggedValues.reason(found.operator(), at, stores, outputs)) // shard check
          .or(() -> OutputMethods.reason(found.operator(), outputMethodCalls.get(at))); // shard check
    } // shard check

    /// The filters' reason, but for a `@NonNull` check in a member Lombok wrote: the person asked
    /// for that check, so being generated doesn't skip it. Their own skip still does.
    private Optional<String> filteredHere(int at) { // shard check
      return nonNullChecks.contains(at) // shard check
          ? filtered.filter(reason -> !reason.startsWith("generated:")) // shard check
          : filtered; // shard check
    } // shard check

    /// A comparison's change that differs only below zero, of a value the code says isn't.
    private Optional<String> claimed(Found found, int at, List<String> workedOn) { // shard check
      var site = new ClaimedNonNegative.Site(model, method, code, at, this::classNamed); // shard check
      // What reads a local the class file has no name for is unnamed.
      var value = workedOn.stream().findFirst().filter(name -> !UNNAMED_LOCAL.matcher(name).find()); // shard check
      return ClaimedNonNegative.reason(found.operator(), found.label(), site, value); // shard check
    } // shard check

    /// The class being scanned, or another of the module's, by internal name.
    private Optional<ClassModel> classNamed(String name) { // shard check
      return name.equals(model.thisClass().asInternalName()) // shard check
          ? Optional.of(model) // shard check
          : Optional.ofNullable(module.get(name)); // shard check
    } // shard check

    /// javac's hashing in a `switch` on a `String`.
    private Optional<String> stringSwitch(Instruction instruction) { // shard check
      return instruction instanceof BranchInstruction
              && stringSwitchLines.contains(line) // shard check
              && isCall(previous, "java/lang/String", "equals") // shard check
          ? Optional.of("generated: part of a switch on a String") // shard check
          : Optional.empty(); // shard check
    } // shard check

    private Optional<String> machinery(Operator operator, int at) { // shard check
      if (Coroutines.changes(operator, coroutineMachinery, at)) { // shard check
        return Optional.of(Coroutines.REASON); // shard check
      } // shard check
      if (Coroutines.changes(operator, composeMachinery, at)) { // shard check
        return Optional.of(Compose.REASON); // shard check
      } // shard check
      return Coroutines.changes(operator, defaultStandIns, at) // shard check
          ? Optional.of(KotlinDefaults.REASON) // shard check
          : Optional.empty(); // shard check
    } // shard check
  } // shard check

  /// The class with exactly one instruction changed. `CodeBuilder` regenerates the stack maps.
  byte[] apply(ClassModel model, Mutant mutant) { // shard check
    if (mutant.operator() instanceof ClassMutator mutator) { // shard check
      return WholeClasses.apply(model, mutant, mutator); // shard check
    } // shard check
    return context.transformClass(model, changing(model, mutant)); // shard check
  } // shard check

  /// The mutant's class `bytes` with a probe: a call to the worker's `Probes.reached()` as the
  /// mutated method starts, or as each method of a whole-class mutant does, so a run can tell
  /// whether any test ran the mutated code (decision 71). A constructor may call it before its
  /// `super(…)`, as it touches nothing of the object.
  byte[] probed(byte[] bytes, Mutant mutant) { // shard check
    boolean whole = mutant.operator() instanceof ClassMutator; // shard check
    var probe =
        java.lang.classfile.ClassTransform.transformingMethodBodies(
            method -> whole || isMethodOf(mutant, method), // shard check
            java.lang.classfile.CodeTransform.ofStateful(ProbeFirst::new)); // shard check
    return context.transformClass(context.parse(bytes), probe); // shard check
  } // shard check

  /// A method's code with the probe before its first instruction.
  private static final class ProbeFirst implements java.lang.classfile.CodeTransform { // shard check
    private static final java.lang.constant.MethodTypeDesc NONE =
        java.lang.constant.MethodTypeDesc.of(java.lang.constant.ConstantDescs.CD_void); // shard check

    private boolean probed; // shard check

    @Override
    public void accept(
        java.lang.classfile.CodeBuilder builder, java.lang.classfile.CodeElement element) { // shard check
      if (!probed) { // shard check
        builder.invokestatic(Coverage.WORKER_PROBES, "reached", NONE); // shard check
        probed = true; // shard check
      } // shard check
      builder.with(element); // shard check
    } // shard check
  } // shard check

  /// A mutant's class, as it would load, or why it wouldn't.
  sealed interface Applied { // shard check
    /// The mutated class, which verifies. Not a record: its bytes are an array.
    final class Loads implements Applied { // shard check
      private final byte[] bytes; // shard check

      Loads(byte[] bytes) { // shard check
        this.bytes = bytes; // shard check
      } // shard check

      byte[] bytes() { // shard check
        return bytes; // shard check
      } // shard check
    } // shard check

    /// Why the mutated class wouldn't load, as the JDK's verifier says it.
    record Unviable(String why) implements Applied {} // shard check
  } // shard check

  /// The mutant's class, checked to load. One of mutastic's own operators that makes a class the
  /// JVM would reject has a bug, but on code its author didn't foresee (another compiler's) the
  /// mutant proves nothing either way: it's withdrawn as unviable, and the run goes on.
  Applied applied(ClassModel model, Mutant mutant) { // shard check
    String why; // shard check
    try { // shard check
      var bytes = apply(model, mutant); // shard check
      var errors = verify(bytes); // shard check
      if (errors.isEmpty()) { // shard check
        return new Applied.Loads(bytes); // shard check
      } // shard check
      why = firstLine(errors.getFirst().getMessage()); // shard check
    } catch (IllegalArgumentException | IllegalStateException e) { // shard check
      why = firstLine(e.getMessage()); // shard check
    } // shard check
    return new Applied.Unviable(mutantsFault(model, mutant, why)); // shard check
  } // shard check

  /// Why the mutant wouldn't load, if it wouldn't, for a mutant about to run that has no need of
  /// its class: only the mutated method is verified.
  Optional<String> unviableToRun(ClassModel model, Mutant mutant) { // shard check
    return whyUnviable(model, mutant).map(why -> mutantsFault(model, mutant, why)); // shard check
  } // shard check

  /// `why`, once it's sure the mutant is what doesn't load: the class as built does. When it
  /// doesn't either (a supertype mutastic can't find), the fault is in how mutastic reads the
  /// project, and withdrawing every mutant of the class would hide it: the run stops instead.
  private String mutantsFault(ClassModel model, Mutant mutant, String why) { // shard check
    if (!verifiesAsItIs(model)) { // shard check
      throw new IllegalStateException(
          "mutant " + mutant.id() + " doesn't verify, nor does its class as built: " + why); // shard check
    } // shard check
    return why; // shard check
  } // shard check

  /// The mutated class, for verifying: with only the mutated method in it, when the class as it is
  /// verifies. A method's verifying depends on its own code and the class hierarchy, never on the
  /// other methods, so what it says of the mutant is the same, and verifying a class costs a pass
  /// over every method in it: for each mutant that's checked, in a class of fifty methods, fifty
  /// times the work.
  private byte[] mutatedForVerifying(ClassModel model, Mutant mutant) { // shard check
    if (mutant.operator() instanceof ClassMutator || !verifiesAsItIs(model)) { // shard check
      return apply(model, mutant); // shard check
    } // shard check
    var alone =
        ClassTransform.dropping(
            element -> element instanceof MethodModel method && !isMethodOf(mutant, method)); // shard check
    return context.transformClass(model, alone.andThen(changing(model, mutant))); // shard check
  } // shard check

  private boolean verifiesAsItIs(ClassModel model) { // shard check
    return verifiesAsItIs.computeIfAbsent(model, this::verifies); // shard check
  } // shard check

  private boolean verifies(ClassModel model) { // shard check
    try { // shard check
      return context.verify(model).isEmpty(); // shard check
    } catch (IllegalArgumentException e) { // shard check
      return false; // shard check
    } // shard check
  } // shard check

  private ClassTransform changing(ClassModel model, Mutant mutant) { // shard check
    var targets =
        mutant.operator() == BuiltIn.LOGICAL_CONNECTOR
            ? connectorTargets(model, mutant) // shard check
            : List.<Optional<java.lang.classfile.Label>>of(); // shard check
    var handlers =
        mutant.operator() == BuiltIn.DROP_CATCH_TYPE
            ? handlersChanged(model, mutant) // shard check
            : Set.<java.lang.classfile.Label>of(); // shard check
    var transform = CodeTransform.ofStateful(() -> new MutantTransform(mutant, targets, handlers)); // shard check
    return ClassTransform.transformingMethodBodies(method -> isMethodOf(mutant, method), transform); // shard check
  } // shard check

  /// The handlers that start a dropped `catch` type's sites.
  private static Set<java.lang.classfile.Label> handlersChanged(ClassModel model, Mutant mutant) { // shard check
    var handlers = new HashSet<java.lang.classfile.Label>(); // shard check
    for (MethodModel method : model.methods()) { // shard check
      if (isMethodOf(mutant, method)) { // shard check
        var code = method.code().orElseThrow().elementList(); // shard check
        var sites = new SiteCounter(); // shard check
        for (int at = 0; at < code.size(); at++) { // shard check
          if (code.get(at) instanceof Instruction instruction
              && sites.changedBy(mutant, instruction)) { // shard check
            handlers.addAll(Exceptions.handlersAt(code, at)); // shard check
          } // shard check
        } // shard check
      } // shard check
    } // shard check
    return handlers; // shard check
  } // shard check

  /// Where each of a connector mutant's first jumps goes instead, site by site: the second's
  /// target, when the first jumped to just past it; empty when both jumped to one place, and the
  /// first now jumps to just past the second.
  private static List<Optional<java.lang.classfile.Label>> connectorTargets(
      ClassModel model, Mutant mutant) { // shard check
    var targets = new ArrayList<Optional<java.lang.classfile.Label>>(); // shard check
    for (MethodModel method : model.methods()) { // shard check
      if (isMethodOf(mutant, method)) { // shard check
        var code = method.code().orElseThrow().elementList(); // shard check
        var sites = new SiteCounter(); // shard check
        for (int at = 0; at < code.size(); at++) { // shard check
          if (code.get(at) instanceof Instruction instruction
              && sites.changedBy(mutant, instruction)) { // shard check
            var pair = Connectors.at(code, at).orElseThrow(); // shard check
            var second = (BranchInstruction) code.get(pair.second()); // shard check
            targets.add(pair.oneTarget() ? Optional.empty() : Optional.of(second.target())); // shard check
          } // shard check
        } // shard check
      } // shard check
    } // shard check
    return targets; // shard check
  } // shard check

  /// Copies a method's code with the mutant's sites changed.
  private static final class MutantTransform implements CodeTransform { // shard check
    private final Mutant mutant; // shard check
    private final SiteCounter sites = new SiteCounter(); // shard check
    private final List<Optional<java.lang.classfile.Label>> connectorTargets; // shard check
    private final Set<java.lang.classfile.Label> catchHandlers; // shard check
    private int connectorsChanged; // shard check

    /// A label to bind just after the next jump: where a connector's first jump now goes.
    private java.lang.classfile.@Nullable Label pastTheSecond; // shard check

    MutantTransform(
        Mutant mutant, // shard check
        List<Optional<java.lang.classfile.Label>> connectorTargets, // shard check
        Set<java.lang.classfile.Label> catchHandlers) { // shard check
      this.mutant = mutant; // shard check
      this.connectorTargets = connectorTargets; // shard check
      this.catchHandlers = catchHandlers; // shard check
    } // shard check

    @Override
    public void accept(CodeBuilder builder, CodeElement element) { // shard check
      // A mutant can leave code dead (a negated loop condition). The ClassFile API patches dead
      // code and shrinks max_locals, but the debug table still names the dead locals, and the JVM
      // rejects the class with a ClassFormatError that verification doesn't catch. Mutants run
      // without local-variable debug info; line numbers stay.
      //
      // Type annotations in the code (JSpecify's `@Nullable` on a local) say where each annotated
      // local lives by bytecode offset, which the API doesn't move when a mutant changes the
      // code's length: they'd point past the end, and the class wouldn't load. They go too.
      if (isOffsetBound(element) || isLeftOut(element)) { // shard check
        return; // shard check
      } // shard check
      if (element instanceof Instruction instruction
          && !leavesInstructions(mutant.operator()) // shard check
          && sites.changedBy(mutant, instruction)) { // shard check
        if (mutant.operator() == BuiltIn.LOGICAL_CONNECTOR) { // shard check
          swapConnector(builder, (BranchInstruction) instruction); // shard check
        } else { // shard check
          emit(builder, instruction, mutant); // shard check
        } // shard check
        return; // shard check
      } // shard check
      builder.with(element); // shard check
      if (pastTheSecond != null && element instanceof BranchInstruction) { // shard check
        builder.labelBinding(pastTheSecond); // shard check
        pastTheSecond = null; // shard check
      } // shard check
    } // shard check

    /// A replaced body's code, which atStart has written instead, or a dropped `catch` type's
    /// entry.
    private boolean isLeftOut(CodeElement element) { // shard check
      return mutant.operator() == BuiltIn.REPLACE_BODY
          || (element instanceof ExceptionCatch entry
              && Exceptions.drops(entry, catchHandlers, mutant.replacement())); // shard check
    } // shard check

    /// Whether its change isn't to the instruction at its site: a `null` written at the start, or
    /// an entry out of the exception table.
    private static boolean leavesInstructions(Operator operator) { // shard check
      return operator == BuiltIn.NULL_PARAMETER || operator == BuiltIn.DROP_CATCH_TYPE; // shard check
    } // shard check

    private static boolean isOffsetBound(CodeElement element) { // shard check
      return element instanceof LocalVariable
          || element instanceof LocalVariableType
          || element instanceof RuntimeVisibleTypeAnnotationsAttribute
          || element instanceof RuntimeInvisibleTypeAnnotationsAttribute; // shard check
    } // shard check

    /// A parameter's `null` goes before everything, a label included: a loop that starts the method
    /// jumps back past it.
    @Override
    public void atStart(CodeBuilder builder) { // shard check
      if (mutant.operator() == BuiltIn.NULL_PARAMETER) { // shard check
        var slot = mutant.replacement().substring(NULL_PARAMETER.length() + 1).split(" ", 2)[0]; // shard check
        builder.aconst_null().astore(Integer.parseInt(slot)); // shard check
      } else if (mutant.operator() == BuiltIn.REPLACE_BODY) { // shard check
        var returned = java.lang.constant.MethodTypeDesc.ofDescriptor(mutant.descriptor()); // shard check
        MethodBodies.write(builder, returned.returnType(), mutant.replacement()); // shard check
      } // shard check
    } // shard check

    /// The first test's jump the other way round, to the second's target or to just past it.
    private void swapConnector(CodeBuilder builder, BranchInstruction first) { // shard check
      var target = connectorTargets.get(connectorsChanged++); // shard check
      var to = target.orElseGet(builder::newLabel); // shard check
      if (target.isEmpty()) { // shard check
        pastTheSecond = to; // shard check
      } // shard check
      builder.with(BranchInstruction.of(Connectors.negated(first.opcode()), to)); // shard check
    } // shard check
  } // shard check

  /// Counts a method's sites as its code is walked, each kind on its own, as a mutant's ordinal
  /// does: instruction sites, call sites, and for a plugin's instruction operator every
  /// instruction.
  private static final class SiteCounter { // shard check
    private int ordinal; // shard check
    private int callOrdinal; // shard check
    private int index; // shard check

    /// Whether the mutant changes `instruction`, counting it as a site of each kind it is.
    boolean changedBy(Mutant mutant, Instruction instruction) { // shard check
      boolean call = instruction instanceof InvokeInstruction; // shard check
      int at = index++; // shard check
      int callSite = call ? callOrdinal++ : -1; // shard check
      int site = !call && isSite(instruction) ? ordinal++ : -1; // shard check
      var operator = mutant.operator(); // shard check
      if (countsInstructions(operator)) { // shard check
        return mutant.changes(at); // shard check
      } // shard check
      return operator.onCalls() // shard check
          ? callSite >= 0 && mutant.changes(callSite) // shard check
          : site >= 0 && mutant.changes(site); // shard check
    } // shard check
  } // shard check

  /// Whether the operator's sites are every instruction, counted in order: a plugin's that isn't on
  /// calls, or one of mutastic's on an instruction that isn't a site of the other kinds, which
  /// can't be counted in with them without moving their ids.
  private static boolean countsInstructions(Operator operator) { // shard check
    return (operator instanceof Mutator && !operator.onCalls()) || isOnAnyInstruction(operator); // shard check
  } // shard check

  private static boolean isOnAnyInstruction(Operator operator) { // shard check
    return ON_ANY_INSTRUCTION.contains(operator); // shard check
  } // shard check

  private static boolean isFieldWrite(FieldInstruction field) { // shard check
    return field.opcode() == Opcode.PUTFIELD || field.opcode() == Opcode.PUTSTATIC; // shard check
  } // shard check

  private static boolean isMethodOf(Mutant mutant, MethodModel method) { // shard check
    return method.methodName().equalsString(mutant.methodName()) // shard check
        && method.methodType().equalsString(mutant.descriptor()); // shard check
  } // shard check

  /// The whole-number constants loaded just before the mutant's site, `100` in `total >= 100`: the
  /// values where its change shows, if anywhere.
  List<Long> constantsNear(ClassModel model, Mutant mutant) { // shard check
    for (MethodModel method : model.methods()) { // shard check
      if (isMethodOf(mutant, method)) { // shard check
        var constants = constantsBeforeSite(method.code().orElseThrow(), mutant); // shard check
        if (constants.isPresent()) { // shard check
          return constants.get(); // shard check
        } // shard check
      } // shard check
    } // shard check
    return new ArrayList<>(); // shard check
  } // shard check

  /// The whole-number constants among the two instructions before the mutant's first site, if the
  /// code has that site.
  private static Optional<List<Long>> constantsBeforeSite(
      java.lang.classfile.CodeModel code, Mutant mutant) { // shard check
    var recent = new java.util.ArrayDeque<Instruction>(); // shard check
    var sites = new SiteCounter(); // shard check
    for (CodeElement element : code) { // shard check
      if (!(element instanceof Instruction instruction)) { // shard check
        continue; // shard check
      } // shard check
      if (sites.changedBy(mutant, instruction)) { // shard check
        return Optional.of(wholeNumberConstants(recent)); // shard check
      } // shard check
      recent.addLast(instruction); // shard check
      if (recent.size() > 2) { // shard check
        recent.removeFirst(); // shard check
      } // shard check
    } // shard check
    return Optional.empty(); // shard check
  } // shard check

  private static List<Long> wholeNumberConstants(Iterable<Instruction> instructions) { // shard check
    var constants = new ArrayList<Long>(); // shard check
    for (Instruction before : instructions) { // shard check
      if (before instanceof ConstantInstruction constant
          && constant.constantValue() instanceof Number number
          && (number instanceof Integer || number instanceof Long)) { // shard check
        constants.add(number.longValue()); // shard check
      } // shard check
    } // shard check
    return constants; // shard check
  } // shard check

  /// Verification errors in a mutated class: none means the JVM will load it.
  List<VerifyError> verify(byte[] bytes) { // shard check
    return context.verify(bytes); // shard check
  } // shard check

  private static void emit(CodeBuilder builder, Instruction instruction, Mutant mutant) { // shard check
    if (mutant.operator() instanceof Mutator mutator) { // shard check
      mutator.write(builder, instruction, mutant.replacement()); // shard check
      return; // shard check
    } // shard check
    var operator = (io.mutastic.api.BuiltIn) mutant.operator(); // shard check
    if (operator == io.mutastic.api.BuiltIn.REMOVE_CONDITIONAL) { // shard check
      removeConditional(builder, (BranchInstruction) instruction, mutant.replacement()); // shard check
      return; // shard check
    } // shard check
    switch (instruction) { // shard check
      case BranchInstruction branch ->
          // A comparison's change is the jump it takes instead, by name.
          builder.with(BranchInstruction.of(Opcode.valueOf(mutant.replacement()), branch.target())); // shard check
      case OperatorInstruction arithmetic -> Arithmetic.write(builder, arithmetic, mutant); // shard check
      case ConstantInstruction constant when operator == io.mutastic.api.BuiltIn.BOOLEAN_CONSTANT ->
          BooleanConstants.write(builder, constant); // shard check
      case ConstantInstruction constant -> Constants.write(builder, constant, mutant); // shard check
      case IncrementInstruction step -> builder.iinc(step.slot(), -step.constant()); // shard check
      case ReturnInstruction returning -> ReturnValues.write(builder, returning, mutant); // shard check
      case InvokeInstruction call -> changeCall(builder, call, mutant); // shard check
      case StoreInstruction store -> pop(builder, store.typeKind()); // shard check
      case FieldInstruction field -> removeWrite(builder, field); // shard check
      default -> emitWhole(builder, instruction, mutant); // shard check
    } // shard check
  } // shard check

  /// A change to an instruction with no kind of its own in [#emit].
  private static void emitWhole(CodeBuilder builder, Instruction instruction, Mutant mutant) { // shard check
    if (mutant.operator() == BuiltIn.REMOVE_SWITCH_ARM) { // shard check
      SwitchArms.write(builder, instruction, mutant.replacement()); // shard check
    } else if (mutant.operator() == BuiltIn.REMOVE_THROW) { // shard check
      builder.pop(); // shard check
    } else { // shard check
      throw new IllegalStateException("not a mutation site: " + instruction); // shard check
    } // shard check
  } // shard check

  /// A built-in call operator's change.
  private static void changeCall(CodeBuilder builder, InvokeInstruction call, Mutant mutant) { // shard check
    if (mutant.operator() == BuiltIn.OMIT_CALL) { // shard check
      Wrappers.omit(builder, call, mutant.replacement()); // shard check
    } else if (mutant.operator() == BuiltIn.SWAP_ARGUMENTS) { // shard check
      SwappedArguments.write(builder, call); // shard check
    } else if (mutant.operator() == BuiltIn.DROP_VARARG) { // shard check
      DroppedElement.write(builder, call); // shard check
    } else { // shard check
      removeCall(builder, call, mutant.operator() == BuiltIn.REMOVE_DISCARDED_CALL); // shard check
    } // shard check
  } // shard check

  /// The jump's operands popped, then the jump always taken, or never: the condition no longer
  /// decides anything.
  private static void removeConditional(
      CodeBuilder builder, BranchInstruction branch, String change) { // shard check
    for (int slot = 0; slot < Operators.tested(branch.opcode()); slot++) { // shard check
      builder.pop(); // shard check
    } // shard check
    if (change.equals(Operators.ALWAYS_JUMP)) { // shard check
      builder.goto_(branch.target()); // shard check
    } // shard check
  } // shard check

  /// The call's arguments and receiver popped; for a call whose result is thrown away, a value of
  /// its type in the result's place, for the `pop` after it.
  private static void removeCall(CodeBuilder builder, InvokeInstruction call, boolean discarded) { // shard check
    // The arguments, last first, then the receiver: the stack as if the call had run.
    for (var parameter : call.typeSymbol().parameterList().reversed()) { // shard check
      pop(builder, TypeKind.from(parameter)); // shard check
    } // shard check
    if (call.opcode() != Opcode.INVOKESTATIC) { // shard check
      builder.pop(); // shard check
    } // shard check
    if (discarded) { // shard check
      placeholder(builder, TypeKind.from(call.typeSymbol().returnType())); // shard check
    } // shard check
  } // shard check

  /// The value popped, and for an instance field the object it was going into.
  private static void removeWrite(CodeBuilder builder, FieldInstruction field) { // shard check
    pop(builder, TypeKind.from(field.typeSymbol())); // shard check
    if (field.opcode() == Opcode.PUTFIELD) { // shard check
      builder.pop(); // shard check
    } // shard check
  } // shard check

  /// A value of the kind a removed call returned, for the `pop` after it to throw away in its
  /// place.
  private static void placeholder(CodeBuilder builder, TypeKind kind) { // shard check
    switch (kind) { // shard check
      case LONG -> builder.lconst_0(); // shard check
      case FLOAT -> builder.fconst_0(); // shard check
      case DOUBLE -> builder.dconst_0(); // shard check
      case REFERENCE -> builder.aconst_null(); // shard check
      default -> builder.iconst_0(); // shard check
    } // shard check
  } // shard check

  static void pop(CodeBuilder builder, TypeKind kind) { // shard check
    if (kind.slotSize() == 2) { // shard check
      builder.pop2(); // shard check
    } else { // shard check
      builder.pop(); // shard check
    } // shard check
  } // shard check

  /// One mutant for each change javac copied with a `finally` block.
  ///
  /// javac compiles `finally` by copying its code onto every way out of the `try`: once on the
  /// normal path, and once in a catch-anything handler for exceptions. Mutating one copy alone is a
  /// different, weaker change than the source suggests (removing only the exception path's
  /// `unlock()` goes unnoticed unless a test throws), and counts one source change as several
  /// mutants. So the same change on the same line, with a copy on each side of a catch-anything
  /// handler's start, becomes one mutant that changes every copy.
  private static List<Mutant> mergeFinallyCopies(
      List<Mutant> found, java.lang.classfile.CodeModel code) { // shard check
    var handlers = catchAnythingHandlers(code); // shard check
    if (handlers.isEmpty()) { // shard check
      return found; // shard check
    } // shard check
    var starts = HandlerStarts.in(code, handlers); // shard check
    var groups = byChange(found); // shard check
    var merged = new ArrayList<Mutant>(); // shard check
    for (Mutant mutant : found) { // shard check
      var group = requireNonNull(groups.get(changeOf(mutant))); // shard check
      if (!straddles(group, starts.forKindOf(mutant.operator()))) { // shard check
        merged.add(mutant); // shard check
      } else if (mutant.equals(
          group.getFirst())) { // the later copies go into this one, in its place
        merged.add(withLaterCopies(mutant, group)); // shard check
      } // shard check
    } // shard check
    return merged; // shard check
  } // shard check

  private static Set<java.lang.classfile.Label> catchAnythingHandlers(
      java.lang.classfile.CodeModel code) { // shard check
    return code.exceptionHandlers().stream() // shard check
        .filter(handler -> handler.catchType().isEmpty()) // shard check
        .map(java.lang.classfile.instruction.ExceptionCatch::handler) // shard check
        .collect(java.util.stream.Collectors.toSet()); // shard check
  } // shard check

  /// Where each catch-anything handler starts, counted in each kind of site.
  private record HandlerStarts(List<Integer> sites, List<Integer> calls, List<Integer> all) { // shard check
    static HandlerStarts in(
        java.lang.classfile.CodeModel code, Set<java.lang.classfile.Label> handlers) { // shard check
      var siteStarts = new ArrayList<Integer>(); // shard check
      var callStarts = new ArrayList<Integer>(); // shard check
      var allStarts = new ArrayList<Integer>(); // shard check
      int ordinal = 0; // shard check
      int callOrdinal = 0; // shard check
      int index = 0; // shard check
      for (CodeElement element : code) { // shard check
        if (element instanceof LabelTarget target && handlers.contains(target.label())) { // shard check
          siteStarts.add(ordinal); // shard check
          callStarts.add(callOrdinal); // shard check
          allStarts.add(index); // shard check
        } else if (element instanceof Instruction instruction) { // shard check
          index++; // shard check
          if (instruction instanceof InvokeInstruction) { // shard check
            callOrdinal++; // shard check
          } else if (isSite(instruction)) { // shard check
            ordinal++; // shard check
          } // shard check
        } // shard check
      } // shard check
      return new HandlerStarts(siteStarts, callStarts, allStarts); // shard check
    } // shard check

    List<Integer> forKindOf(Operator operator) { // shard check
      if (isOnAnyInstruction(operator)) { // shard check
        return all; // shard check
      } // shard check
      return operator.onCalls() ? calls : sites; // shard check
    } // shard check
  } // shard check

  /// The mutants making each change, by line, operator, instruction and replacement.
  private static java.util.Map<List<Object>, List<Mutant>> byChange(List<Mutant> found) { // shard check
    var groups = new java.util.LinkedHashMap<List<Object>, List<Mutant>>(); // shard check
    for (Mutant mutant : found) { // shard check
      groups.computeIfAbsent(changeOf(mutant), key -> new ArrayList<>()).add(mutant); // shard check
    } // shard check
    return groups; // shard check
  } // shard check

  private static List<Object> changeOf(Mutant mutant) { // shard check
    return List.of(mutant.line(), mutant.operator(), mutant.original(), mutant.replacement()); // shard check
  } // shard check

  /// Whether the group has a copy on each side of some handler's start.
  private static boolean straddles(List<Mutant> group, List<Integer> starts) { // shard check
    return group.size() > 1
        && starts.stream() // shard check
            .anyMatch(start ->
                group.stream().anyMatch(copy -> copy.ordinal() < start) // shard check
                    && group.stream().anyMatch(copy -> copy.ordinal() >= start)); // shard check
  } // shard check

  /// The group's first mutant, changing the later copies' sites too. An assignment or step nothing
  /// reads after one copy may be read after another: `return` in a `try` runs a copy of the
  /// `finally` with nothing after it, and so it counts as read if any copy's is.
  private static Mutant withLaterCopies(Mutant mutant, List<Mutant> group) { // shard check
    return new Mutant(
        mutant.className(), // shard check
        mutant.methodName(), // shard check
        mutant.descriptor(), // shard check
        mutant.ordinal(), // shard check
        mutant.line(), // shard check
        mutant.operator(), // shard check
        mutant.original(), // shard check
        mutant.replacement(), // shard check
        (mutant.operator() == BuiltIn.REMOVE_ASSIGNMENT
                    || mutant.operator() == BuiltIn.FLIP_INCREMENT) // shard check
                && group.stream().anyMatch(copy -> copy.skipped().isEmpty()) // shard check
            ? Optional.empty() // shard check
            : mutant.skipped(), // shard check
        group.stream().skip(1).map(Mutant::ordinal).toList(), // shard check
        mutant.operands(), // shard check
        Optional.empty(), // shard check
        mutant.inputs()); // shard check
  } // shard check

  /// `IF_ICMPLT`, or for a call `INVOKEVIRTUAL com/example/Audit.record(Ljava/lang/String;)V`.
  private static String describe(Instruction instruction) { // shard check
    return instruction instanceof InvokeInstruction call
        ? "%s %s.%s%s"
            .formatted(
                call.opcode().name(), // shard check
                call.owner().asInternalName(), // shard check
                call.name().stringValue(), // shard check
                call.type().stringValue()) // shard check
        : instruction.opcode().name(); // shard check
  } // shard check

  /// Instruction sites: every arithmetic, branch and return instruction, whether or not an operator
  /// applies to it today.
  private static boolean isSite(Instruction instruction) { // shard check
    return instruction instanceof OperatorInstruction
        || instruction instanceof BranchInstruction
        || instruction instanceof ReturnInstruction; // shard check
  } // shard check

  /// A call whose result the next instruction throws away: `invoke…; pop`, or `pop2` for a `long`
  /// or `double`, with no jump landing between them. Never a constructor: `new X();` alone is `new;
  /// dup; invokespecial; pop`, and its call returns nothing.
  static boolean isDiscarded(List<CodeElement> code, int at) { // shard check
    if (!(code.get(at) instanceof InvokeInstruction call)) { // shard check
      return false; // shard check
    } // shard check
    var returned = TypeKind.from(call.typeSymbol().returnType()); // shard check
    if (returned == TypeKind.VOID) { // shard check
      return false; // shard check
    } // shard check
    for (int index = at + 1; index < code.size(); index++) { // shard check
      switch (code.get(index)) { // shard check
        case LabelTarget _ -> { // shard check
          return false; // shard check
        } // shard check
        case Instruction next -> { // shard check
          return next.opcode() == (returned.slotSize() == 2 ? Opcode.POP2 : Opcode.POP); // shard check
        } // shard check
        default -> {} // shard check
      } // shard check
    } // shard check
    return false; // shard check
  } // shard check

  private static boolean isSwitch(Instruction instruction) { // shard check
    return instruction.opcode() == Opcode.LOOKUPSWITCH
        || instruction.opcode() == Opcode.TABLESWITCH; // shard check
  } // shard check

  private static boolean isCall(@Nullable Instruction instruction, String owner, String name) { // shard check
    return instruction instanceof InvokeInstruction call
        && call.owner().asInternalName().equals(owner) // shard check
        && call.name().equalsString(name); // shard check
  } // shard check

  /// Code the user wrote. Constructors and static initialisers are left out (their mutants are
  /// mostly field defaults no test is meant to pin), as is code the compiler wrote: synthetic
  /// methods other than lambda bodies, an enum's `values()` and `valueOf()`, and a record's
  /// `toString()`, `hashCode()` and `equals()`.
  private static boolean mutable(ClassModel model, MethodModel method) { // shard check
    var name = method.methodName().stringValue(); // shard check
    if (name.startsWith("<")) { // shard check
      return false; // shard check
    } // shard check
    if (method.flags().has(AccessFlag.SYNTHETIC) && !name.startsWith("lambda$")) { // shard check
      return false; // shard check
    } // shard check
    var self = "L" + model.thisClass().asInternalName() + ";"; // shard check
    var descriptor = method.methodType().stringValue(); // shard check
    boolean enumMethod =
        (name.equals("values") && descriptor.equals("()[" + self)) // shard check
            || (name.equals("valueOf") && descriptor.equals("(Ljava/lang/String;)" + self)); // shard check
    if (model.flags().has(AccessFlag.ENUM) && enumMethod) { // shard check
      return false; // shard check
    } // shard check
    return !isRecordObjectMethod(method); // shard check
  } // shard check

  /// A record's `toString()`, `hashCode()` or `equals()`: javac's are an `invokedynamic` on
  /// `ObjectMethods`.
  private static boolean isRecordObjectMethod(MethodModel method) { // shard check
    return method.code().stream() // shard check
        .flatMap(code -> code.elementStream()) // shard check
        .anyMatch(element ->
            element instanceof InvokeDynamicInstruction indy
                && indy.bootstrapMethod() // shard check
                    .owner() // shard check
                    .descriptorString() // shard check
                    .equals("Ljava/lang/runtime/ObjectMethods;")); // shard check
  } // shard check
} // shard check
