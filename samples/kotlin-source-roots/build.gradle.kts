// Kotlin Multiplatform 1.9 with `withJava()` on Gradle 8, as picnic has it: the `java` plugin's
// source set has only the JVM target's own directories, and the code it shares (`commonMain`) is in
// its compilation.
// `Report.kt` in jvmMain mentions `Tally`, the file a class's mutants once landed in when its own
// file wasn't among the source roots (klaxon: JsonObject in PathMatcher.kt).
plugins {
    kotlin("multiplatform") version "1.9.25"
    // picnic gets it from Animal Sniffer, which needs `withJava()`.
    java
}

repositories {
    mavenCentral()
}

kotlin {
    jvm {
        withJava()
    }
    sourceSets {
        jvmTest {
            dependencies {
                implementation(kotlin("test"))
            }
        }
    }
}

tasks.withType<Test> {
    useJUnitPlatform()
}
