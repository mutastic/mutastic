package io.mutastic.engine;

import io.mutastic.api.BuiltIn;
import io.mutastic.api.Operator;
import io.mutastic.api.Rule;
import java.lang.classfile.AccessFlags;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.Instruction;
import java.lang.classfile.Label;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.instruction.ArrayLoadInstruction;
import java.lang.classfile.instruction.ArrayStoreInstruction;
import java.lang.classfile.instruction.BranchInstruction;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.ConvertInstruction;
import java.lang.classfile.instruction.ExceptionCatch;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.IncrementInstruction;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.LabelTarget;
import java.lang.classfile.instruction.LoadInstruction;
import java.lang.classfile.instruction.LookupSwitchInstruction;
import java.lang.classfile.instruction.NewObjectInstruction;
import java.lang.classfile.instruction.NewPrimitiveArrayInstruction;
import java.lang.classfile.instruction.NewReferenceArrayInstruction;
import java.lang.classfile.instruction.NopInstruction;
import java.lang.classfile.instruction.OperatorInstruction;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.classfile.instruction.StackInstruction;
import java.lang.classfile.instruction.StoreInstruction;
import java.lang.classfile.instruction.TableSwitchInstruction;
import java.lang.classfile.instruction.TypeCheckInstruction;
import java.lang.constant.ConstantDescs;
import java.lang.reflect.AccessFlag;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SequencedSet;
import java.util.Set;
import java.util.TreeSet;
import org.jspecify.annotations.Nullable;

/// `arid: only calls a method that only writes output`: a call to a method of the module's own that
/// returns nothing and only writes output, `logSaved(id)` whose body is `log.info("saved {}", id)`.
/// Decided by the bytecode, never by a name: every path through the method only calls a logger or
/// prints to the console ([OutputCalls]), or calls another such method, with values worked out only
/// from loads, constants, string building and the JDK's methods that only give a value
/// ([LoggedValues]), and decides only on such values or on a flag ([OutputCalls#readsAFlag]),
/// klaxon's `if (Debug.verbose) println(s)`. It stores no field, calls nothing else of the
/// module's, and has no throw, switch, handler or backward jump. kotlinc's check of a parameter,
/// `Intrinsics.checkNotNullParameter`, is allowed: Kotlin callers can't pass null.
///
/// The call can't go anywhere else: it's static, `super.` or private, the method or its class is
/// final, or no class of the module overrides it; never through an interface, which is there to be
/// implemented elsewhere. And what the call is given has no side effect: no store, increment, field
/// write or call of the module's, and no jump lands among it.
///
/// The mutants of the call, and of what's worked out for it in the same statement (`arid: only
/// feeds a method that only writes output`), are skipped.
final class OutputMethods {
  static final String CALLS = "arid: only calls a method that only writes output";
  static final String FEEDS = "arid: only feeds a method that only writes output";

  static final OutputMethods NONE = new OutputMethods(Map.of(), List.of());

  private final Map<String, ClassModel> module;
  private final List<Rule> rules;
  private final Set<String> qualifying = new HashSet<>();
  private final Map<String, Optional<String>> targets = new HashMap<>();

  OutputMethods(Map<String, ClassModel> module, List<Rule> rules) {
    this.module = module;
    this.rules = List.copyOf(rules);
    if (!module.isEmpty()) {
      fixpoint();
    }
  }

  /// The module's methods that qualify, `owner.name(descriptor)`, in order.
  SequencedSet<String> qualifying() {
    return new TreeSet<>(qualifying);
  }

  /// The least fixpoint: a method qualifies once every method it calls of the module's does, so a
  /// recursion never does.
  private void fixpoint() {
    boolean changed = true;
    while (changed) {
      changed = false;
      for (var model : module.values()) {
        for (var method : model.methods()) {
          var key = key(model.thisClass().asInternalName(), method);
          if (!qualifying.contains(key) && body(method)) {
            qualifying.add(key);
            changed = true;
          }
        }
      }
    }
  }

  private boolean body(MethodModel method) {
    var name = method.methodName().stringValue();
    if (name.startsWith("<")
        || !method.methodTypeSymbol().returnType().equals(ConstantDescs.CD_void)
        || method.code().isEmpty()) {
      return false;
    }
    var code = method.code().orElseThrow().elementList();
    var walk =
        new Walk(code, new OutputCalls(code, method, rules, module), true, parameterSlots(method));
    return walk.over(0, code.size()) && walk.endsClean();
  }

