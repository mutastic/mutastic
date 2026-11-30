package io.mutastic.engine;

import io.mutastic.api.Rule;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.Instruction;
import java.lang.classfile.Label;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.instruction.BranchInstruction;
import java.lang.classfile.instruction.ExceptionCatch;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.LabelTarget;
import java.lang.classfile.instruction.LoadInstruction;
import java.lang.classfile.instruction.LookupSwitchInstruction;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.classfile.instruction.StoreInstruction;
import java.lang.classfile.instruction.TableSwitchInstruction;
import java.lang.constant.ConstantDescs;
import java.lang.reflect.AccessFlag;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/// The calls in one method whose only effect is output, `mutastic:output`'s: removing one changes
/// what a person reads, not what the code does, so no test is expected to notice.
///
/// A logger's are, every method of one of [#LOGGERS]. A print stream's are only when it's the
/// console's, `System.out` or `System.err`, read straight from there or from a local that never
/// holds anything else. A stream the code is given, as a parameter or a field, is one a test can
/// hand it and read back, as `run(args, out)` is: its calls stay counted, as a `PrintWriter`'s do.
///
/// A project names its own in `mutastic.yaml`, `- output: com.acme.AuditLog#*` with its reason:
/// those are skipped with the method and the reason, `arid: only calls AuditLog#info (<reason>)`,
/// and a value only fed to one with `arid: only feeds AuditLog#info (<reason>)`.
///
/// `e.printStackTrace()` is output too: it prints to the console's error stream. One of a class of
/// the module's that declares its own `printStackTrace()` stays counted.
///
/// A log-level check is output too when all it decides is whether output is written: `if
/// (log.isDebugEnabled()) { log.debug(…); }`, each statement of its body one of these calls. A body
/// that does anything else, a store, a call of the code's own, keeps the check counted. So is a
/// flag read for the same: a boolean field, `if (verbose)`, or a Kotlin property read through its
/// getter, `if (Debug.verbose)`, when the getter only gives the field and can't be overridden.
final class OutputCalls {
  static final String REASON = "arid: only writes output";
  static final String GUARD = "arid: only decides whether output is written";

  /// Classes and interfaces each of whose methods writes a log line, makes one or checks a level:
  /// the logger APIs and their fluent builders, as a call names its receiver's declared type.
  static final Set<String> LOGGERS =
      Set.of(
          // SLF4J, and its fluent builder since 2.0: `log.atInfo().addArgument(x).log("…")`.
          "org/slf4j/Logger",
          "org/slf4j/spi/LoggingEventBuilder",
          // A logger declared as Logback's own class.
          "ch/qos/logback/classic/Logger",
          "java/util/logging/Logger",
          "java/lang/System$Logger",
          // Log4j 2, and its fluent builder: `logger.atInfo().withThrowable(e).log("…")`.
          "org/apache/logging/log4j/Logger",
          "org/apache/logging/log4j/LogBuilder",
          "org/apache/log4j/Logger",
          "org/apache/log4j/Category",
          "org/apache/commons/logging/Log",
          "org/jboss/logging/Logger",
          "org/jboss/logging/BasicLogger",
          // kotlin-logging: `logger.info { "…" }`, and `logger.atInfo { message = "…" }`.
          "mu/KLogger",
          "io/github/oshai/kotlinlogging/KLogger",
          "io/github/oshai/kotlinlogging/KLoggingEventBuilder",
          // Flogger: `logger.atInfo().withCause(e).log("…")`.
          "com/google/common/flogger/FluentLogger",
          "com/google/common/flogger/FluentLogger$Api",
          "com/google/common/flogger/GoogleLogger",
          "com/google/common/flogger/GoogleLogger$Api",
          "com/google/common/flogger/LoggingApi",
          // tinylog 2, and 1.
          "org/tinylog/Logger",
          "org/tinylog/TaggedLogger",
          "org/pmw/tinylog/Logger");

  private static final String PRINT_STREAM = "java/io/PrintStream";

  private final List<CodeElement> code;

