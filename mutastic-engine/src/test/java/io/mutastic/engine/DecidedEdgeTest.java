package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.BuiltIn;
import io.mutastic.api.Mutant;
import io.mutastic.api.Policy;
import io.mutastic.engine.fixture.DecidedEdges;
import java.lang.classfile.ClassFile;
import java.util.List;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;

/// Which boundary mutants are skipped as decided by the test before them (#429). That each skipped
/// one really is equivalent, CardTruthTest checks by running it.
class DecidedEdgeTest {
  @Test
  void skipsOnlyAnEdgeTheTestBeforeDecides() throws Exception {
    var mutations =
        new Mutations(
            ClassFile.of(),
            new Policy(List.of(), List.of(), List.of(), List.of("stronger"), List.of()));
    var bytes = DecidedEdges.class.getResourceAsStream("DecidedEdges.class").readAllBytes();
    var skipped =
        mutations.find(ClassFile.of().parse(bytes)).stream()
            .filter(mutant -> mutant.skipped().filter(DecidedEdge.WHY::equals).isPresent())
            .toList();

    assertThat(skipped)
        .extracting(Mutant::methodName, Mutant::operator)
        .containsExactlyInAnyOrder(
            Tuple.tuple("afterAnOr", BuiltIn.BOUNDARY),
            Tuple.tuple("afterAnAnd", BuiltIn.BOUNDARY),
            Tuple.tuple("afterACall", BuiltIn.BOUNDARY),
            Tuple.tuple("againstZero", BuiltIn.BOUNDARY));
  }
}
