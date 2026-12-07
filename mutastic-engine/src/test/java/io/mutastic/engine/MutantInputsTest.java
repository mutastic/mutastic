package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.api.BuiltIn;
import io.mutastic.api.Mutant;
import io.mutastic.api.Policy;
import java.lang.classfile.ClassFile;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/// Which of a comparison's operands are its method's inputs (decision 78), as a boundary card's fix
/// may name them: a parameter the method never stores to, or a field reached from one; never the
/// receiver's field, a local, or what a lambda captures.
class MutantInputsTest {
  private static final String SOURCE =
      """
      package demo;
      class Inputs {
        record Order(int total) {}
        static final class Box { int size; }
        int limit = 3;

        static int parameter(int total) { return total > 3 ? 1 : 0; }
        static int fieldOfOne(Box box) { return box.size > 3 ? 1 : 0; }
        static int accessor(Order order) { return order.total() > 3 ? 1 : 0; }
        int receiversField(int total) { return limit > 3 ? 1 : total; }
        int instanceParameter(int total) { return total > limit ? 1 : 0; }
        static int local(int total) { int best = total * 2; return best > 3 ? 1 : 0; }
        static int stored(int total) { total = total - 1; return total > 3 ? 1 : 0; }
        static int stepped(int total) { total++; return total > 3 ? 1 : 0; }
        static int wide(long big, int total) { return total > 3 ? 1 : 0; }
        static long wideItself(long big) { return big > 3L ? 1 : 0; }
        static boolean captured(int total, java.util.List<Integer> all) {
          return all.stream().anyMatch(each -> each > total);
        }
      }
      """;

  private static Map<String, List<String>> inputs;

  @BeforeAll
  static void compile() throws Exception {
    var classes = Javac.compile(List.of(new Javac.Source("demo.Inputs", SOURCE)), List.of(), "-g");
    var model = ClassFile.of().parse(Objects.requireNonNull(classes.get("demo.Inputs")));
    var mutations =
        new Mutations(
            ClassFile.of(),
            new Policy(List.of(), List.of(), List.of(), List.of("defaults"), List.of()));
    inputs =
        mutations.find(model).stream()
            .filter(mutant -> mutant.operator() == BuiltIn.BOUNDARY)
            .collect(
                Collectors.toMap(Mutant::methodName, Mutant::inputs, (first, second) -> first));
  }

  @Test
  void aParameterAndAFieldReachedFromOneAreInputs() {
    assertThat(inputs.get("parameter")).containsExactly("total");
    assertThat(inputs.get("fieldOfOne")).containsExactly("box.size");
    assertThat(inputs.get("instanceParameter")).containsExactly("total");
    // After a long, which takes two slots.
    assertThat(inputs.get("wide")).containsExactly("total");
    assertThat(inputs.get("wideItself")).containsExactly("big");
  }

  @Test
  void theReceiversFieldALocalAndAParameterTheMethodChangesAreNot() {
    assertThat(inputs.get("receiversField")).isEmpty();
    assertThat(inputs.get("local")).isEmpty();
    assertThat(inputs.get("stored")).isEmpty();
    assertThat(inputs.get("stepped")).isEmpty();
    // A call's result isn't a field, though a record's accessor returns one.
    assertThat(inputs.get("accessor")).isEmpty();
  }

  /// A lambda's method has what it captures as parameters, though the source has them as the
  /// enclosing method's.
  @Test
  void whatALambdaCapturesIsNot() {
    assertThat(inputs)
        .hasEntrySatisfying("lambda$captured$0", found -> assertThat(found).isEmpty());
  }
}
