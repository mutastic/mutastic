package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/// The class a retry runs by its own name for a test: the top-level class it's declared in.
class OwnNameRetryTest {
  @Test
  void aNestedClassesTestIsItsTopLevelClasss() {
    assertThat(OwnNameRetry.topLevel("com.example.FooTest$Inner#bar()"))
        .isEqualTo("com.example.FooTest");
  }

  @Test
  void aTestOrAClassWithNoNestingIsItsOwnClasss() {
    assertThat(OwnNameRetry.topLevel("com.example.FooTest#bar()")).isEqualTo("com.example.FooTest");
    assertThat(OwnNameRetry.topLevel("com.example.FooTest")).isEqualTo("com.example.FooTest");
  }

  @Test
  void aClassInNoPackageIsItsOwnTopLevel() {
    assertThat(OwnNameRetry.topLevel("FooTest$Inner#bar()")).isEqualTo("FooTest");
  }

  /// Only a `$` in the class's own name nests it: one in a package's name is part of that name.
  @Test
  void aDollarInThePackageNestsNothing() {
    assertThat(OwnNameRetry.topLevel("com.ex$.FooTest$Inner#bar()")).isEqualTo("com.ex$.FooTest");
  }
}
