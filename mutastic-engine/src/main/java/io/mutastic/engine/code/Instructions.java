package io.mutastic.engine.code;

import java.lang.classfile.CodeElement;
import java.lang.classfile.Instruction;
import java.lang.classfile.instruction.LabelTarget;
import java.util.ArrayList;
import java.util.List;

/// The instructions that follow a place in a method's code.
public final class Instructions {
  private Instructions() {}

  /// The next `count` instructions after `code[at]`, up to the first label: line numbers and the
  /// like left out, and fewer when a label comes first.
  public static List<Instruction> after(List<CodeElement> code, int at, int count) {
    var found = new ArrayList<Instruction>();
    for (int index = at + 1; index < code.size() && found.size() < count; index++) {
      var element = code.get(index);
      if (element instanceof LabelTarget) {
        break;
      }
      if (element instanceof Instruction instruction) {
        found.add(instruction);
      }
    }
    return found;
  }
}
