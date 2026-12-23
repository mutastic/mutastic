package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.Instruction;
import java.lang.classfile.MethodModel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;

/// What kotlinc works out, read from a Kotlin source and held to kotlinc's own class files: each
/// folder of `src/test/resources/folded-kotlin` has a source and its classes, compiled by kotlinc
/// 2.2.21 with `-jvm-target 17`. After changing a source, or to check a new Kotlin,
/// `sh scripts/kotlin-fixtures.sh` compiles every source again with the kotlinc on the PATH and
/// runs this test; with a new Kotlin, the version here changes with the classes.
class KotlinSourcesTest {
  private static final Path FIXTURE = Path.of("src/test/resources/folded-kotlin");

  /// The instructions an operator leaves when kotlinc doesn't work it out.
  private static final Pattern OPERATION =
      Pattern.compile(
          "[ILFD](ADD|SUB|MUL|DIV|REM|NEG|SHL|SHR|USHR|AND|OR|XOR)"
              + "|LCMP|[FD]CMP[GL]|IF_.*|IF(EQ|NE|LT|GE|GT|LE)");

  /// What a case's name says of it: `folds3Try`, `mixed1Loop`, `keepsCall` or
  /// `missesStringEquality`.
  private static final Pattern CASE =
      Pattern.compile("(?<kind>folds|mixed|keeps|misses)(?<count>\\d*)[A-Z]\\w*");

  /// A `folds` case's every operator is worked out, and each expression is counted, as many as its
  /// name says if it says; a `mixed` case keeps some, and has as many counted as it says; a `keeps`
  /// case's none are worked out, and a `misses` case's are, but none is counted. Each counted
  /// method is one its class file has.
  @Test
  void countsWhatKotlincWorksOutAndNothingElse() throws IOException {
    var wrong = new ArrayList<String>();
    try (var folders = Files.list(FIXTURE)) {
      for (var folder : folders.sorted().toList()) {
        wrong.addAll(wrong(folder));
      }
    }

    assertThat(wrong).isEmpty();
  }

  /// What one folder's source and class files disagree on.
  private static List<String> wrong(Path folder) throws IOException {
    var classes = classes(folder);
    var found = found(folder);
    var counted =
        found.stream()
            .collect(
                Collectors.groupingBy(
                    folded -> caseOf(folded.item()), TreeMap::new, Collectors.counting()));
    var cases = cases(classes.values());
    var wrong = new ArrayList<String>();
    cases.forEach((name, operations) -> wrong.addAll(wrong(name, operations, counted)));
    counted.keySet().stream()
        .filter(name -> !cases.containsKey(name))
        .forEach(name -> wrong.add(name + " is counted, but no method is it"));
    found.stream()
        .map(FoldedSources.Folded::item)
        .filter(item -> item.endsWith("()") && !hasMethod(classes, item))
        .forEach(item -> wrong.add(item + " is counted, but its class has no such method"));
    return wrong;
  }

  /// What's wrong with the case `name`, with `operations` kept, by what its name says.
  private static List<String> wrong(String name, long operations, Map<String, Long> counted) {
    var matcher = CASE.matcher(name);
    if (!matcher.matches()) {
      return List.of();
    }
    long count = counted.getOrDefault(name, 0L);
    var expected = matcher.group("count");
    boolean right =
        switch (matcher.group("kind")) {
          case "folds" ->
              operations == 0
                  && count > 0
                  && (expected.isEmpty() || count == Long.parseLong(expected));
          case "mixed" -> operations > 0 && count == Long.parseLong(expected);
          case "keeps" -> operations > 0 && count == 0;
          default -> operations == 0 && count == 0;
        };
    return right ? List.of() : List.of(name + ": " + operations + " kept, " + count + " counted");
  }

  /// A folder's class files, by their names: `Box$Companion`.
  private static Map<String, ClassModel> classes(Path folder) throws IOException {
    var classes = new TreeMap<String, ClassModel>();
    try (var files = Files.list(folder)) {
      for (var file : files.filter(path -> path.toString().endsWith(".class")).toList()) {
        var name = file.getFileName().toString();
        classes.put(
            name.substring(0, name.length() - ".class".length()), ClassFile.of().parse(file));
      }
    }
    return classes;
  }

  /// What a folder's source has counted.
  private static List<FoldedSources.Folded> found(Path folder) throws IOException {
    try (var files = Files.list(folder)) {
      var source = files.filter(path -> path.toString().endsWith(".kt")).findFirst().orElseThrow();
      return KotlinSources.in(
          source.getFileName().toString(), Files.readString(source), name -> true);
    }
  }

