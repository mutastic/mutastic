package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;

/// How a Kotlin file's declarations are read for where its code is and what it's named. Every claim
/// that something is counted here was checked by compiling it with kotlinc 2.2.21.
class KotlinDeclarationsTest {
  /// Each item and what's written for it, read from `source` as the file `Shapes.kt`.
  private static Map<String, List<String>> found(String source) {
    return KotlinSources.in("Shapes.kt", source, name -> true).stream()
        .collect(
            Collectors.groupingBy(
                FoldedSources.Folded::item,
                TreeMap::new,
                Collectors.mapping(FoldedSources.Folded::expression, Collectors.toList())));
  }

  private static final List<String> TIMES = List.of("(p0 * p1)");
  private static final List<String> PLUS = List.of("(p0 + p1)");

  /// A file's annotations, its package and its imports come before its members, each where its line
  /// or its `;` ends; a member that starts the file is one.
  @Test
  void readsWhatComesBeforeTheMembers() {
    assertThat(found("val file: Int get() = 1 + 2")).isEqualTo(Map.of("ShapesKt.getFile()", PLUS));
    assertThat(found("import a.b; fun f() = 2 * 3")).isEqualTo(Map.of("ShapesKt.f()", TIMES));
    assertThat(found("@file:Suppress(\"x\")\n@file:JvmName(\"T\")\nfun f() = 2 * 3"))
        .isEqualTo(Map.of("T.f()", TIMES));
    assertThat(topLevels("package a.b; fun f() = 2 * 3")).containsExactly("a.b.ShapesKt");
    assertThat(topLevels("package\nfun f() = 2 * 3")).containsExactly("ShapesKt");
  }

  private static List<String> topLevels(String source) {
    return KotlinSources.in("Shapes.kt", source, name -> true).stream()
        .map(FoldedSources.Folded::topLevel)
        .toList();
  }

  /// `@JvmName` renames a function; `@get:` and `@set:` its property's getter and setter; any
  /// other, or one whose name isn't a plain string, renames nothing.
  @Test
  void namesWhatJvmNameRenames() {
    assertThat(
            found(
                """
                @get:JvmName("size") val p: Int get() = 1 + 2
                @set:JvmName("put") var q: Int = 0
                  set(value) { field = value + 2 * 3 }
                @param:JvmName("no") fun r() = 1 + 2
                @JvmName("a" + "b") fun s() = 1 + 2
                @JvmName fun t() = 1 + 2
                """))
        .isEqualTo(
            Map.of(
                "ShapesKt.size()", PLUS,
                "ShapesKt.put()", TIMES,
                "ShapesKt.r()", PLUS,
                "ShapesKt.s()", PLUS,
                "ShapesKt.t()", PLUS));
  }

  /// A member ends at a `;`, or at a line that starts another, unless it's in brackets or the line
  /// before goes on; `where` on a line of its own goes on.
  @Test
  void endsEachMemberWhereKotlinDoes() {
    assertThat(found("fun f() = 1 + 2; fun g() = 2 * 3"))
        .isEqualTo(Map.of("ShapesKt.f()", PLUS, "ShapesKt.g()", TIMES));
    assertThat(found("fun f(): Any = object { fun g() = 2 * 3 }"))
        .isEqualTo(Map.of("ShapesKt.f()", TIMES));
    assertThat(found("fun <T : Comparable<T>> f(x: T): Int\n  where T : Any = 2 * 3"))
        .isEqualTo(Map.of("ShapesKt.f()", TIMES));
    assertThat(found("class P(\n  val a: Int,\n  private val b: Int\n) { fun f() = 2 * 3 }"))
        .isEqualTo(Map.of("P.f()", TIMES));
    assertThat(found("class P { fun f() = 2 * 3 }\nfun g() = 1 + 2"))
        .isEqualTo(Map.of("P.f()", TIMES, "ShapesKt.g()", PLUS));
  }

  /// A class declared in code ends at a `;`, at the `}` it's in, or at a line break the line before
  /// doesn't go on past, after its body, which may start on the next line; its properties' values
  /// aren't mutated, what follows it is.
  @Test
  void endsAClassInCodeWhereKotlinDoes() {
    assertThat(
            found(
                """
                fun a() {
                  class L(val x: Int)
                  if (true) { val y = 2 * 3; println(y) }
                }
                fun b() { class L(val x: Int); val y = 2 * 3; println(y) }
                fun c() { class L(val x: Int) }
                fun d() {
                  println(1)
                  class L(val x: Int)
                  println(2 * 3)
                }
                """))
        .isEqualTo(Map.of("ShapesKt.a()", TIMES, "ShapesKt.b()", TIMES, "ShapesKt.d()", TIMES));
    assertThat(found("fun f() {\n  class L :\n    Base() { val v = 2 * 3 }\n}")).isEmpty();
    assertThat(found("fun f() {\n  class L\n  { val v = 2 * 3 }\n}")).isEmpty();
  }

