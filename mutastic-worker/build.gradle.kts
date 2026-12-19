// The test worker: runs the user's tests on the user's JDK. Built for 17, the oldest JDK
// mutastic supports, and without the ClassFile API: it never reads bytecode, the engine sends it
// finished classes. It is also a Java agent, which is how mutants are swapped into loaded classes.
plugins {
    `java-library`
}

description =
    "Internal to mutastic, not for direct use: the test worker it runs on the project's own JDK, as a Java agent, to run its tests against each mutant."

// Compiled on 25 with --release 17: checked against 17's API, and the checks that run inside
// the compiler (Error Prone needs 21 or later) run here too. Its tests run on 17 itself.
java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 17
}

dependencies {
    // The project's own JUnit Platform runs its tests; the worker only drives it.
    compileOnly(libs.junit.platform.launcher.floor)
    // Shipped beside the worker for TestNG projects, which often have no JUnit Platform at all:
    // the engine adds it to a worker's classpath only when the project needs it. (TestNG's own
    // engine ships inside the engine's jar, where no platform finds it by accident.)
    runtimeOnly(platform(libs.junit.bom))
    runtimeOnly(libs.junit.platform.launcher)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.assertj)
    // Compiled against too: some tests drive a launcher over fixture classes.
    testImplementation(libs.junit.platform.launcher)
}

tasks.jar {
    manifest {
        attributes(
            "Premain-Class" to "io.mutastic.worker.Agent",
            "Can-Redefine-Classes" to "true",
        )
    }
}

// Both tiers (AGENTS.md's "Test tiers").
tasks.withType<Test>().matching { it.name in setOf("test", "integrationTest") }.configureEach {
    // Fixtures are test classes the worker's own tests run through a launcher, not tests.
    useJUnitPlatform { excludeTags("fixture") }
    // On 17, the oldest JDK a project under test can use: what the worker promises.
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(17) }
}
