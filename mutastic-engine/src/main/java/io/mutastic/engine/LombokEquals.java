package io.mutastic.engine;

import io.mutastic.api.Filter;
import io.mutastic.api.Skip;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.Instruction;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.LoadInstruction;
import java.lang.classfile.instruction.TypeCheckInstruction;
import java.lang.reflect.AccessFlag;
import java.util.List;
import java.util.Optional;

/// The `equals` and `canEqual` Lombok writes for `@Data` and `@EqualsAndHashCode` before 1.18.34,
/// which mark nothing as Lombok's: from 1.18.34 they carry `@lombok.Generated`, which
/// [AnnotatedSkips] already skips. Told by `canEqual`'s shape, Lombok's own: a protected
/// `canEqual(Object)` that's only `return other instanceof Self`, and an `equals(Object)` that asks
/// it. Code a person writes is almost never shaped so, and a class with no such `canEqual` keeps
/// its `equals` mutants.
final class LombokEquals implements Filter {
  private static final String OBJECT_TO_BOOLEAN = "(Ljava/lang/Object;)Z";

  @Override
  public String id() {
    return "mutastic:lombok-equals";
  }

  @Override
  public Optional<Skip> skip(ClassModel owner, MethodModel method) {
    if (!method.methodType().stringValue().equals(OBJECT_TO_BOOLEAN) || !hasLombokCanEqual(owner)) {
      return Optional.empty();
    }
    var name = method.methodName().stringValue();
    if (name.equals("canEqual") || (name.equals("equals") && asksCanEqual(owner, method))) {
      return Optional.of(
          new Skip(
              Skip.Kind.GENERATED,
              "Lombok wrote it: `%s()`, as Lombok before 1.18.34 writes it unmarked"
                  .formatted(name)));
    }
    return Optional.empty();
  }

  /// Whether `owner` has Lombok's `canEqual`: protected, and only `return other instanceof Self`.
  static boolean hasLombokCanEqual(ClassModel owner) {
    var self = owner.thisClass().asInternalName();
    return owner.methods().stream()
        .filter(method -> method.methodName().stringValue().equals("canEqual"))
        .filter(method -> method.methodType().stringValue().equals(OBJECT_TO_BOOLEAN))
        .filter(method -> method.flags().has(AccessFlag.PROTECTED))
        .anyMatch(method -> isInstanceOfSelf(instructions(method), self));
  }

  private static boolean isInstanceOfSelf(List<Instruction> code, String self) {
    return code.size() == 3
        && code.get(0) instanceof LoadInstruction load
        && load.slot() == 1
        && code.get(1) instanceof TypeCheckInstruction check
        && check.opcode() == Opcode.INSTANCEOF
        && check.type().asInternalName().equals(self)
        && code.get(2).opcode() == Opcode.IRETURN;
  }

  /// Whether `equals` calls the class's own `canEqual`, as Lombok's does on the other object.
  private static boolean asksCanEqual(ClassModel owner, MethodModel equals) {
    var self = owner.thisClass().asInternalName();
    return instructions(equals).stream()
        .anyMatch(
            instruction ->
                instruction instanceof InvokeInstruction call
                    && call.owner().asInternalName().equals(self)
                    && call.name().stringValue().equals("canEqual"));
  }

  private static List<Instruction> instructions(MethodModel method) {
    return method
        .code()
        .map(
            code ->
                code.elementList().stream()
                    .filter((CodeElement element) -> element instanceof Instruction)
                    .map(Instruction.class::cast)
                    .toList())
        .orElse(List.of());
  }
}