  /// Whether `item`, `Outer.Nested.foldsNested()`, is a method its class has, by the name kotlinc
  /// gives a value class's, `foldsValue-impl`, too.
  private static boolean hasMethod(Map<String, ClassModel> classes, String item) {
    var owner = item.substring(0, item.lastIndexOf('.')).replace('.', '$');
    var method = item.substring(item.lastIndexOf('.') + 1, item.length() - "()".length());
    var model = classes.get(owner);
    return model != null
        && model.methods().stream()
            .map(found -> found.methodName().stringValue())
            .anyMatch(name -> name.equals(method) || name.startsWith(method + "-"));
  }

  /// Each is written again in Java over parameters of its type, Kotlin's infix functions as Java's
  /// operators, named as mutastic names its method.
  @Test
  void writesEachInJavaByItsMethod() throws IOException {
    var found =
        KotlinSources.in(
            "Limits.kt", Files.readString(FIXTURE.resolve("limits/Limits.kt")), name -> true);

    assertThat(found)
        .extracting(FoldedSources.Folded::item, FoldedSources.Folded::expression)
        .contains(
            Tuple.tuple("LimitsKt.foldsMinute()", "(p0 * p1)"),
            Tuple.tuple("LimitsKt.foldsShift()", "(p0 << p1)"),
            Tuple.tuple("LimitsKt.foldsInv()", "(~p0)"),
            Tuple.tuple("LimitsKt.foldsNegation()", "(-(p0 + p1))"),
            Tuple.tuple("Box.getFoldsGetter()", "(p0 + p1)"),
            Tuple.tuple("Box.foldsRule", "(p0 - p1)"),
            Tuple.tuple("Holder.foldsInnerUnqualified()", "(p0 * p1)"));
    assertThat(found)
        .filteredOn(folded -> folded.item().equals("LimitsKt.foldsLong()"))
        .singleElement()
        .satisfies(folded -> {
          assertThat(folded.parameterTypes()).containsExactly("long", "int");
          assertThat(folded.topLevel()).isEqualTo("com.example.folded.LimitsKt");
        });
  }

  /// Each case's methods, with their lambdas', and how many of the instructions an operator leaves
  /// they have.
  private static Map<String, Long> cases(Iterable<ClassModel> classes) {
    var cases = new TreeMap<String, Long>();
    for (var model : classes) {
      for (var method : model.methods()) {
        cases.merge(caseOf(method.methodName().stringValue()), operations(method), Long::sum);
      }
    }
    return cases;
  }

  /// The case a method or an item is: `LimitsKt.foldsMinute()` and a lambda's `foldsRule$lambda$0`
  /// are `foldsMinute` and `foldsRule`, a getter's or a setter's `getFoldsGetter()` `foldsGetter`.
  private static String caseOf(String name) {
    var bare = name.substring(name.lastIndexOf('.') + 1).replace("()", "").replaceAll("[$-].*", "");
    var accessor = Pattern.compile("[gs]et(?<property>[A-Z]\\w*)").matcher(bare);
    if (accessor.matches()) {
      var property = accessor.group("property");
      return Character.toLowerCase(property.charAt(0)) + property.substring(1);
    }
    return bare;
  }

  private static long operations(MethodModel method) {
    return method.code().stream()
        .flatMap(code -> code.elementStream())
        .filter(element -> element instanceof Instruction)
        .map(element -> ((Instruction) element).opcode())
        .filter(opcode -> OPERATION.matcher(opcode.name()).matches())
        .count();
  }

  /// Each item and what's written for it, read from `source` as the file `Shapes.kt`. Every claim
  /// that something is counted here was checked by compiling it with kotlinc 2.2.21.
  private static Map<String, List<String>> found(String source) {
    return KotlinSources.in("Shapes.kt", source, name -> true).stream()
        .collect(
            Collectors.groupingBy(
                FoldedSources.Folded::item,
                TreeMap::new,
                Collectors.mapping(FoldedSources.Folded::expression, Collectors.toList())));
  }