  /// The project's `output:` rules.
  private final List<Rule> rules;

  /// The print stream calls on the console, by where they are in the code.
  private final Set<Integer> console = new HashSet<>();

  /// Each label, and where it is in the code.
  private final Map<Label, Integer> labels = new HashMap<>();

  /// The module's classes by internal name, for a flag's getter and a `printStackTrace()` of the
  /// module's own: empty when they aren't known.
  private final Map<String, ClassModel> module;

  OutputCalls(List<CodeElement> code, MethodModel method, List<Rule> rules) {
    this(code, method, rules, Map.of());
  }

  OutputCalls(
      List<CodeElement> code,
      MethodModel method,
      List<Rule> rules,
      Map<String, ClassModel> module) {
    this.code = code;
    this.rules = List.copyOf(rules);
    this.module = module;
    for (int at = 0; at < code.size(); at++) {
      if (code.get(at) instanceof LabelTarget target) {
        labels.put(target.label(), at);
      }
    }
    var consoles = consoleLocals(method);
    for (int at = 0; at < code.size(); at++) {
      if (isConsole(code.get(at))
          || (code.get(at) instanceof LoadInstruction load && consoles.contains(load.slot()))) {
        TextConstants.consumer(code, at)
            .filter(taken -> taken.position() == 0)
            .filter(taken -> taken.call().opcode() != Opcode.INVOKESTATIC)
            .filter(taken -> taken.call().owner().asInternalName().equals(PRINT_STREAM))
            .ifPresent(taken -> console.add(taken.index()));
      }
    }
  }

  /// The method's code these calls are in.
  List<CodeElement> code() {
    return code;
  }

  /// Whether the call at `code[at]` only writes output.
  boolean writes(int at) {
    return code.get(at) instanceof InvokeInstruction call
        && (LOGGERS.contains(call.owner().asInternalName())
            || console.contains(at)
            || printsStackTrace(call)
            || projects(call).isPresent());
  }

  /// `e.printStackTrace()`, which prints to `System.err`: unless the module's class it's called on,
  /// or one above it, declares its own.
  private boolean printsStackTrace(InvokeInstruction call) {
    if (call.opcode() != Opcode.INVOKEVIRTUAL
        || !call.name().equalsString("printStackTrace")
        || !call.type().equalsString("()V")) {
      return false;
    }
    var at = call.owner().asInternalName();
    while (module.containsKey(at)) {
      var model = module.get(at);
      if (declares(model, "printStackTrace", "()V")) {
        return false;
      }
      at = model.superclass().map(entry -> entry.asInternalName()).orElse("");
    }
    return true;
  }

  private static boolean declares(ClassModel model, String name, String descriptor) {
    return model.methods().stream()
        .anyMatch(
            method ->
                method.methodName().equalsString(name)
                    && method.methodType().equalsString(descriptor));
  }

  /// Why the mutant at `code[at]` is output, if it is: a call that only writes it, or a log-level
  /// check that only decides whether it's written.
  Optional<String> reason(int at) {
    if (writes(at)) {
      return Optional.of(said(at, "calls").orElse(REASON));
    }
    return code.get(at) instanceof BranchInstruction branch && guardsOnlyOutput(branch, at)
        ? Optional.of(GUARD)
        : Optional.empty();
  }

  /// Why a value that goes straight into the call at `code[at]` is output, if the call only writes
  /// it: as mutastic's own calls say it, or as the project's rule does, `arid: only feeds
  /// AuditLog#info (<reason>)`.
  Optional<String> fed(int at, String ownReason) {
    return writes(at) ? Optional.of(said(at, "feeds").orElse(ownReason)) : Optional.empty();
  }

  /// The project's rule for the call at `code[at]`, if it's the project's own and not mutastic's,
  /// in its words: `arid: only calls AuditLog#info (the audit trail)`.
  private Optional<String> said(int at, String verb) {
    if (!(code.get(at) instanceof InvokeInstruction call)
        || LOGGERS.contains(call.owner().asInternalName())
        || console.contains(at)
        || printsStackTrace(call)) {
      return Optional.empty();
    }
    var owner = call.owner().asInternalName();
    var simple = owner.substring(owner.lastIndexOf('/') + 1);
    return projects(call)
        .map(
            rule ->
                "arid: only %s %s#%s (%s)"
                    .formatted(verb, simple, call.name().stringValue(), rule.reason()));
  }