  /// A function's default values aren't mutated, its body is, past its return type; one with no
  /// body has nothing; a constructor's call to another isn't its block.
  @Test
  void readsAFunctionsBodyOnly() {
    assertThat(
            found(
                """
                fun f(x: Int = 1 + 2): (Int) -> Int = { it + 2 * 3 }
                fun g(x: Int = 1 + 2): Int { return 2 * 3 }
                interface I { fun h(): Int }
                class P(val a: Int) {
                  constructor() : this(1 + 2)
                  fun k() = listOf(1).map { it + 2 * 3 }
                }
                """))
        .isEqualTo(Map.of("ShapesKt.f()", TIMES, "ShapesKt.g()", TIMES, "P.k()", TIMES));
  }

  /// A delegate's value is a property's: not mutated, though a lambda in it is.
  @Test
  void countsALambdaInADelegate() {
    assertThat(found("val x by lazy { 2 * 3 }\nval y = 1 + 2"))
        .isEqualTo(Map.of("ShapesKt.x", TIMES));
  }

  /// A type is taken by its name's last part; after a delegate's `by`, the next type is one too, so
  /// a class extending a type of another file there doesn't take the file's constants.
  @Test
  void readsEachSupertype() {
    assertThat(
            found(
                """
                interface Local
                const val L = 1
                class D(r: Local) : Local by r, Thread() { fun f() = L + 1 }
                class E(r: Local) : Local by r { fun f() = L + 1 }
                """))
        .isEqualTo(Map.of("E.f()", PLUS));
  }

  /// An enum's entries, with their annotations, arguments and bodies, then its members.
  @Test
  void readsAnEnumsEntriesThenItsMembers() {
    assertThat(
            found(
                """
                enum class F(val w: Int) {
                  @Deprecated("x") A(1),
                  B(2) { override fun g() = 1 + 2 },
                  C(3);
                  open fun g() = 2 * 3
                }
                enum class G { X, Y, }
                """))
        .isEqualTo(Map.of("F.B", PLUS, "F.g()", TIMES));
  }

  @Test
  void namesAnAccessorAsKotlincDoes() {
    assertThat(KotlinSources.accessorName("isOpen", true)).isEqualTo("isOpen");
    assertThat(KotlinSources.accessorName("isOpen", false)).isEqualTo("setOpen");
    assertThat(KotlinSources.accessorName("is", true)).isEqualTo("getIs");
    assertThat(KotlinSources.accessorName("isx", true)).isEqualTo("getIsx");
    assertThat(KotlinSources.accessorName("island", false)).isEqualTo("setIsland");
    assertThat(KotlinSources.accessorName("limit", false)).isEqualTo("setLimit");
    assertThat(KotlinSources.accessorName("abC", true)).isEqualTo("getAbC");
    assertThat(KotlinSources.fileClass(".kt")).isEqualTo("Kt");
  }

  /// A class in a string's template is read as code of the function it's in.
  @Test
  void readsAClassInATemplateAsCode() {
    assertThat(
            KotlinSources.in(
                "Shapes.kt",
                "fun f() = \"${object : Runnable { override fun run() { println(2 * 3) } }}\"",
                name -> true))
        .extracting(FoldedSources.Folded::item, FoldedSources.Folded::expression)
        .containsExactly(Tuple.tuple("ShapesKt.f()", "(p0 * p1)"));
  }

  /// kotlinc takes no function without `(`, but one read wrongly mustn't stop the reading: the
  /// members after it are read still, and one cut short at a block's or a file's end is passed
  /// over.
  @Test
  void passesOverAFunctionWithNoParameters() {
    assertThat(found("class C {\n  fun f\n  fun g() = println(2 * 3)\n}"))
        .containsOnlyKeys("C.g()");
    assertThat(found("fun f")).isEmpty();
    assertThat(found("fun f() { fun }")).isEmpty();
  }

  /// kotlinc takes no getter or setter but a property's, but one read wrongly mustn't stop the
  /// reading.
  @Test
  void passesOverAnAccessorWithNoProperty() {
    assertThat(found("class C {\n  fun f() = 1\n  get() = 2 * 3\n  fun g() = println(2 * 3)\n}"))
        .containsOnlyKeys("C.g()");
  }
}