  /// Why the mutant of `operator` at a place [#in] marked `marked` is skipped: the call taken away,
  /// or a value only the call is given changed. Another operator's mutant there changes more, such
  /// as a method's whole body replaced at its first instruction, and stays counted.
  static Optional<String> reason(Operator operator, @Nullable String marked) {
    if (CALLS.equals(marked) && operator == BuiltIn.REMOVE_VOID_CALL) {
      return Optional.of(CALLS);
    }
    if (FEEDS.equals(marked) && LoggedValues.changesAValue(operator)) {
      return Optional.of(FEEDS);
    }
    return Optional.empty();
  }

  /// The mutants at each place in `code` that only a call to a qualifying method, or what's worked
  /// out for one, makes: why each is skipped.
  Map<Integer, String> in(List<CodeElement> code, MethodModel method) {
    if (qualifying.isEmpty()) {
      return Map.of();
    }
    var marked = new HashMap<Integer, String>();
    var targeted = targeted(code);
    var outputs = new OutputCalls(code, method, rules, module);
    for (int at = 0; at < code.size(); at++) {
      if (code.get(at) instanceof InvokeInstruction call
          && !returns(call)
          && target(call).filter(qualifying::contains).isPresent()) {
        mark(new Walk(code, outputs, false, 0), at, targeted, marked);
      }
    }
    return marked;
  }

  /// Marks the call at `code[at]`, a call of a qualifying method, and what's worked out for it,
  /// when what it's given has no side effect: no store, no field write, no call of the module's, no
  /// jump into it, no `++i` before.
  private static void mark(Walk walk, int at, Set<Label> targeted, Map<Integer, String> marked) {
    var code = walk.code;
    int takes = TextConstants.Follow.effect((InvokeInstruction) code.get(at)).takes();
    int from = start(code, at, takes, targeted);
    if (from < 0 || (from > 0 && code.get(from - 1) instanceof IncrementInstruction)) {
      return;
    }
    if (walk.over(from, at) && walk.height() == takes) {
      for (int each = from; each < at; each++) {
        if (code.get(each) instanceof Instruction) {
          marked.put(each, FEEDS);
        }
      }
      marked.put(at, CALLS);
    }
  }

  private static boolean returns(InvokeInstruction call) {
    return !call.typeSymbol().returnType().equals(ConstantDescs.CD_void);
  }

  /// Where the values a call takes start being worked out: back from it, past what only puts them
  /// on the stack, to where none is. -1 when a jump lands in between, or the code isn't plain.
  private static int start(List<CodeElement> code, int at, int takes, Set<Label> targeted) {
    int need = takes;
    int from = at;
    while (need > 0) {
      from--;
      if (from < 0) {
        return -1;
      }
      var element = code.get(from);
      if (element instanceof LabelTarget target && targeted.contains(target.label())) {
        return -1;
      }
      if (element instanceof Instruction instruction) {
        var effect = TextConstants.Follow.effect(instruction);
        if (effect.equals(TextConstants.Follow.UNKNOWN) || effect.leaves() > need) {
          return -1;
        }
        need += effect.takes() - effect.leaves();
      }
    }
    return from;
  }

  private static Set<Label> targeted(List<CodeElement> code) {
    var labels = new HashSet<Label>();
    for (var element : code) {
      switch (element) {
        case BranchInstruction branch -> labels.add(branch.target());
        case TableSwitchInstruction choice -> {
          labels.add(choice.defaultTarget());
          choice.cases().forEach(each -> labels.add(each.target()));
        }
        case LookupSwitchInstruction choice -> {
          labels.add(choice.defaultTarget());
          choice.cases().forEach(each -> labels.add(each.target()));
        }
        case ExceptionCatch handler -> labels.add(handler.handler());
        default -> {}
      }
    }
    return labels;
  }

  /// The module's method a call runs, `owner.name(descriptor)`, when it can run no other.
  Optional<String> target(InvokeInstruction call) {
    var owner = call.owner().asInternalName();
    var name = call.name().stringValue();
    var descriptor = call.type().stringValue();
    if (call.opcode() == Opcode.INVOKEINTERFACE
        || !module.containsKey(owner)
        || name.startsWith("<")) {
      return Optional.empty();
    }
    return targets.computeIfAbsent(
        call.opcode() + " " + owner + "." + name + descriptor,
        key -> resolve(call.opcode(), owner, name, descriptor));
  }

