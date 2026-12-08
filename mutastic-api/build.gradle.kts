// What everything else shares: the result model (a project, its mutants and their results) and,
// as they're added, the extension points. Depends on nothing but the JDK.
plugins {
    `java-library`
}

description = "mutastic's result model and extension points: build tools, filters, policies and test selection."

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

dependencies {
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.assertj)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}

// Both tiers as one suite (AGENTS.md's "Test tiers"), which the nightly run of mutastic on this
// module runs against each mutant (--suite=allTests, nightly.yml): a mutant still meets every test
// of the module's, as before the tiers. The same files as the two suites but UnitTierTest, which
// holds only the unit tier; nothing else runs it, and Checkstyle has checked them there.
val allTests: SourceSet by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
    java.srcDirs("src/test/java", "src/integrationTest/java")
    resources.srcDirs("src/test/resources", "src/integrationTest/resources")
}
configurations[allTests.implementationConfigurationName].extendsFrom(configurations.testImplementation.get())
configurations[allTests.runtimeOnlyConfigurationName].extendsFrom(configurations.testRuntimeOnly.get())
configurations[allTests.compileOnlyConfigurationName].extendsFrom(configurations.testCompileOnly.get())
tasks.named("checkstyleAllTests") { enabled = false }
tasks.named<JavaCompile>(allTests.compileJavaTaskName) {
    (options as ExtensionAware).extensions.configure<net.ltgt.gradle.errorprone.ErrorProneOptions> {
        isCompilingTestOnlyCode = true
    }
}
tasks.register<Test>("allTests") {
    description = "Runs both tiers of tests as one suite, as mutastic's nightly run does against a mutant."
    group = "verification"
    testClassesDirs = allTests.output.classesDirs
    classpath = allTests.runtimeClasspath
    useJUnitPlatform()
}

// The docs' reference of the API, from its own doc comments: a doclet, in a source set of its own
// that ships nowhere, writes docs/src/data/api.json, which docs.mutastic.io renders. Committed, so
// the docs build needs no Java; check fails while the copy and the comments disagree. The
// annotations a project puts in its code are part of it.
val doclet by sourceSets.creating
dependencies {
    "docletCompileOnly"("org.jspecify:jspecify:1.0.1")
}
val annotationSources = rootProject.file("mutastic-annotations/src/main/java")
val apiModel = rootProject.file("docs/src/data/api.json")
val writeApiModel by tasks.registering(JavaExec::class) {
    description = "Writes the docs' model of the API to build/docs."
    classpath = doclet.runtimeClasspath
    mainClass = "io.mutastic.api.docs.ApiModel"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    val out = layout.buildDirectory.file("docs/api.json")
    val sources = file("src/main/java")
    inputs.dir(sources)
    inputs.dir(annotationSources)
    outputs.file(out)
    argumentProviders.add {
        listOf(
            out.get().asFile.absolutePath,
            sourceSets.main
                .get()
                .compileClasspath.asPath,
            sources.absolutePath,
            annotationSources.absolutePath,
        )
    }
}
tasks.register<Copy>("exportApiModel") {
    description = "Writes the docs' model of the API to docs/src/data."
    from(writeApiModel)
    into(apiModel.parentFile)
}
val checkApiModel by tasks.registering {
    description = "Fails when docs/src/data/api.json isn't what the API's comments say."
    val written = writeApiModel.map { it.outputs.files.singleFile }
    inputs.files(written, apiModel)
    doLast {
        if (!apiModel.exists() || apiModel.readText() != written.get().readText()) {
            throw GradleException("docs/src/data/api.json is out of date: ./gradlew :mutastic-api:exportApiModel")
        }
    }
}
tasks.check {
    dependsOn(checkApiModel)
}

// The plugin API is a promise from 1.0.0: a plugin built against the last 1.0+ release still builds
// and runs against this one. A checker, in a source set of its own that ships nowhere, compares the
// class files with that release's jar, from Maven Central, for the types a plugin implements
// (`Mutator`, `ClassMutator`, `Filter`) and every type their signatures reach. Before 1.0.0
// there's no such release, and the API may change: the checker is still built, and runs once
// `lastStableRelease` (gradle.properties) names one.
val lastRelease = providers.gradleProperty("lastStableRelease").orNull?.ifBlank { null }
val compat by sourceSets.creating
// The last 1.0+ release's mutastic-api jar, which this one must stay compatible with. Detached:
// a configuration of this project asking for its own coordinates resolves to the project itself
// whenever the project's version is the higher, so the check would compare the API with itself.
val apiBaseline =
    configurations.detachedConfiguration().apply {
        isTransitive = false
        if (lastRelease != null) {
            dependencies.add(project.dependencies.create("io.mutastic:mutastic-api:$lastRelease"))
        }
    }
val checkApiCompatibility by tasks.registering(JavaExec::class) {
    description = "Fails when the plugin API breaks what a plugin built against the last 1.0+ release relies on."
    classpath = compat.runtimeClasspath
    mainClass = "io.mutastic.api.compat.ApiCompatibility"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    val classes =
        sourceSets.main
            .get()
            .output.classesDirs
    inputs.files(apiBaseline, classes)
    val marker = layout.buildDirectory.file("compat/checked")
    outputs.file(marker)
    onlyIf("a 1.0+ release to compare with (lastStableRelease)") { lastRelease != null }
    argumentProviders.add {
        listOf(apiBaseline.singleFile.absolutePath, classes.singleFile.absolutePath) +
            listOf("Mutator", "ClassMutator", "Filter").map { "io/mutastic/api/$it" }
    }
    doLast { marker.get().asFile.writeText("compatible with $lastRelease\n") }
}
tasks.check {
    dependsOn(checkApiCompatibility)
}
