package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/// How code is read: branches, blocks and lambdas, line breaks, and what follows a value.
/// `kotlin-code/Shapes.kt` compiles with kotlinc 2.2.21, and each function kotlinc keeps no
/// operator in but one it works out at run time is one this counts what it worked out in, or one it
/// leaves out on purpose, as a lambda's, whose receiver may have the name.
class KotlinCodeTest {
  private static final List<String> TIMES = List.of("(p0 * p1)");
  private static final List<String> PLUS = List.of("(p0 + p1)");

  @Test
  void readsEachStatementAsKotlincDoes() throws IOException {
    var expected = new TreeMap<String, List<String>>();
    expected.put("loops()", java.util.Collections.nCopies(10, "(p0 * p1)"));
    expected.put("annotated()", PLUS);
    expected.put("annotatedArguments()", TIMES);
    expected.put("annotatedLocal()", List.of("(p0 * p1)", "(p0 * p1)"));
    expected.put("anonymous()", TIMES);
    expected.put("branches()", TIMES);
    expected.put("called()", PLUS);
    expected.put("comparisons()", List.of("((p0 < p1) && (p2 > p3))"));
    expected.put("conditional()", TIMES);
    expected.put("functionTypes()", TIMES);
    expected.put("goesOn()", List.of("(p0 && p1)"));
    expected.put("inBrackets()", PLUS);
    expected.put("incremented()", TIMES);
    expected.put(
        "infixes()",
        List.of("(p0 << p1)", "(p0 << p1)", "(p0 << (+p1))", "(p0 & (!p1))", "(p0 << p1)"));
    expected.put("labelled()", PLUS);
    expected.put("literal()", PLUS);
    expected.put("named()", TIMES);
    expected.put("newLine()", TIMES);
    expected.put("noSubject()", List.of("(p0 > p1)"));
    expected.put("plus()", List.of("((+p0) + p1)"));
    expected.put("reference()", TIMES);
    expected.put("spaced()", List.of("(-p0)"));
    expected.put("strings()", PLUS);
    expected.put("template()", TIMES);
    expected.put("typeArguments()", TIMES);
    assertThat(found()).isEqualTo(expected);
  }

  /// Each method of `ShapesKt` and what's written for what kotlinc worked out in it.
  private static Map<String, List<String>> found() throws IOException {
    try (InputStream in =
        Objects.requireNonNull(
            KotlinCodeTest.class.getResourceAsStream("/kotlin-code/Shapes.kt"))) {
      var source = new String(in.readAllBytes(), StandardCharsets.UTF_8);
      return KotlinSources.in("Shapes.kt", source, name -> true).stream()
          .collect(
              Collectors.groupingBy(
                  folded -> folded.item().substring("ShapesKt.".length()),
                  TreeMap::new,
                  Collectors.mapping(FoldedSources.Folded::expression, Collectors.toList())));
    }
  }
}