  private Optional<String> resolve(Opcode opcode, String owner, String name, String descriptor) {
    String at = owner;
    while (at != null && module.containsKey(at)) {
      var model = module.get(at);
      for (var method : model.methods()) {
        if (method.methodName().equalsString(name)
            && method.methodType().equalsString(descriptor)) {
          return runsOnlyIt(opcode, owner, model, method)
              ? Optional.of(key(at, method))
              : Optional.empty();
        }
      }
      at = model.superclass().map(entry -> entry.asInternalName()).orElse(null);
    }
    return Optional.empty();
  }

  /// Whether a call of `opcode` on `owner` can run only `method`, of `model`: static, `super.` or
  /// private, the method or its class final, or no class of the module below overriding it.
  private boolean runsOnlyIt(Opcode opcode, String owner, ClassModel model, MethodModel method) {
    return opcode == Opcode.INVOKESTATIC
        || opcode == Opcode.INVOKESPECIAL
        || closed(method.flags())
        || model.flags().has(AccessFlag.FINAL)
        || !overridden(
            owner,
            model.thisClass().asInternalName(),
            method.methodName().stringValue(),
            method.methodType().stringValue());
  }

  private static boolean closed(AccessFlags flags) {
    return flags.has(AccessFlag.STATIC)
        || flags.has(AccessFlag.PRIVATE)
        || flags.has(AccessFlag.FINAL);
  }

  /// Whether a class of the module below `owner`, other than `declaring`, declares the method too.
  private boolean overridden(String owner, String declaring, String name, String descriptor) {
    for (var model : module.values()) {
      var self = model.thisClass().asInternalName();
      if (!self.equals(declaring)
          && below(self, owner, new HashSet<>())
          && model.methods().stream()
              .anyMatch(
                  method ->
                      method.methodName().equalsString(name)
                          && method.methodType().equalsString(descriptor)
                          && !method.flags().has(AccessFlag.STATIC)
                          && !method.flags().has(AccessFlag.PRIVATE))) {
        return true;
      }
    }
    return false;
  }

  /// Whether `type` is `ancestor` or below it, by the module's classes.
  private boolean below(String type, String ancestor, Set<String> seen) {
    if (type.equals(ancestor)) {
      return true;
    }
    var model = module.get(type);
    if (model == null || !seen.add(type)) {
      return false;
    }
    var supers = new ArrayList<String>();
    model.superclass().ifPresent(entry -> supers.add(entry.asInternalName()));
    model.interfaces().forEach(entry -> supers.add(entry.asInternalName()));
    return supers.stream().anyMatch(each -> below(each, ancestor, seen));
  }

  private static String key(String owner, MethodModel method) {
    return owner + "." + method.methodName().stringValue() + method.methodType().stringValue();
  }

  private static int parameterSlots(MethodModel method) {
    int slots = method.flags().has(AccessFlag.STATIC) ? 0 : 1;
    for (var type : method.methodTypeSymbol().parameterList()) {
      slots += type.equals(ConstantDescs.CD_long) || type.equals(ConstantDescs.CD_double) ? 2 : 1;
    }
    return slots;
  }

  /// kotlinc's check that a parameter isn't null, `Intrinsics.checkNotNullParameter(s, "s")`, at
  /// the top of a public function: a Kotlin caller can't pass null, so it decides nothing.
  private static boolean checksAParameter(InvokeInstruction call) {
    return call.owner().asInternalName().equals("kotlin/jvm/internal/Intrinsics")
        && (call.name().equalsString("checkNotNullParameter")
            || call.name().equalsString("checkParameterIsNotNull"))
        && call.type().equalsString("(Ljava/lang/Object;Ljava/lang/String;)V");
  }

  /// kotlinc's `Intrinsics.stringPlus(text, value)`, as a nullable string's `+` and older kotlinc's
  /// string templates are written: text joined with a value's, as a string builder's append is.
  private static boolean joinsText(InvokeInstruction call) {
    return call.owner().asInternalName().equals("kotlin/jvm/internal/Intrinsics")
        && call.name().equalsString("stringPlus")
        && call.type().equalsString("(Ljava/lang/String;Ljava/lang/Object;)Ljava/lang/String;");
  }

  private static boolean isBuilder(String owner) {
    return owner.equals("java/lang/StringBuilder") || owner.equals("java/lang/StringBuffer");
  }

