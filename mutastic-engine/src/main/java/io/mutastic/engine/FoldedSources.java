package io.mutastic.engine;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.SourcePositions;
import com.sun.source.util.TreeScanner;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/// The constant expressions with an operator in one parsed Java file that javac works out in code
/// mutastic mutates: a method's body or a lambda's, as `return 60 * 60 * 24;`, `case LIMIT * 2:` or
/// the `MAX + 1` of `x < MAX + 1`. A field's value, a constructor and an initialiser block are
/// never mutated (only methods and lambdas are), folded or not, so what's in them isn't counted,
/// but a lambda in them is. Annotations aren't code.
final class FoldedSources {
  /// One expression javac works out, written again over values it can't: `p0 * p1 * p2`, with the
  /// type of each `p`.
  ///
  /// @param topLevel the binary name of the top-level class it's in, `com.example.Pricing`
  /// @param item the method it's in as mutastic names one, `Pricing.discount()`; for a lambda in
  ///   other code, the field whose value it's in, `Pricing.RULE`, the constructor, `new Pricing()`,
  ///   or the class, for an initialiser block
  record Folded(String topLevel, String item, List<String> parameterTypes, String expression) {
    Folded {
      parameterTypes = List.copyOf(parameterTypes);
    }
  }

  private final CompilationUnitTree unit;
  private final SourcePositions positions;
  private final ConstantExpressions constants;
  private final CharSequence text;
  private final List<Folded> found = new ArrayList<>();
  private String topLevel = "";

  private FoldedSources(CompilationUnitTree unit, SourcePositions positions) {
    this.unit = unit;
    this.positions = positions;
    this.constants = ConstantVariables.of(unit);
    try {
      this.text = unit.getSourceFile().getCharContent(true);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /// What javac works out in `unit`'s top-level classes that `counted` takes, by binary name.
  static List<Folded> in(
      CompilationUnitTree unit, SourcePositions positions, Predicate<String> counted) {
    var sources = new FoldedSources(unit, positions);
    var packageName = unit.getPackageName() == null ? "" : unit.getPackageName() + ".";
    for (Tree declared : unit.getTypeDecls()) {
      if (declared instanceof ClassTree type) {
        var name = type.getSimpleName().toString();
        if (counted.test(packageName + name)) {
          sources.topLevel = packageName + name;
          sources.members(type, name);
        }
      }
    }
    return List.copyOf(sources.found);
  }

  /// A named class's members: `named` is how mutastic writes it, `Pricing.Rule`.
  private void members(ClassTree type, String named) {
    for (Tree member : type.getMembers()) {
      switch (member) {
        case MethodTree method when method.getBody() != null -> body(method, named);
        case VariableTree field when field.getInitializer() != null ->
            new Lambdas(named + "." + field.getName()).scan(field.getInitializer(), null);
        case ClassTree nested -> members(nested, named + "." + nested.getSimpleName());
        default -> new Lambdas(named).scan(member, null);
      }
    }
  }

  private void body(MethodTree method, String named) {
    var name = method.getName().toString();
    if (name.equals("<init>")) {
      new Lambdas("new " + named + "()").scan(method.getBody(), null);
    } else {
      new Code(named + "." + name + "()").scan(method.getBody(), null);
    }
  }

  /// A class with no name, or a local one, is counted in the item it's declared in.
  private void unnamed(ClassTree type, String item) {
    for (Tree member : type.getMembers()) {
      switch (member) {
        case MethodTree method when method.getBody() != null && !isConstructor(method) ->
            new Code(item).scan(method.getBody(), null);
        default -> new Lambdas(item).scan(member, null);
      }
    }
  }

  private static boolean isConstructor(MethodTree method) {
    return method.getName().contentEquals("<init>");
  }

  private void fold(ExpressionTree expression, String item) {
    var leaves = constants.leaves(expression);
    var types = new ArrayList<String>();
    var written = new StringBuilder();
    long at = positions.getStartPosition(unit, expression);
    for (var leaf : leaves) {
      written.append(text, (int) at, (int) positions.getStartPosition(unit, leaf));
      written.append('p').append(types.size());
      types.add(constants.typeOf(leaf).orElseThrow());
      at = positions.getEndPosition(unit, leaf);
    }
    written.append(text, (int) at, (int) positions.getEndPosition(unit, expression));
    found.add(new Folded(topLevel, item, types, written.toString()));
  }

  /// Code mutastic mutates, a method's body or a lambda's: each constant expression with an
  /// operator, the largest, is one javac works out.
  private final class Code extends TreeScanner<Void, Void> {
    private final String item;

    Code(String item) {
      this.item = item;
    }

    @Override
    public Void scan(Tree tree, Void unused) {
      if (tree instanceof ExpressionTree expression && constants.folds(expression)) {
        fold(expression, item);
        return null;
      }
      return super.scan(tree, null);
    }

    @Override
    public Void visitClass(ClassTree type, Void unused) {
      unnamed(type, item);
      return null;
    }

    @Override
    public Void visitAnnotation(com.sun.source.tree.AnnotationTree annotation, Void unused) {
      return null;
    }
  }

  /// Code mutastic doesn't mutate, but whose lambdas it does.
  private final class Lambdas extends TreeScanner<Void, Void> {
    private final String item;

    Lambdas(String item) {
      this.item = item;
    }

    @Override
    public Void visitLambdaExpression(LambdaExpressionTree lambda, Void unused) {
      new Code(item).scan(lambda.getBody(), null);
      return null;
    }

    @Override
    public Void visitClass(ClassTree type, Void unused) {
      unnamed(type, item);
      return null;
    }
  }
}
