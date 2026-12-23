package io.mutastic.engine;

import io.mutastic.api.BuiltIn;
import io.mutastic.api.Mutant;
import io.mutastic.api.Operator;
import io.mutastic.api.Policy;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.io.Writer;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticListener;
import javax.tools.FileObject;
import javax.tools.ForwardingJavaFileManager;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileManager;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;
import org.jspecify.annotations.Nullable;

/// How many mutants a run's operators would make of what javac works out, had it not: each folded
/// expression is written again as a method over parameters, which javac can't work out, compiled,
/// and the operators asked what they make of it, as they would of the project's code. Only the
/// operators that change an operator count: the method's own call, return and parameters aren't the
/// project's code, and the value javac worked out is in its class file, where the operators that
/// change a constant find it.
final class FoldedCount {
  /// The operators that change what an operator does.
  private static final Set<Operator> OPERATORS =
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

  /// What javac checks, writing nothing, and what it writes.
  private static final List<String> CHECK = List.of("-proc:none", "-XDshould-stop.ifNoError=FLOW");

  private static final List<String> WRITE = List.of("-g", "-proc:none");

  /// The types a value can be handed to `keep` as, each with an overload of its own.
  private static final List<String> KEPT =
      List.of("boolean", "char", "int", "long", "float", "double", "String");

  private FoldedCount() {}

  /// For each item, how many mutants `policy`'s operators would make of what javac worked out in
  /// it; an item with none isn't there.
  static Map<String, Integer> of(List<FoldedSources.Folded> folded, Policy policy) {
    return of(folded, policy, ToolProvider::getSystemJavaCompiler);
  }

  /// As [#of(List, Policy)], by the javac `compiler` gives, which isn't started when nothing was
  /// worked out, as it takes a run a fifth of a second to start.
  static Map<String, Integer> of(
      List<FoldedSources.Folded> folded, Policy policy, Supplier<JavaCompiler> compiler) {
    if (folded.isEmpty()) {
      return Map.of();
    }
    var byClass = new TreeMap<String, List<FoldedSources.Folded>>();
    folded.forEach(one -> byClass.computeIfAbsent(one.topLevel(), _ -> new ArrayList<>()).add(one));
    var sources = new ArrayList<Source>();
    byClass.values().forEach(list -> sources.add(Source.of("Folded" + sources.size(), list)));
    var mutations = new Mutations(ClassFile.of(), policy);
    var counts = new TreeMap<String, Integer>();
    for (var compiled : compiled(sources, compiler.get())) {
      var made = made(mutations, compiled.model());
      compiled
          .source()
          .items()
          .forEach((method, item) -> {
            var mutants = made.get(method);
            if (mutants != null) {
              counts.merge(item, mutants, Integer::sum);
            }
          });
    }
    return counts;
  }

  /// How many mutants the operators that change an operator make in each of `model`'s methods.
  private static Map<String, Integer> made(Mutations mutations, ClassModel model) {
    return mutations.find(model).stream()
        .filter(mutant -> OPERATORS.contains(mutant.operator()))
        .collect(Collectors.groupingBy(Mutant::methodName, Collectors.summingInt(mutant -> 1)));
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

  /// The classes javac compiled without an error. One with an expression javac won't take, as a
  /// type this read differently from javac's, is counted as nothing rather than guessed at: javac
  /// first only checks them all, then writes those it found no error in.
  private static List<Compiled> compiled(List<Source> sources, JavaCompiler compiler) {
    var units = new java.util.LinkedHashMap<JavaFileObject, Source>();
    sources.forEach(source -> units.put(unit(source), source));
    units.keySet().removeAll(compile(compiler, units, CHECK).failed());
    return compile(compiler, units, WRITE).written();
  }

  /// What javac wrote, and the files it found an error in.
  private record Outcome(List<Compiled> written, Set<@Nullable JavaFileObject> failed) {}

  private static Outcome compile(
      JavaCompiler compiler, Map<JavaFileObject, Source> units, List<String> options) {
    if (units.isEmpty()) {
      return new Outcome(List.of(), Set.of());
    }
    var output = new HashMap<String, ByteArrayOutputStream>();
    var standard = compiler.getStandardFileManager(null, java.util.Locale.ROOT, null);
    var failed = new java.util.HashSet<@Nullable JavaFileObject>();
    DiagnosticListener<JavaFileObject> errors =
        diagnostic -> {
          if (diagnostic.getKind() == Diagnostic.Kind.ERROR) {
            failed.add(diagnostic.getSource());
          }
        };
    var files = new InMemory(standard, output);
    compiler.getTask(Writer.nullWriter(), files, errors, options, null, units.keySet()).call();
    return new Outcome(written(units.values(), output), failed);
  }

  /// Each of `sources` javac wrote.
  private static List<Compiled> written(
      java.util.Collection<Source> sources, Map<String, ByteArrayOutputStream> output) {
    var compiled = new ArrayList<Compiled>();
    for (var source : sources) {
      var bytes = output.get(source.name());
      if (bytes != null) {
        compiled.add(new Compiled(source, ClassFile.of().parse(bytes.toByteArray())));
      }
    }
    return compiled;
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