  /// A walk forward over plain code, with each value on the stack marked when it's an object made
  /// here, a new array or string builder, which only this code can see change.
  private final class Walk {
    private final List<CodeElement> code;
    private final OutputCalls outputs;
    private final boolean body;
    private final Set<Integer> freshSlots;
    private final Map<Label, Integer> labels = new HashMap<>();
    private final Map<Label, List<Boolean>> ahead = new HashMap<>();
    private List<Boolean> stack = new ArrayList<>();
    private boolean reached = true;
    private boolean writes;

    Walk(List<CodeElement> code, OutputCalls outputs, boolean body, int parameterSlots) {
      this.code = code;
      this.outputs = outputs;
      this.body = body;
      for (int at = 0; at < code.size(); at++) {
        if (code.get(at) instanceof LabelTarget target) {
          labels.put(target.label(), at);
        }
      }
      this.freshSlots = body ? freshSlots(parameterSlots) : Set.of();
    }

    /// The locals every store to which is of an object just made.
    private Set<Integer> freshSlots(int parameterSlots) {
      var fresh = new HashSet<Integer>();
      var other = new HashSet<Integer>();
      for (int at = 1; at < code.size(); at++) {
        if (code.get(at) instanceof StoreInstruction store) {
          var before = code.get(at - 1);
          boolean made =
              before instanceof NewReferenceArrayInstruction
                  || before instanceof NewPrimitiveArrayInstruction
                  || (before instanceof InvokeInstruction init
                      && init.name().equalsString("<init>")
                      && isBuilder(init.owner().asInternalName()));
          (made ? fresh : other).add(store.slot());
        }
      }
      fresh.removeAll(other);
      fresh.removeIf(slot -> slot < parameterSlots);
      return fresh;
    }

    int height() {
      return stack.size();
    }

    boolean endsClean() {
      return !reached && ahead.isEmpty() && writes;
    }

    boolean over(int from, int to) {
      for (int at = from; at < to; at++) {
        var element = code.get(at);
        boolean fine =
            switch (element) {
              case LabelTarget target ->
                  body ? arrive(target.label()) : !ahead.containsKey(target.label());
              case ExceptionCatch _ -> !body;
              case Instruction instruction -> !reached || step(instruction, at);
              default -> true;
            };
        if (!fine) {
          return false;
        }
      }
      return true;
    }

    private boolean arrive(Label label) {
      var carried = ahead.remove(label);
      if (carried == null) {
        return true;
      }
      if (reached) {
        if (carried.size() != stack.size()) {
          return false;
        }
        for (int each = 0; each < stack.size(); each++) {
          stack.set(each, stack.get(each) && carried.get(each));
        }
      } else {
        stack = new ArrayList<>(carried);
      }
      reached = true;
      return true;
    }

    private boolean step(Instruction instruction, int at) {
      return switch (instruction) {
        case LoadInstruction load -> push(freshSlots.contains(load.slot()));
        case StoreInstruction store -> body && store(store.slot());
        case IncrementInstruction _ -> body;
        case NopInstruction _ -> true;
        case ConstantInstruction _ -> push(false);
        case ConvertInstruction _ -> take(1) && push(false);
        case TypeCheckInstruction check ->
            check.opcode() == Opcode.CHECKCAST ? !stack.isEmpty() : take(1) && push(false);
        case OperatorInstruction operator ->
            take(TextConstants.Follow.effect(operator).takes()) && push(false);
        case FieldInstruction field ->
            switch (field.opcode()) {
              case GETSTATIC -> push(false);
              case GETFIELD -> take(1) && push(false);
              default -> false;
            };
        default -> stepOver(instruction, at);
      };
    }

    /// The rest: arrays and objects made and filled, the stack moved, a call, a return or a jump.
    private boolean stepOver(Instruction instruction, int at) {
      return switch (instruction) {
        case ArrayLoadInstruction _ -> take(2) && push(false);
        case ArrayStoreInstruction _ -> arrayStore();
        case NewPrimitiveArrayInstruction _, NewReferenceArrayInstruction _ ->
            take(1) && push(true);
        case NewObjectInstruction made ->
            isBuilder(made.className().asInternalName()) && push(true);
        case StackInstruction moved -> stack(moved.opcode());
        case InvokeDynamicInstruction call -> concat(call);
        case InvokeInstruction call -> call(call, at);
        case ReturnInstruction ret -> body && ret.opcode() == Opcode.RETURN && end();
        case BranchInstruction jump -> body && jump(jump, at);
        default -> false;
      };
    }

