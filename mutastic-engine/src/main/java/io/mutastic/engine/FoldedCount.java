package io.mutastic.engine;

import io.mutastic.api.BuiltIn;
import io.mutastic.api.Mutant;
import io.mutastic.api.Policy;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import javax.tools.DiagnosticCollector;
import javax.tools.FileObject;
import javax.tools.ForwardingJavaFileManager;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileManager;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

/// How many mutants a run's operators would make of what javac works out, had it not: each folded
/// expression is written again as a method over parameters, which javac can't work out, compiled,
/// and the operators asked what they make of it, as they would of the project's code. Only the
/// operators that change an operator count: the method's own call, return and parameters aren't the
/// project's code, and the value javac worked out is in its class file, where the operators that
/// change a constant find it.
final class FoldedCount {
  /// The operators that change what an operator does.
  private static final Set<BuiltIn> OPERATORS =
      Set.of(
          BuiltIn.BOUNDARY,
          BuiltIn.COMPARISON,
          BuiltIn.OTHER_COMPARISON,
          BuiltIn.MATH,
          BuiltIn.REMOVE_CONDITIONAL,
          BuiltIn.LOGICAL_CONNECTOR,
          BuiltIn.ARITHMETIC_REPLACEMENT,
          BuiltIn.OTHER_ARITHMETIC,
          BuiltIn.BITWISE,
          BuiltIn.KEEP_OPERAND,
          BuiltIn.REMOVE_NEGATION);

  /// The types a value can be handed to `keep` as, each with an overload of its own.
  private static final List<String> KEPT =
      List.of("boolean", "char", "int", "long", "float", "double", "String");

  private FoldedCount() {}

  /// For each item, how many mutants `policy`'s operators would make of what javac worked out in
  /// it; an item with none isn't there.
  static Map<String, Integer> of(List<FoldedSources.Folded> folded, Policy policy) {
    var byClass = new TreeMap<String, List<FoldedSources.Folded>>();
    folded.forEach(one -> byClass.computeIfAbsent(one.topLevel(), _ -> new ArrayList<>()).add(one));
    var sources = new ArrayList<Source>();
    byClass.values().forEach(list -> sources.add(Source.of("Folded" + sources.size(), list)));
    var mutations = new Mutations(ClassFile.of(), policy);
    var counts = new TreeMap<String, Integer>();
    for (var compiled : compiled(sources)) {
      var model = compiled.model();
      mutations.prepare(List.of(model));
      for (Mutant mutant : mutations.find(model)) {
        var item = compiled.source().items().get(mutant.methodName());
        if (item != null && counts(mutant)) {
          counts.merge(item, 1, Integer::sum);
        }
      }
    }
    return counts;
  }

  private static boolean counts(Mutant mutant) {
    return mutant.operator() instanceof BuiltIn builtIn
        && OPERATORS.contains(builtIn)
        && mutant.skipped().isEmpty();
  }

  /// One class to compile, `Folded0`, with a method `f0` for each expression, and the item each
  /// method's expression is in.
  private record Source(String name, String code, Map<String, String> items) {
    static Source of(String name, List<FoldedSources.Folded> folded) {
      var code = new StringBuilder("final class ").append(name).append(" {\n");
      for (var type : KEPT) {
        code.append("  static void keep(").append(type).append(" value) {}\n");
      }
      var items = new HashMap<String, String>();
      for (var one : folded) {
        var method = "f" + items.size();
        items.put(method, one.item());
        code.append("  static void ").append(method).append('(');
        for (int at = 0; at < one.parameterTypes().size(); at++) {
          code.append(at == 0 ? "" : ", ")
              .append(one.parameterTypes().get(at))
              .append(" p")
              .append(at);
        }
        code.append(") {\n    keep(").append(one.expression()).append(");\n  }\n");
      }
      return new Source(name, code.append("}\n").toString(), Map.copyOf(items));
    }
  }

