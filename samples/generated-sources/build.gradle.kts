// A code generator's output as a source root the build declares, as Netflix DGS's codegen adds
// `build/generated`: `Schema.java` is written there before compiling, and no test reaches it. Its
// mutants are a tool's code, skipped as generated, as a class with `@Generated` is.
plugins {
    java
}

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(17)
    }
}

val generated = layout.buildDirectory.dir("generated/demo")

val generate by tasks.registering {
    outputs.dir(generated)
    doLast {
        val file = generated.get().file("demo/Schema.java").asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            package demo;

            public final class Schema {
              public static int fields(int declared) {
                return declared > 10 ? 10 : declared + 1;
              }
            }
            """.trimIndent(),
        )
    }
}

sourceSets.main {
    java.srcDir(generate)
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.12.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}