  /// A name the file gives a parameter, a local or a lambda's parameter may be that, wherever it's
  /// used: never taken for a constant. A `when`'s first branch isn't a lambda's parameter.
  @Test
  void leavesOutANameTheFileGivesAnythingElse() {
    assertThat(
            found(
                """
                const val LIMIT = 4
                fun twice(LIMIT: Int) = LIMIT * 2
                fun sum() = 1 + 2
                """))
        .isEqualTo(Map.of("ShapesKt.sum()", List.of("(p0 + p1)")));
    assertThat(found("const val A = 1\nfun f(): Int { val A = 3; return A * 2 }")).isEmpty();
    assertThat(found("const val A = 1\nfun f() = listOf(1).map { A -> A + 1 }")).isEmpty();
    assertThat(found("const val A = 1\nfun f() = listOf(1).map { (A, b) -> A + 1 }")).isEmpty();
    assertThat(found("const val A = 1\nfun f() { for (A in 0..2) println(A + 1) }")).isEmpty();
    assertThat(found("import a.A\nconst val A = 1\nfun f() = A + 1")).isEmpty();
    assertThat(found("import a.B as A\nconst val A = 1\nfun f() = A + 1")).isEmpty();
    assertThat(found("const val A = 1\nfun A() = 2\nfun f() = A + 1")).isEmpty();
    assertThat(found("const val A = 1\nenum class E { A }\nfun f() = A + 1")).isEmpty();
    assertThat(
            found(
                """
                const val A = 1
                fun g(x: Int) = when (x) { A -> 1
                  else -> 2 }
                fun h() = A + 1
                """))
        .containsOnlyKeys("ShapesKt.h()");
  }

  /// A class's own constants, then its companion's, unless a type of another file it extends could
  /// have a member of that name, which comes first; an object's own come before what it inherits.
  @Test
  void takesAConstantOnlyWhereItsTheNamesMeaning() {
    assertThat(
            found(
                """
                class C {
                  companion object : Runnable {
                    const val X = 1
                    override fun run() {}
                  }
                  fun f() = X + 1
                }
                class D : Thread() {
                  companion object { const val Y = 1 }
                  fun f() = Y + 1
                }
                object O { const val Z = 1 }
                fun outside() = Z + 1
                """))
        .isEqualTo(Map.of("C.f()", List.of("(p0 + p1)")));
  }

  /// A constant's type is the one written, `Long` or `kotlin.Int`, else its value's, which may name
  /// a constant of an object declared after it.
  @Test
  void typesAConstantAsKotlincDoes() {
    var found =
        KotlinSources.in(
            "Shapes.kt",
            """
            const val WIDE: Long = 1
            const val PLAIN: kotlin.Int = 2
            const val FIRST = Later.B + 1
            object Later { const val B = 2 }
            const val HALF = PLAIN / FIRST
            fun wide() = WIDE + 1
            fun plain() = PLAIN + 1
            fun first() = FIRST * 2
            fun half() = HALF - 1
            """,
            name -> true);

    assertThat(found)
        .extracting(FoldedSources.Folded::item, folded -> folded.parameterTypes())
        .containsExactlyInAnyOrder(
            Tuple.tuple("ShapesKt.wide()", List.of("long", "int")),
            Tuple.tuple("ShapesKt.plain()", List.of("int", "int")),
            Tuple.tuple("ShapesKt.first()", List.of("int", "int")),
            Tuple.tuple("ShapesKt.half()", List.of("int", "int")));
  }

  /// A class's own code takes the file's constants past its companion, and past a class of the file
  /// it extends; not past a companion or a class that extends a type of another file, nor where a
  /// class has the constant's name.
  @Test
  void looksPastAClassOnlyWhereNothingElseCanHaveTheName() {
    assertThat(
            found(
                """
                const val L = 1
                class A {
                  companion object { const val X = 1 }
                  fun f() = L + 1
                }
                open class Base
                class Sub : Base() { fun f() = L + 1 }
                open class Far : Thread()
                class Farther : Far() { fun f() = L + 1 }
                class B {
                  companion object : Thread()
                  fun f() = L + 1
                }
                """))
        .containsOnlyKeys("A.f()", "Sub.f()");
    assertThat(found("const val Box = 1\nclass Box\nfun f() = Box + 1")).isEmpty();
  }

  /// A path through nested objects is followed; one through a class two share, or a name the file
  /// gives a value, isn't.
  @Test
  void followsAPathThroughTheFilesClasses() {
    assertThat(
            found(
                """
                object Outer { object Inner { const val X = 1 } }
                object Holder { const val Y = 1 }
                fun f() = Outer.Inner.X + 1
                fun g() = Outer.Missing.X + 1
                fun h() = Holder.Z + 1
                """))
        .containsOnlyKeys("ShapesKt.f()");
    assertThat(found("val Holder = 3\nobject Holder { const val X = 1 }\nfun f() = Holder.X + 1"))
        .isEmpty();
    assertThat(
            found(
                """
                class X { open class Base }
                class Y { open class Base }
                const val L = 1
                class C : X.Base() { fun f() = L + 1 }
                """))
        .isEmpty();
  }