  private record Compiled(Source source, ClassModel model) {}

  /// The classes that compile: a file whose expression javac won't take, as a type this read
  /// differently from javac's, is left out, so it's counted as nothing rather than guessed at.
  private static List<Compiled> compiled(List<Source> sources) {
    var compiler = ToolProvider.getSystemJavaCompiler();
    var first = compile(compiler, sources);
    if (first.failed().isEmpty()) {
      return first.compiled();
    }
    var kept = sources.stream().filter(source -> !first.failed().contains(source.name())).toList();
    var again = compile(compiler, kept);
    return again.failed().isEmpty() ? again.compiled() : List.of();
  }

  private record Outcome(List<Compiled> compiled, Set<String> failed) {}

  private static Outcome compile(JavaCompiler compiler, List<Source> sources) {
    if (sources.isEmpty()) {
      return new Outcome(List.of(), Set.of());
    }
    var diagnostics = new DiagnosticCollector<JavaFileObject>();
    var output = new HashMap<String, ByteArrayOutputStream>();
    var standard = compiler.getStandardFileManager(diagnostics, java.util.Locale.ROOT, null);
    var units = sources.stream().map(FoldedCount::unit).toList();
    boolean ok =
        compiler
            .getTask(
                null,
                new InMemory(standard, output),
                diagnostics,
                List.of("-g", "-proc:none"),
                null,
                units)
            .call();
    var failed = failed(diagnostics, ok, sources);
    return new Outcome(kept(sources, output, failed), failed);
  }

  /// The classes javac found an error in; all of them when it failed without naming one.
  private static Set<String> failed(
      DiagnosticCollector<JavaFileObject> diagnostics, boolean ok, List<Source> sources) {
    var failed = new java.util.HashSet<String>();
    diagnostics.getDiagnostics().stream()
        .filter(diagnostic -> diagnostic.getKind() == javax.tools.Diagnostic.Kind.ERROR)
        .filter(diagnostic -> diagnostic.getSource() != null)
        .forEach(diagnostic -> failed.add(nameOf(diagnostic.getSource())));
    if (!ok && failed.isEmpty()) {
      sources.forEach(source -> failed.add(source.name()));
    }
    return failed;
  }

  private static List<Compiled> kept(
      List<Source> sources, Map<String, ByteArrayOutputStream> output, Set<String> failed) {
    var compiled = new ArrayList<Compiled>();
    for (var source : sources) {
      var bytes = output.get(source.name());
      if (bytes != null && !failed.contains(source.name())) {
        compiled.add(new Compiled(source, ClassFile.of().parse(bytes.toByteArray())));
      }
    }
    return compiled;
  }

  private static String nameOf(JavaFileObject file) {
    var path = file.toUri().getPath();
    return path.substring(path.lastIndexOf('/') + 1).replace(".java", "");
  }

  private static JavaFileObject unit(Source source) {
    return new SimpleJavaFileObject(
        URI.create("string:///" + source.name() + ".java"), JavaFileObject.Kind.SOURCE) {
      @Override
      public CharSequence getCharContent(boolean ignoreEncodingErrors) {
        return source.code();
      }
    };
  }

  /// Keeps each class javac writes in memory, by its name: nothing is written to the project.
  private static final class InMemory extends ForwardingJavaFileManager<JavaFileManager> {
    private final Map<String, ByteArrayOutputStream> output;

    InMemory(JavaFileManager standard, Map<String, ByteArrayOutputStream> output) {
      super(standard);
      this.output = output;
    }

    @Override
    public JavaFileObject getJavaFileForOutput(
        Location location, String className, JavaFileObject.Kind kind, FileObject sibling) {
      return new SimpleJavaFileObject(URI.create("mem:///" + className + kind.extension), kind) {
        @Override
        public OutputStream openOutputStream() {
          return output.computeIfAbsent(className, _ -> new ByteArrayOutputStream());
        }
      };
    }
  }
}
