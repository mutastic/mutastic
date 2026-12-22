package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;

/// The names a file gives anything but a constant or a type, so that none is taken for a constant.
class KotlinSourceNamesTest {
  private static Set<String> names(String source) {
    return KotlinSourceNames.of(KotlinTokens.Text.of(KotlinTokens.of(source)));
  }

  @Test
  void namesPropertiesAndFunctionsButNotConstants() {
    assertThat(names("const val LIMIT = 1\nval size = 2\nvar count = 3"))
        .containsOnly("size", "count");
    assertThat(names("fun <T> List<T>.second(): T = get(1)")).containsOnly("second");
    assertThat(names("val Int.doubled get() = this * 2")).containsOnly("doubled");
    assertThat(names("fun a.b.c()")).containsOnly("c");
    assertThat(names("fun Map<K, V>.Entry<K>.key()")).containsOnly("key");
    assertThat(names("fun (x)")).isEmpty();
    assertThat(names("val (first, second: Int) = pair")).containsOnly("first", "second", "Int");
    assertThat(names("fun")).isEmpty();
    assertThat(names("val")).isEmpty();
  }

  /// A parameter, or anything else written `name: Type`; not a class's, an object's, an
  /// interface's, a constant's or an annotation's target.
  @Test
  void namesWhatsTyped() {
    assertThat(names("fun f(width: Int, height: Int)")).containsOnly("f", "width", "height");
    assertThat(names("class Box: Base()\nobject One: Base()\ninterface Two: Base")).isEmpty();
    assertThat(names("const val LIMIT: Int = 1")).isEmpty();
    assertThat(names("@file:JvmName(\"A\")")).isEmpty();
    assertThat(names("catch (e: Exception)")).containsOnly("e");
    assertThat(names("fun f(vararg items: Int, noinline block: () -> Unit)"))
        .containsOnly("f", "items", "block");
    assertThat(names(": Int")).isEmpty();
  }

  @Test
  void namesWhatsImported() {
    assertThat(names("import a.b.LIMIT\nval x = 1")).containsOnly("a", "b", "LIMIT", "x");
    assertThat(names("import a.b.Name as LIMIT")).containsOnly("a", "b", "Name", "LIMIT");
    assertThat(names("import a.*")).containsOnly("a");
    assertThat(names("import a.b\nb LIMIT")).containsOnly("a", "b");
    assertThat(names("import a.b\nLIMIT")).containsOnly("a", "b");
  }

  /// A lambda's parameters back to its `{`; a `when`'s first branch, which looks alike, has none.
  @Test
  void namesALambdasParameters() {
    assertThat(names("run { a, (b, c): Pair<Int?, Int> -> a }"))
        .containsOnly("a", "b", "c", "Pair", "Int");
    assertThat(names("when { LIMIT -> 1 }")).isEmpty();
    assertThat(names("when (x) { LIMIT -> 1 }")).isEmpty();
    assertThat(names("when (f(x)) { LIMIT -> 1 }")).isEmpty();
    assertThat(names("if (x) { LIMIT -> 1 }")).containsOnly("LIMIT");
    assertThat(names("g(x) { LIMIT -> 1 }")).containsOnly("LIMIT");
    assertThat(names("x) { LIMIT -> 1 }")).containsOnly("LIMIT");
    assertThat(names("(x) { LIMIT -> 1 }")).containsOnly("LIMIT");
    assertThat(names("a + LIMIT -> 1")).isEmpty();
    assertThat(names("LIMIT -> 1")).isEmpty();
  }

  @Test
  void namesALoopsVariables() {
    assertThat(names("for (index in 0..2)")).containsOnly("index");
    assertThat(names("for ((key, value) in map)")).containsOnly("key", "value");
    assertThat(names("for (item: Int in list)")).containsOnly("item", "Int");
    assertThat(names("for (last")).containsOnly("last");
  }

  @Test
  void namesWhatsInATemplate() {
    assertThat(names("val a = \"${run { LIMIT -> 1 }}\"")).containsOnly("a", "LIMIT");
  }
}
