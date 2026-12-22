package io.mutastic.engine;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePathScanner;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import javax.lang.model.element.Modifier;

/// The constant variables one file declares, by name (JLS 4.12.4): a variable declared `final`, or
/// an interface's field, of a primitive type or `String`, whose value is a constant expression. A
/// name the file also gives anything else (a parameter, another variable, a constant of another
/// type) isn't taken for a constant anywhere in it, as which one a use means is javac's to say.
final class ConstantVariables {
  private final Map<String, java.util.List<Candidate>> candidates = new HashMap<>();
  private final Set<String> others = new HashSet<>();
  private final Set<String> classes = new HashSet<>();

  private record Candidate(String type, ExpressionTree value) {}

  private ConstantVariables() {}

  /// What javac can work out in `unit`, from the constants it declares.
  static ConstantExpressions of(CompilationUnitTree unit) {
    var variables = new ConstantVariables();
    new Declarations(variables).scan(unit, null);
    return variables.resolved();
  }

  private void declared(VariableTree variable, boolean implicitlyFinal) {
    var name = variable.getName().toString();
    var type =
        variable.getType() == null
            ? java.util.Optional.<String>empty()
            : ConstantExpressions.constantType(variable.getType());
    boolean isFinal =
        implicitlyFinal || variable.getModifiers().getFlags().contains(Modifier.FINAL);
    if (!isFinal || type.isEmpty() || variable.getInitializer() == null) {
      others.add(name);
      return;
    }
    candidates
        .computeIfAbsent(name, _ -> new java.util.ArrayList<>())
        .add(new Candidate(type.get(), variable.getInitializer()));
  }

  /// The names whose every declaration is a constant of one type, its value a constant expression
  /// over constants, found until no more are: a constant may be declared after one that names it.
  private ConstantExpressions resolved() {
    var constants = new HashMap<String, String>();
    boolean grew = true;
    while (grew) {
      grew = false;
      var known = new ConstantExpressions(constants, classes);
      for (var entry : candidates.entrySet()) {
        var name = entry.getKey();
        if (!others.contains(name)
            && !constants.containsKey(name)
            && allConstant(entry.getValue(), known)) {
          constants.put(name, entry.getValue().getFirst().type());
          grew = true;
        }
      }
    }
    return new ConstantExpressions(constants, classes);
  }

  private static boolean allConstant(
      java.util.List<Candidate> declared, ConstantExpressions known) {
    var type = declared.getFirst().type();
    return declared.stream()
        .allMatch(candidate ->
            candidate.type().equals(type) && known.typeOf(candidate.value()).isPresent());
  }

  /// Every variable the file declares, and every class.
  private static final class Declarations extends TreePathScanner<Void, Void> {
    private final ConstantVariables variables;

    Declarations(ConstantVariables variables) {
      this.variables = variables;
    }

    @Override
    public Void visitClass(ClassTree type, Void unused) {
      variables.classes.add(type.getSimpleName().toString());
      super.visitClass(type, null);
      return null;
    }

    @Override
    public Void visitVariable(VariableTree variable, Void unused) {
      var parent = getCurrentPath().getParentPath().getLeaf();
      boolean interfaceField =
          parent instanceof ClassTree type
              && (type.getKind() == Tree.Kind.INTERFACE
                  || type.getKind() == Tree.Kind.ANNOTATION_TYPE);
      variables.declared(variable, interfaceField);
      super.visitVariable(variable, null);
      return null;
    }
  }
}