  /// Classes that extend each other, which kotlinc refuses, are read without looping.
  @Test
  void readsClassesThatExtendEachOther() {
    assertThat(
            found(
                "class A : B()\nclass B : A()\nconst val L = 1\nclass C : A() { fun f() = L + 1 }"))
        .containsOnlyKeys("C.f()");
  }

  /// A nested class's items are in the top-level class its file compiles to.
  @Test
  void namesANestedClassesTopLevelClass() {
    var found =
        KotlinSources.in(
            "Shapes.kt",
            "package p\nclass Outer { class Inner { fun f() = 1 + 2 } }\nfun g() = 1 + 2",
            name -> true);

    assertThat(found)
        .extracting(FoldedSources.Folded::item, FoldedSources.Folded::topLevel)
        .containsExactlyInAnyOrder(
            Tuple.tuple("Outer.Inner.f()", "p.Outer"), Tuple.tuple("ShapesKt.g()", "p.ShapesKt"));
  }

  /// `Holder.LIMIT`, `Box.Companion.SIDES` and `Box.SIDES` are a file's own; a name two classes
  /// share isn't one to qualify with.
  @Test
  void takesAConstantQualifiedByAClassOfTheFile() {
    assertThat(
            found(
                """
                object Holder { const val LIMIT = 1 }
                class Box { companion object { const val SIDES = 4 } }
                fun a() = Holder.LIMIT + 1
                fun b() = Box.Companion.SIDES + 1
                fun c() = Box.SIDES + 1
                fun d() = Other.LIMIT + 1
                class Twice { object Holder }
                """))
        .containsOnlyKeys("ShapesKt.b()", "ShapesKt.c()");
  }

  /// In a lambda or a function with a receiver, a name may be the receiver's member: only literals
  /// are counted.
  @Test
  void countsOnlyLiteralsWhereAReceiverMayHaveTheName() {
    assertThat(
            found(
                """
                const val LIMIT = 4
                fun Int.g() = 2 + 3
                fun Int.h() = LIMIT + 1
                fun lam() = run { 2 + 3 }
                fun named() = run { LIMIT + 1 }
                fun anonymous() = fun(): Int { return 4 * 5 }
                """))
        .isEqualTo(
            Map.of(
                "ShapesKt.g()", List.of("(p0 + p1)"),
                "ShapesKt.lam()", List.of("(p0 + p1)"),
                "ShapesKt.anonymous()", List.of("(p0 * p1)")));
  }

  /// A property's value, a default value, an `init` block and a constructor aren't mutated, but a
  /// lambda in them is, and so are getters and setters.
  @Test
  void countsWhatsMutated() {
    assertThat(
            found(
                """
                var v: Int = 1 + 1
                  set(value) { field = value * (2 + 1) }
                val w get() = 3 - 1
                class P(val a: Int = 1 + 2) : Base(3 * 4) {
                  val b = 5 + 6
                  val rule = { 7 - 8 }
                  init { println(9 + 1); Runnable { println(1 + 2) } }
                  constructor() : this(2 * 2) { println(3 * 3) }
                  val isOpen: Boolean get() = 1 > 0
                }
                fun d(x: Int = 2 * 3) = x
                """))
        .isEqualTo(
            Map.of(
                "ShapesKt.setV()", List.of("(p0 + p1)"),
                "ShapesKt.getW()", List.of("(p0 - p1)"),
                "P.rule", List.of("(p0 - p1)"),
                "P", List.of("(p0 + p1)"),
                "P.isOpen()", List.of("(p0 > p1)")));
  }

  /// A class declared in code, or an object with no name, is counted in the function it's in, but
  /// not its properties' values; an enum entry's body in the entry.
  @Test
  void countsAClassInCodeInItsFunction() {
    assertThat(
            found(
                """
                fun loc() { class Local { val p = 1 + 2; fun m() = 3 * 4 }; Local().m() }
                fun anon() = object : Runnable { override fun run() { println(5 - 6) } }
                fun obj() { data class Pair(val a: Int) { fun twice() = 2 * 2 } }
                enum class E { A { override fun f() = 2 * 3 }, B; abstract fun f(): Int }
                """))
        .isEqualTo(
            Map.of(
                "ShapesKt.loc()", List.of("(p0 * p1)"),
                "ShapesKt.anon()", List.of("(p0 - p1)"),
                "ShapesKt.obj()", List.of("(p0 * p1)"),
                "E.A", List.of("(p0 * p1)")));
  }