  /// The project's `output:` rule that names the method called, if one does.
  private Optional<Rule> projects(InvokeInstruction call) {
    var owner = call.owner().asInternalName().replace('/', '.');
    var name = call.name().stringValue();
    // A constructor makes the object a call is made on; it isn't one.
    return name.equals("<init>")
        ? Optional.empty()
        : rules.stream().filter(rule -> rule.covers(owner, name)).findFirst();
  }

  /// `System.out` or `System.err`, read.
  private static boolean isConsole(CodeElement element) {
    return element instanceof FieldInstruction field
        && field.opcode() == Opcode.GETSTATIC
        && field.owner().asInternalName().equals("java/lang/System")
        && (field.name().equalsString("out") || field.name().equalsString("err"));
  }

  /// The locals every store to which is of `System.out` or `System.err`, as `var out = System.out`
  /// leaves: never a parameter's slot, whose value comes from the caller.
  private Set<Integer> consoleLocals(MethodModel method) {
    var stored = new HashSet<Integer>();
    var other = new HashSet<Integer>();
    for (int at = 0; at < code.size(); at++) {
      if (code.get(at) instanceof StoreInstruction store) {
        boolean ofConsole = at > 0 && isConsole(code.get(at - 1));
        (ofConsole ? stored : other).add(store.slot());
      }
    }
    stored.removeAll(other);
    stored.removeIf(slot -> slot < parameterSlots(method));
    return stored;
  }

  /// How many slots `this` and the parameters take.
  private static int parameterSlots(MethodModel method) {
    int slots = method.flags().has(AccessFlag.STATIC) ? 0 : 1;
    for (var type : method.methodTypeSymbol().parameterList()) {
      slots += type.equals(ConstantDescs.CD_long) || type.equals(ConstantDescs.CD_double) ? 2 : 1;
    }
    return slots;
  }

  /// `if (log.isDebugEnabled()) { … }`: a jump on what a logger's check, or a flag, just gave, past
  /// a body each statement of which only writes output, which nothing else jumps into.
  private boolean guardsOnlyOutput(BranchInstruction branch, int at) {
    if ((branch.opcode() != Opcode.IFEQ && branch.opcode() != Opcode.IFNE)
        || at == 0
        || !(levelCheck(at - 1) || flag(at - 1))) {
      return false;
    }
    var end = labels.get(branch.target());
    return end != null && end > at + 1 && enteredOnlyFromTop(at, end) && onlyOutput(at + 1, end);
  }

  /// A logger's boolean check, `log.isDebugEnabled()`, at `code[at]`.
  private boolean levelCheck(int at) {
    return code.get(at) instanceof InvokeInstruction check
        && check.typeSymbol().returnType().equals(ConstantDescs.CD_boolean)
        && writes(at);
  }

  /// A boolean read with no effect but its value, at `code[at]`: a static field, `verbose`; an
  /// instance's, `this.verbose`, of what a load just gave; or a Kotlin property's getter, called on
  /// an object or companion just read, `Debug.Companion.getVerbose()`, that only gives a field.
  private boolean flag(int at) {
    return switch (code.get(at)) {
      case FieldInstruction field ->
          field.typeSymbol().equals(ConstantDescs.CD_boolean)
              && (field.opcode() == Opcode.GETSTATIC
                  || (field.opcode() == Opcode.GETFIELD && readsALoad(at)));
      case InvokeInstruction getter ->
          getter.type().equalsString("()Z")
              && (getter.opcode() == Opcode.INVOKESTATIC
                  || (getter.opcode() == Opcode.INVOKEVIRTUAL && onAnObjectRead(at)))
              && onlyGivesAField(getter);
      default -> false;
    };
  }

