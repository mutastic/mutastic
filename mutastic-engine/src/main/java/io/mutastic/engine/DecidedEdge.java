package io.mutastic.engine;

import io.mutastic.api.BuiltIn;
import io.mutastic.api.Operator;
import java.lang.classfile.CodeElement;
import java.lang.classfile.Instruction;
import java.lang.classfile.TypeKind;
import java.lang.classfile.instruction.BranchInstruction;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.LabelTarget;
import java.lang.classfile.instruction.LoadInstruction;
import java.util.List;
import java.util.Optional;

/// An equivalent boundary mutant of a test that the test before it already decides at the edge.
///
/// In `if (a > 0 || a > 2)`, `a > 2` made `a >= 2` differs only when `a == 2`, and there `a > 0`
/// already holds, so the `||` never asks `a > 2`. The same goes for `a > 0 && a > 2`, where `a > 0`
/// fails at 2. No test can catch such a mutant.
///
/// The bytecode shows it, whatever the source: the changed test compares an `int` local with a
/// constant (or zero), and is reached only by falling through the jump just before it, with no
/// label between, which tests the same local and jumps whenever it equals that constant. Where it
/// jumps to doesn't matter: at the edge the changed test isn't run. The jump before may also call a
/// static method of this class whose whole body is such a comparison ([ImpliedOr]'s first tests).
final class DecidedEdge {
  /// Why such a mutant is skipped: the one case where it differs, and why that can't happen.
  static final String WHY =
      "equivalent: differs only when the value is this test's edge. That can't happen because"
          + " the test before it already decides that value, so this one never sees it.";

  private DecidedEdge() {}

  /// The local a test compares, the constant it compares it with, and where its load is.
  private record Edge(int slot, int value, int start) {}

  /// Why the mutant `operator` makes at the site shouldn't run, if it only moves an edge that the
  /// test before it decides.
  static Optional<String> reason(Operator operator, ImpliedOr.Site site) {
    if (operator != BuiltIn.BOUNDARY
        || !(site.code().get(site.at()) instanceof BranchInstruction)) {
      return Optional.empty();
    }
    return edgeOf(site.code(), site.at()).filter(edge -> decidedBefore(site, edge)).map(_ -> WHY);
  }

  /// Whether the jump just before the edge's test, with nothing between, tests the same local and
  /// jumps when it's at the edge.
  private static boolean decidedBefore(ImpliedOr.Site site, Edge edge) {
    return indexBefore(site.code(), edge.start())
        .filter(jump -> site.code().get(jump) instanceof BranchInstruction)
        .flatMap(jump ->
            ImpliedOr.firstTest(
                new ImpliedOr.Site(site.owner(), site.code(), jump),
                (BranchInstruction) site.code().get(jump)))
        .filter(test -> test.slot() == edge.slot() && test.holds().has(edge.value()))
        .isPresent();
  }

  /// The test at `code[at]`: `load x; push c; IF_ICMPxx`, or `load x; IFxx` against zero.
  private static Optional<Edge> edgeOf(List<CodeElement> code, int at) {
    var opcode = ((Instruction) code.get(at)).opcode().name();
    var before = indexBefore(code, at);
    if (before.isEmpty()) {
      return Optional.empty();
    }
    if (opcode.startsWith("IF_ICMP")
        && code.get(before.get()) instanceof ConstantInstruction constant
        && constant.constantValue() instanceof Integer value) {
      return indexBefore(code, before.get())
          .flatMap(start -> intLoaded(code, start).map(slot -> new Edge(slot, value, start)));
    }
    return opcode.length() == 4 && opcode.startsWith("IF")
        ? intLoaded(code, before.get()).map(slot -> new Edge(slot, 0, before.get()))
        : Optional.empty();
  }

  /// The slot `code[at]` loads, if it loads an `int`.
  private static Optional<Integer> intLoaded(List<CodeElement> code, int at) {
    return code.get(at) instanceof LoadInstruction load && load.typeKind() == TypeKind.INT
        ? Optional.of(load.slot())
        : Optional.empty();
  }

  /// Where the instruction before `code[at]` is; none at a label, where other code can jump in.
  private static Optional<Integer> indexBefore(List<CodeElement> code, int at) {
    for (int index = at - 1; index >= 0; index--) {
      if (code.get(index) instanceof LabelTarget) {
        return Optional.empty();
      }
      if (code.get(index) instanceof Instruction) {
        return Optional.of(index);
      }
    }
    return Optional.empty();
  }
}