  /// A file's functions are in the class its `@file:JvmName` names, and a function is named as its
  /// `@JvmName` says.
  @Test
  void namesAsKotlincDoes() {
    var found =
        KotlinSources.in(
            "shapes.kt",
            """
            @file:JvmName("Times")
            package a.b

            import x.y

            @JvmName("other")
            fun f() = 1 + 2
            fun g() = 1 + 2
            class K { fun h() = 1 + 2 }
            """,
            name -> !name.equals("a.b.K"));

    assertThat(found)
        .extracting(FoldedSources.Folded::topLevel, FoldedSources.Folded::item)
        .containsExactly(
            Tuple.tuple("a.b.Times", "Times.other()"), Tuple.tuple("a.b.Times", "Times.g()"));
    assertThat(KotlinSources.fileClass("my-shapes.kt")).isEqualTo("My_shapesKt");
    assertThat(KotlinSources.fileClass("x")).isEqualTo("XKt");
  }

  /// kotlinc works out nothing over a whole number divided by what may be zero, not even the rest
  /// of the expression; a literal divisor other than zero, or a `Double`'s, is worked out.
  @Test
  void leavesADivisionByWhatMayBeZero() {
    assertThat(
            found(
                """
                const val ZERO = 0
                fun a() = 7 / 0
                fun b() = 2 * 3 + 7 / ZERO
                fun c() = 7 % (1 - 1)
                fun d() = 7 / -2
                fun e() = 7.0 / 0
                fun f() = 7L % 2L
                fun g() = 7 / 0 + 1
                """))
        .isEqualTo(
            Map.of(
                "ShapesKt.d()", List.of("(p0 / p1)"),
                "ShapesKt.e()", List.of("(p0 / p1)"),
                "ShapesKt.f()", List.of("(p0 % p1)")));
  }

  /// Kotlin's precedence, its line breaks, and what isn't a constant around one.
  @Test
  void readsTheExpressionsAsKotlincDoes() {
    assertThat(
            found(
                """
                const val LIMIT = 4
                fun nl(): Int {
                  val sum = LIMIT
                  -1
                  return sum
                }
                fun prec() = 1 shl 2 + 3
                fun part(x: Int) = 2 * 3 + x
                fun left(x: Int) = x * 2 + 3
                fun pair() = 1 to 2 + 3
                fun isCheck(x: Any) = x is Int && 2 > 1
                fun cast(x: Any) = x as? Int ?: (1 + 1)
                fun generic() = listOf<Int>(2).size * 3
                fun chained() = 2
                  .plus(1) * 3
                fun both() = true &&
                  false
                fun spread() = LIMIT
                  .inv()
                """))
        .isEqualTo(
            Map.of(
                "ShapesKt.prec()", List.of("(p0 << (p1 + p2))"),
                "ShapesKt.part()", List.of("(p0 * p1)"),
                "ShapesKt.pair()", List.of("(p0 + p1)"),
                "ShapesKt.isCheck()", List.of("(p0 > p1)"),
                "ShapesKt.cast()", List.of("(p0 + p1)"),
                "ShapesKt.both()", List.of("(p0 && p1)"),
                "ShapesKt.spread()", List.of("(~p0)")));
  }

  /// What a template, a comment or a string holds: a template's code is code.
  @Test
  void readsTemplatesAndSkipsCommentsAndStrings() {
    assertThat(
            found(
                """
                /** 1 + 2 */
                fun tmpl(x: Int) = "$x ${2 * 3}" // 3 * 4
                fun raw() = \"""a ${1 shl 2} "${'$'}" \""" + "b\\\"c" /* 5 * 6 /* 7 */ 8 */
                fun chars() = '\\'' + 1
                fun none() = "1 + 2"
                """))
        .isEqualTo(
            Map.of(
                "ShapesKt.tmpl()", List.of("(p0 * p1)"),
                "ShapesKt.raw()", List.of("(p0 << p1)"),
                "ShapesKt.chars()", List.of("(p0 + p1)")));
  }

  /// A string's equality, `===` and an unsigned number are left as they are.
  @Test
  void leavesWhatKotlincCallsAMethodFor() {
    assertThat(
            found(
                """
                const val NAME = "x"
                fun a() = NAME == "y"
                fun b() = 1 === 1
                fun c() = 3u + 4u
                fun d() = (null ?: 3) + 1
                fun e() = "a" < "b"
                """))
        .isEmpty();
  }
}