    private boolean store(int slot) {
      if (stack.isEmpty()) {
        return false;
      }
      boolean fresh = stack.removeLast();
      return fresh || !freshSlots.contains(slot);
    }

    private boolean arrayStore() {
      if (stack.size() < 3) {
        return false;
      }
      boolean array = stack.get(stack.size() - 3);
      take(3);
      return array;
    }

    private boolean stack(Opcode opcode) {
      int size = stack.size();
      return switch (opcode) {
        case POP -> take(1);
        case DUP -> size >= 1 && push(stack.get(size - 1));
        case DUP_X1 -> size >= 2 && insert(size - 2, stack.get(size - 1));
        case SWAP -> size >= 2 && insert(size - 2, stack.removeLast());
        default -> false;
      };
    }

    private boolean insert(int index, boolean fresh) {
      stack.add(index, fresh);
      return true;
    }

    private boolean concat(InvokeDynamicInstruction call) {
      return call.bootstrapMethod()
              .owner()
              .descriptorString()
              .equals("Ljava/lang/invoke/StringConcatFactory;")
          && take(call.typeSymbol().parameterCount())
          && push(false);
    }

    private boolean call(InvokeInstruction call, int at) {
      int takes = TextConstants.Follow.effect(call).takes();
      if (stack.size() < takes) {
        return false;
      }
      boolean receiver = takes > 0 && stack.get(stack.size() - takes);
      take(takes);
      if (isBuilder(call.owner().asInternalName())) {
        return builds(call, receiver);
      }
      boolean fine =
          LoggedValues.onlyGivesAValue(call.owner().asInternalName(), call.name().stringValue())
              || joinsText(call)
              || (body && onlyOutput(call, at));
      return fine && (!returns(call) || push(false));
    }

    /// A call of a string builder's: one that reads it, or adds to one made here, which then gives
    /// back that builder.
    private boolean builds(InvokeInstruction call, boolean receiver) {
      var owner = call.owner().asInternalName();
      boolean reads = call.name().equalsString("toString") || call.name().equalsString("length");
      var gives = call.typeSymbol().returnType().descriptorString();
      return (reads || receiver)
          && (!returns(call) || push(!reads && receiver && gives.equals("L" + owner + ";")));
    }

    /// In the method's body, a call that writes output, or calls a method that only does, or reads
    /// a flag, or is kotlinc's check of a parameter.
    private boolean onlyOutput(InvokeInstruction call, int at) {
      if (outputs.writes(at)
          || (!returns(call) && target(call).filter(qualifying::contains).isPresent())) {
        writes = true;
        return true;
      }
      return outputs.readsAFlag(at) || checksAParameter(call);
    }

    private boolean jump(BranchInstruction jump, int at) {
      int target = labels.getOrDefault(jump.target(), -1);
      int tested = tested(jump.opcode());
      if (target <= at || !take(tested) || !carryTo(jump.target())) {
        return false;
      }
      if (tested == 0) {
        reached = false;
        stack = new ArrayList<>();
      }
      return true;
    }

    /// How many values a jump of `opcode` tests: none for a `goto`.
    private static int tested(Opcode opcode) {
      return switch (opcode) {
        case GOTO, GOTO_W -> 0;
        case IF_ICMPEQ,
            IF_ICMPNE,
            IF_ICMPLT,
            IF_ICMPGE,
            IF_ICMPGT,
            IF_ICMPLE,
            IF_ACMPEQ,
            IF_ACMPNE ->
            2;
        default -> 1;
      };
    }

    /// Carries the stack to where a jump lands, a value fresh there only if fresh on every way in.
    private boolean carryTo(Label label) {
      var before = ahead.get(label);
      var carried = new ArrayList<>(stack);
      if (before != null) {
        if (before.size() != carried.size()) {
          return false;
        }
        for (int each = 0; each < carried.size(); each++) {
          carried.set(each, carried.get(each) && before.get(each));
        }
      }
      ahead.put(label, carried);
      return true;
    }

    private boolean end() {
      reached = false;
      stack = new ArrayList<>();
      return true;
    }

    private boolean take(int count) {
      if (stack.size() < count) {
        return false;
      }
      for (int each = 0; each < count; each++) {
        stack.removeLast();
      }
      return true;
    }

    private boolean push(boolean fresh) {
      stack.add(fresh);
      return true;
    }
  }
}
