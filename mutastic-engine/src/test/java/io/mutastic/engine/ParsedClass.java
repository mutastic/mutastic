package io.mutastic.engine;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.JavacTask;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.util.List;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

/// A class parsed as `ConstantVariables` reads one, and the value of its last field: the expression
/// a test asks about.
record ParsedClass(ConstantExpressions constants, ExpressionTree value) {
  /// `Fixture`, which declares the constants `I` (`int`), `L` (`long`), `B` (`byte`), `C` (`char`),
  /// `D` (`double`), `S` (`String`) and `T` (`boolean`), an interface `Shapes` with the constant
  /// `MAX`, and the variable `x`, which isn't one; then `v`, whose value is `expression`.
  static ParsedClass withValue(String expression) {
    return of(
        """
        class Fixture {
          static final int I = 1;
          static final long L = 2L;
          static final byte B = 3;
          static final char C = 'c';
          static final double D = 4.0;
          static final String S = "s";
          static final boolean T = true;
          int x = 5;
          interface Shapes { int MAX = 10; }
          Object v = %s;
        }
        """
            .formatted(expression));
  }

  /// `source`, one top-level class, whose last member is a field with a value.
  static ParsedClass of(String source) {
    JavaFileObject file =
        new SimpleJavaFileObject(URI.create("string:///Fixture.java"), JavaFileObject.Kind.SOURCE) {
          @Override
          public CharSequence getCharContent(boolean ignoreEncodingErrors) {
            return source;
          }
        };
    var compiler = ToolProvider.getSystemJavaCompiler();
    var task = (JavacTask) compiler.getTask(null, null, null, List.of(), null, List.of(file));
    try {
      var unit = task.parse().iterator().next();
      var type = (ClassTree) unit.getTypeDecls().getFirst();
      var value = (VariableTree) type.getMembers().getLast();
      return new ParsedClass(ConstantVariables.of(unit), value.getInitializer());
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