  /// A flag's getter called at `code[at]`, as [#flag] takes one: a read with no effect but its
  /// value.
  boolean readsAFlag(int at) {
    return code.get(at) instanceof InvokeInstruction && flag(at);
  }

  /// What `code[at]` reads from is what a load just gave.
  private boolean readsALoad(int at) {
    return at > 0 && code.get(at - 1) instanceof LoadInstruction;
  }

  /// What `code[at]` is called on is a load's, or a static field's, an `object`'s `INSTANCE` or a
  /// companion.
  private boolean onAnObjectRead(int at) {
    return readsALoad(at) || (at > 0 && isStaticRead(code.get(at - 1)));
  }

  private static boolean isStaticRead(CodeElement element) {
    return element instanceof FieldInstruction field && field.opcode() == Opcode.GETSTATIC;
  }

  /// Whether the module's method `getter` calls, which only it can run, only gives a boolean field.
  private boolean onlyGivesAField(InvokeInstruction getter) {
    return getterOf(getter).filter(code -> givesAField(code, true)).isPresent();
  }

  /// The instructions of the module's method `call` runs, when it can run no other: static, final
  /// or private, or of a final class, as kotlinc makes an `object`'s and a companion's.
  private Optional<List<Instruction>> getterOf(InvokeInstruction call) {
    var model = module.get(call.owner().asInternalName());
    if (model == null) {
      return Optional.empty();
    }
    return model.methods().stream()
        .filter(each -> each.methodName().equals(call.name()))
        .filter(each -> each.methodType().equals(call.type()))
        .filter(
            each ->
                call.opcode() == Opcode.INVOKESTATIC
                    || model.flags().has(AccessFlag.FINAL)
                    || each.flags().has(AccessFlag.FINAL)
                    || each.flags().has(AccessFlag.PRIVATE))
        .flatMap(each -> each.code().stream())
        .map(
            code ->
                code.elementList().stream()
                    .filter(Instruction.class::isInstance)
                    .map(Instruction.class::cast)
                    .toList())
        .findFirst();
  }

  /// A field read, of `this` or a static, and the return: or, `once`, a call of the module's static
  /// method that's that, as a companion's getter calls the `access$getVerbose$cp` kotlinc writes.
  private boolean givesAField(List<Instruction> code, boolean once) {
    return switch (code.size()) {
      case 2 ->
          returnsInt(code.get(1))
              && (isStaticRead(code.get(0))
                  || (once
                      && code.get(0) instanceof InvokeInstruction call
                      && call.opcode() == Opcode.INVOKESTATIC
                      && call.type().equalsString("()Z")
                      && getterOf(call).filter(inner -> givesAField(inner, false)).isPresent()));
      case 3 ->
          code.get(0) instanceof LoadInstruction self
              && self.slot() == 0
              && code.get(1) instanceof FieldInstruction read
              && read.opcode() == Opcode.GETFIELD
              && returnsInt(code.get(2));
      default -> false;
    };
  }

  private static boolean returnsInt(CodeElement element) {
    return element instanceof ReturnInstruction ret && ret.opcode() == Opcode.IRETURN;
  }

  /// No jump, switch or exception handler from outside `(from, to)` lands inside it, and no handler
  /// covers any of it.
  private boolean enteredOnlyFromTop(int from, int to) {
    for (int at = 0; at < code.size(); at++) {
      boolean outside = at <= from || at >= to;
      var element = code.get(at);
      boolean landsInside =
          switch (element) {
            case BranchInstruction jump -> outside && inside(jump.target(), from, to);
            case TableSwitchInstruction choice ->
                inside(choice.defaultTarget(), from, to)
                    || choice.cases().stream().anyMatch(each -> inside(each.target(), from, to));
            case LookupSwitchInstruction choice ->
                inside(choice.defaultTarget(), from, to)
                    || choice.cases().stream().anyMatch(each -> inside(each.target(), from, to));
            case ExceptionCatch handler ->
                inside(handler.handler(), from, to) || overlaps(handler, from, to);
            default -> false;
          };
      if (landsInside) {
        return false;
      }
    }
    return true;
  }

