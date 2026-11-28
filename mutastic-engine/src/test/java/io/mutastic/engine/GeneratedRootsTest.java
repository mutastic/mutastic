package io.mutastic.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.attribute.SourceFileAttribute;
import java.lang.constant.ClassDesc;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// Which of a module's source roots its build generates, from where its classes are compiled to.
class GeneratedRootsTest {
  @TempDir Path module;

  /// `demo.Schema`, whose class file names `Schema.java` as its source.
  private static ClassModel schema() {
    var bytes =
        ClassFile.of()
            .build(
                ClassDesc.of("demo.Schema"),
                builder -> builder.with(SourceFileAttribute.of("Schema.java")));
    return ClassFile.of().parse(bytes);
  }

  private Path source(String root) throws Exception {
    var file = module.resolve(root).resolve("demo/Schema.java");
    Files.createDirectories(file.getParent());
    Files.writeString(file, "package demo; public final class Schema {}");
    return module.resolve(root);
  }

  @Test
  void aRootInGradlesBuildDirectoryIsGenerated() throws Exception {
    var roots =
        GeneratedRoots.of(
            List.of(module.resolve("build/classes/java/main")),
            List.of(module.resolve("src/main/java"), source("build/generated")));

    assertThat(roots.holding(schema())).contains("build/generated");
  }

  @Test
  void soIsOneInMavensTargetDirectory() throws Exception {
    var roots =
        GeneratedRoots.of(
            List.of(module.resolve("target/classes")),
            List.of(
                module.resolve("src/main/java"), source("target/generated-sources/annotations")));

    assertThat(roots.holding(schema())).contains("target/generated-sources/annotations");
  }

  @Test
  void anOrdinaryRootIsNot() throws Exception {
    var roots =
        GeneratedRoots.of(
            List.of(module.resolve("build/classes/java/main")), List.of(source("src/main/java")));

    assertThat(roots.holding(schema())).isEmpty();
  }

  @Test
  void aRootNamedGeneratedOutsideTheBuildDirectoryIsNot() throws Exception {
    var roots =
        GeneratedRoots.of(
            List.of(module.resolve("build/classes/java/main")),
            List.of(module.resolve("src/main/java"), source("src/generated/java")));

    assertThat(roots.holding(schema())).isEmpty();
  }
}
