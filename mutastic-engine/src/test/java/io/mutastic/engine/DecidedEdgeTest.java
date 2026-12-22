package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.BuiltIn;
import io.mutastic.api.Mutant;
import io.mutastic.api.Policy;
import io.mutastic.engine.fixture.DecidedEdges;
import java.lang.classfile.ClassFile;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.Label;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.util.List;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;

/// Which boundary mutants are skipped as decided by the test before them (#429). That each skipped
/// one really is equivalent, CardTruthTest checks by running it.
class DecidedEdgeTest {
  @Test
  void skipsOnlyAnEdgeTheTestBeforeDecides() throws Exception {
    var bytes = DecidedEdges.class.getResourceAsStream("DecidedEdges.class").readAllBytes();

    var skipped = skippedIn(bytes);

    assertThat(skipped)
        .extracting(Mutant::methodName, Mutant::operator)
        .containsExactlyInAnyOrder(
            Tuple.tuple("afterAnOr", BuiltIn.BOUNDARY),
            Tuple.tuple("afterAnAnd", BuiltIn.BOUNDARY),
            Tuple.tuple("afterACall", BuiltIn.BOUNDARY),
            Tuple.tuple("againstZero", BuiltIn.BOUNDARY));
  }

  /// `a > 0 || a > 2` with a line number between its tests, as a compiler may put one, and a test
  /// that starts its method, with nothing before it.
  @Test
  void readsPastALineNumberAndStopsAtTheStart() {
    var bytes =
        ClassFile.of()
            .build(
                ClassDesc.of("Built"),
                type ->
                    type.withMethodBody(
                            "lined", INT_TO_INT, ClassFile.ACC_STATIC, DecidedEdgeTest::lined)
                        .withMethodBody(
                            "first", INT_TO_INT, ClassFile.ACC_STATIC, DecidedEdgeTest::first));

    assertThat(skippedIn(bytes)).extracting(Mutant::methodName).containsExactly("lined");
  }

  private static final MethodTypeDesc INT_TO_INT =
      MethodTypeDesc.of(ConstantDescs.CD_int, ConstantDescs.CD_int);

  /// `if (a > 0 || a > 2) return 1; return 2;`, a line number before `a > 2`.
  private static void lined(CodeBuilder code) {
    var body = code.newLabel();
    code.iload(0).ifgt(body).lineNumber(2);
    returnsByEdge(code, body);
  }

  /// `if (a > 2) return 1; return 2;`, the test the method's first instruction.
  private static void first(CodeBuilder code) {
    returnsByEdge(code, code.newLabel());
  }

  /// `a > 2`'s test, then `return 1` at `body` and `return 2` past it.
  private static void returnsByEdge(CodeBuilder code, Label body) {
    var past = code.newLabel();
    code.iload(0).iconst_2().if_icmple(past).labelBinding(body).iconst_1().ireturn();
    code.labelBinding(past).iconst_2().ireturn();
  }

  /// The mutants of `bytes` skipped as decided by the test before them.
  private static List<Mutant> skippedIn(byte[] bytes) {
    var mutations =
        new Mutations(
            ClassFile.of(),
            new Policy(List.of(), List.of(), List.of(), List.of("stronger"), List.of()));
    return mutations.find(ClassFile.of().parse(bytes)).stream()
        .filter(mutant -> mutant.skipped().filter(DecidedEdge.WHY::equals).isPresent())
        .toList();
  }
}