  private boolean inside(Label label, int from, int to) {
    int at = labels.getOrDefault(label, -1);
    return at > from && at < to;
  }

  private boolean overlaps(ExceptionCatch handler, int from, int to) {
    int start = labels.getOrDefault(handler.tryStart(), -1);
    int end = labels.getOrDefault(handler.tryEnd(), -1);
    return start < to && end > from;
  }

  /// Whether the code from `from` up to `to` is statements each of which ends in a call that only
  /// writes output, its value thrown away if it gives one, and does nothing else: what's on the
  /// stack goes back to empty only after one of those. Jumps inside it, a ternary's in a call's
  /// values, go forward and stay inside it.
  private boolean onlyOutput(int from, int to) {
    var statements = new Statements(to);
    for (int at = from; at < to; at++) {
      if (!statements.step(code.get(at), at)) {
        return false;
      }
    }
    return statements.endClean();
  }

  /// The walk [#onlyOutput] makes: how many values are on the stack, what each jump ahead carries
  /// to where it lands, and whether the code where the walk stands can be reached.
  private final class Statements {
    private final Map<Label, Integer> ahead = new HashMap<>();
    private final int to;
    private int depth;
    private boolean reached = true;
    private boolean any;

    Statements(int to) {
      this.to = to;
    }

    /// Takes the walk over `code[at]`; false once the code isn't only output statements.
    boolean step(CodeElement element, int at) {
      if (element instanceof LabelTarget target) {
        return lands(target.label());
      }
      if (!(element instanceof Instruction instruction)) {
        return true;
      }
      if (!reached) {
        return false;
      }
      return instruction instanceof BranchInstruction jump
          ? jumps(jump, at)
          : runs(instruction, at);
    }

    /// At least one statement, the last one finished, and no jump left to land.
    boolean endClean() {
      return any && reached && depth == 0 && ahead.isEmpty();
    }

    /// Where a jump lands, the stack is as the jump left it.
    private boolean lands(Label label) {
      var carried = ahead.remove(label);
      if (carried == null) {
        return true;
      }
      if (reached && carried != depth) {
        return false;
      }
      depth = carried;
      reached = true;
      return true;
    }

    /// A jump goes forward, stays inside, and every jump to one place leaves the same stack.
    private boolean jumps(BranchInstruction jump, int at) {
      int target = labels.getOrDefault(jump.target(), -1);
      int tested = tested(jump.opcode());
      if (target <= at || target >= to || tested > depth) {
        return false;
      }
      depth -= tested;
      reached = tested > 0;
      return ahead.merge(jump.target(), depth, (one, other) -> one.equals(other) ? one : -1) >= 0;
    }

    /// Any other instruction: when it empties the stack, it has to end an output statement.
    private boolean runs(Instruction instruction, int at) {
      var effect = TextConstants.Follow.effect(instruction);
      if (effect.equals(TextConstants.Follow.UNKNOWN) || effect.takes() > depth) {
        return false;
      }
      depth += effect.leaves() - effect.takes();
      if (depth > 0) {
        return true;
      }
      any = true;
      return endsAnOutputStatement(instruction, at);
    }
  }

  /// An output call that gives nothing, or the `pop` of what one gave.
  private boolean endsAnOutputStatement(Instruction instruction, int at) {
    if (instruction.opcode() == Opcode.POP) {
      return at > 0 && writes(at - 1);
    }
    return writes(at)
        && ((InvokeInstruction) instruction)
            .typeSymbol()
            .returnType()
            .equals(ConstantDescs.CD_void);
  }

  /// What a jump tests, in values: none for a `goto`.
  private static int tested(Opcode opcode) {
    return switch (opcode) {
      case GOTO, GOTO_W -> 0;
      case IF_ICMPEQ, IF_ICMPNE, IF_ICMPLT, IF_ICMPGE, IF_ICMPGT, IF_ICMPLE, IF_ACMPEQ, IF_ACMPNE ->
          2;
      default -> 1;
    };
  }
}
