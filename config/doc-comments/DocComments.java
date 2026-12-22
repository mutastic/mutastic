import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ModifiersTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.Trees;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import javax.lang.model.element.Modifier;
import javax.tools.ToolProvider;

/// Fails when a public declaration has no doc comment: the lint the contract's D6 asks each edition
/// for (decision 84). It asks for the comment only, never for `@param` or `@return` tags that
/// repeat the signature.
///
/// Checkstyle's `MissingJavadocType`, `MissingJavadocMethod` and `JavadocVariable` would hold it,
/// but they don't read `///` comments, the only kind this code uses, and report every one as
/// missing. Once they do (checkstyle/checkstyle#16100), use them and delete this. doclint reads
/// `///`, but has one switch for a missing comment and for a missing tag. So this asks javac's own
/// parser, which needs no class path.
///
/// Run as a source file, with the folders to check: `java DocComments.java api/src/main/java …`.
final class DocComments {
  private DocComments() {}

  public static void main(String[] folders) throws Exception {
    var files = new ArrayList<Path>();
    for (var folder : folders) {
      try (Stream<Path> found = Files.walk(Path.of(folder))) {
        found.filter(file -> file.toString().endsWith(".java")).sorted().forEach(files::add);
      }
    }
    // A check that found nothing to check checked nothing.
    if (files.isEmpty()) {
      System.err.println("No Java source in " + String.join(", ", folders));
      System.exit(1);
    }
    var compiler = ToolProvider.getSystemJavaCompiler();
    try (var manager = compiler.getStandardFileManager(null, null, null)) {
      var task =
          (JavacTask)
              compiler.getTask(
                  null,
                  manager,
                  null,
                  List.of("-proc:none"),
                  null,
                  manager.getJavaFileObjectsFromPaths(files));
      var scan = new Scan(Trees.instance(task));
      for (var unit : task.parse()) {
        scan.scan(new TreePath(unit), null);
      }
      scan.missing.forEach(System.err::println);
      if (!scan.missing.isEmpty()) {
        System.err.println(
            scan.missing.size()
                + " public declarations have no doc comment. Say with `///` what each is for.");
        System.exit(1);
      }
      System.out.println("Every public declaration has a doc comment: " + scan.declared);
    }
  }

  /// Goes through a file's public types and their public members. A public member of a type that
  /// isn't public is out of reach, so it isn't one of them, nor is anything inside a method.
  private static final class Scan extends TreePathScanner<Void, Void> {
    final List<String> missing = new ArrayList<>();
    int declared;
    private final Trees trees;

    Scan(Trees trees) {
      this.trees = trees;
    }

    @Override
    public Void visitClass(ClassTree type, Void unused) {
      if (!isPublic(type.getModifiers())) {
        return null;
      }
      check(type, type.getSimpleName().toString());
      return super.visitClass(type, null);
    }

    @Override
    public Void visitMethod(MethodTree method, Void unused) {
      // An overriding method has the comment of the one it overrides.
      boolean overrides =
          method.getModifiers().getAnnotations().stream()
              .anyMatch(each -> each.getAnnotationType().toString().equals("Override"));
      if (isPublic(method.getModifiers()) && !overrides) {
        boolean constructor = method.getName().contentEquals("<init>");
        check(method, constructor ? "the constructor" : method.getName() + "()");
      }
      return null;
    }

    @Override
    public Void visitVariable(VariableTree field, Void unused) {
      if (isPublic(field.getModifiers()) && !isRecordComponent(field)) {
        check(field, field.getName().toString());
      }
      return null;
    }

    /// Whether it's public: said to be, or in an interface, whose members are unless private.
    private boolean isPublic(ModifiersTree modifiers) {
      var flags = modifiers.getFlags();
      if (flags.contains(Modifier.PUBLIC)) {
        return true;
      }
      return !flags.contains(Modifier.PRIVATE)
          && getCurrentPath().getParentPath().getLeaf() instanceof ClassTree outer
          && (outer.getKind() == Tree.Kind.INTERFACE
              || outer.getKind() == Tree.Kind.ANNOTATION_TYPE);
    }

    /// A record's component has no comment of its own: the record's says it, with `@param`.
    private boolean isRecordComponent(VariableTree field) {
      return getCurrentPath().getParentPath().getLeaf() instanceof ClassTree outer
          && outer.getKind() == Tree.Kind.RECORD
          && !field.getModifiers().getFlags().contains(Modifier.STATIC);
    }

    private void check(Tree tree, String name) {
      declared++;
      if (trees.getDocComment(getCurrentPath()) == null) {
        CompilationUnitTree unit = getCurrentPath().getCompilationUnit();
        long at = trees.getSourcePositions().getStartPosition(unit, tree);
        missing.add(
            Path.of(unit.getSourceFile().getName())
                + ":"
                + unit.getLineMap().getLineNumber(at)
                + ": "
                + name);
      }
    }
  }
}
