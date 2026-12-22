// One set of conventions for every module, enforced by the build rather than described: see
// AGENTS.md for the principles each tool here holds the code to.
plugins {
    // Google style, 2 spaces, 100 columns. Pinned to an exact version: a floating formatter makes
    // the diff depend on who ran it last.
    id("com.diffplug.spotless") version "8.12.0"
    id("net.ltgt.errorprone") version "4.1.0" apply false
    base
    jacoco
    // The JDK checkDocComments runs on.
    `jvm-toolchains`
    // A bill of materials for what mutastic ships, for whoever installs it to check.
    id("org.cyclonedx.bom") version "3.5.1"
    // Maven Central: signing, the POM it requires, and the Central Portal's upload.
    id("com.vanniktech.maven.publish") version "0.37.0" apply false
    // The Maven plugin's descriptor (plugin.xml), from its goals' annotations.
    id("org.gradlex.maven-plugin-development") version "1.0.3" apply false
    // The Gradle Plugin Portal, for `plugins { id("io.mutastic") }` without adding a repository.
    id("com.gradle.plugin-publish") version "2.2.1" apply false
}

repositories {
    mavenCentral() // for the formatter, which the root runs over the samples
}

// Two tiers of tests (AGENTS.md's "Test tiers"). `test` is the unit tier: no child process, no
// network, no waiting on the wall clock, which UnitTierTest (config/tiers) holds every module's
// unit suite to. `integrationTest` is the rest, in a module's src/integrationTest/java: workers,
// Gradle and Maven builds, git, the end-to-end runs on the samples. It sees the unit tier's
// classes, so a fixture is written once. `check` runs both.
val tiers = file("config/tiers/java")

fun Project.integrationTier() {
    val suite =
        the<TestingExtension>().suites.register<JvmTestSuite>("integrationTest") {
            dependencies { implementation(project()) }
            targets.all {
                testTask.configure {
                    useJUnitPlatform()
                    shouldRunAfter(tasks.named("test"))
                }
            }
        }
    val unit = the<SourceSetContainer>()["test"]
    val integration = the<SourceSetContainer>()["integrationTest"]
    dependencies.add(integration.implementationConfigurationName, unit.output)
    configurations[integration.implementationConfigurationName].extendsFrom(configurations[unit.implementationConfigurationName])
    configurations[integration.runtimeOnlyConfigurationName].extendsFrom(configurations[unit.runtimeOnlyConfigurationName])
    configurations[integration.compileOnlyConfigurationName].extendsFrom(configurations[unit.compileOnlyConfigurationName])
    tasks.named("check") { dependsOn(suite.map { it.targets.map { target -> target.testTask } }) }
}

subprojects {
    group = "io.mutastic"
    // A release passes its version (`-PreleaseVersion=0.1.0`); every other build is a snapshot.
    version = providers.gradleProperty("releaseVersion").getOrElse("1.1.0-SNAPSHOT")

    repositories {
        mavenCentral()
    }

    // A coding agent's harness sets variables in its shell that make mutastic answer an agent
    // (decision 75): the agent format, progress as lines, no hints. The tests run mutastic, and the
    // builds that start it, as a person does, so none of them reaches a test, whoever runs it.
    tasks.withType<Test>().configureEach {
        listOf(
            "CLAUDECODE",
            "CLAUDE_CODE",
            "AI_AGENT",
            "GEMINI_CLI",
            "CODEX_SANDBOX",
            "CODEX_THREAD_ID",
            "OPENCODE",
            "CURSOR_AGENT",
            "COPILOT_AGENT",
            "COPILOT_CLI",
            "AUGMENT_AGENT",
            "JUNIE_DATA",
            "REPL_ID",
            "GOOSE_PROVIDER",
            "MUTASTIC_AGENT",
            "MUTASTIC_FORMAT",
            "MUTASTIC_HINTS",
        ).forEach { environment.remove(it) }
    }

    // Every warning fails the build: a warning nobody acts on hides the next one.
    tasks.withType<JavaCompile>().configureEach {
        options.compilerArgs.addAll(listOf("-Werror", "-Xlint:all"))
    }
    // Javadoc too, for the jars published beside the code. Except doclint's "missing" group, which
    // wants @param and @return on everything public too: a sentence that repeats the signature is
    // noise. checkDocComments asks for the comment alone.
    tasks.withType<Javadoc>().configureEach {
        (options as StandardJavadocDocletOptions).apply {
            addBooleanOption("Xdoclint:all,-missing", true)
            addBooleanOption("Xwerror", true)
            addBooleanOption("quiet", true)
            // Since JDK 23 javadoc copies 4 MB of web fonts into every jar, a hundred times a small
            // module's docs, and Maven Central counts each release's size against a monthly limit.
            // Without them, browsers use their own fonts.
            addBooleanOption("-no-fonts", true)
        }
    }

    // Correctness you didn't think to check.
    apply(plugin = "net.ltgt.errorprone")
    dependencies {
        "errorprone"("com.google.errorprone:error_prone_core:2.50.0")
        // Null is a compile error in packages marked @NullMarked (JSpecify), adopted one at a time.
        "errorprone"("com.uber.nullaway:nullaway:0.14.2")
    }
    pluginManager.withPlugin("java") {
        dependencies {
            // Annotations only: the worker runs inside the project's JVM, which needn't have them.
            "compileOnly"("org.jspecify:jspecify:1.0.1")
            "testCompileOnly"("org.jspecify:jspecify:1.0.1")
        }
        // UnitTierTest, which holds each module's unit suite to the unit tier's rule.
        if (file("src/test/java").isDirectory) {
            the<SourceSetContainer>()["test"].java.srcDir(tiers)
            dependencies { "testImplementation"(rootProject.libs.archunit) }
        }
        if (file("src/integrationTest/java").isDirectory) {
            integrationTier()
        }
    }
    tasks.withType<JavaCompile>().configureEach {
        (options as ExtensionAware).extensions.configure<net.ltgt.gradle.errorprone.ErrorProneOptions> {
            // Off by default in Error Prone, on here because each holds one of AGENTS.md's
            // conventions. Each was tried alone over the whole tree first: none found anything,
            // because the code was written to the conventions before the build checked them. They
            // stay as guards, not clean-ups, against code written after.
            error(
                "Varifier", // 11: `var` when the right-hand side names the type
                "IdentifierName", // 11: names read as words
                "ConstantPatternCompile", // a Pattern is compiled once, and named
                "ImmutableSetForContains",
                "StatementSwitchToExpressionSwitch",
                "MissingDefault",
                "RedundantOverride",
                "UnnecessaryStaticImport",
            )
            // Production code only: in a test, a null where a value belongs fails the test anyway.
            if (name.contains("Test")) {
                disable("NullAway")
            } else {
                error("NullAway")
                option("NullAway:OnlyNullMarked", "true")
                // Set by Maven before a goal runs, as a constructor can't.
                option("NullAway:ExcludedFieldAnnotations", "org.apache.maven.plugins.annotations.Parameter")
                option("NullAway:JSpecifyMode", "true")
            }
        }
    }

    apply(plugin = "jacoco")
    configure<JacocoPluginExtension> {
        toolVersion = "0.8.14"
    }
    tasks.withType<JacocoReport>().configureEach {
        reports {
            xml.required = true
        }
    }

    apply(plugin = "checkstyle")
    configure<CheckstyleExtension> {
        toolVersion = "14.3.0"
        configFile = rootProject.file("config/checkstyle/checkstyle.xml")
        maxWarnings = 0
    }

    apply(plugin = "com.diffplug.spotless")
    configure<com.diffplug.gradle.spotless.SpotlessExtension> {
        java {
            target("src/**/*.java")
            // The cards' truth check compiles these as written: their layout is what's tested.
            targetExclude("src/test/resources/truth/**")
            // 2.0 replaces the layout engine and, by default, runs a cleanup pass that also drops
            // redundant semicolons, empty annotation parens and single-param lambda parens.
            googleJavaFormat("2.0.0")
            removeUnusedImports()
            trimTrailingWhitespace()
            endWithNewline()
        }
        kotlinGradle {
            target("*.gradle.kts")
            ktlint()
        }
    }
}

// Every library is published to Maven Central with the POM it requires. The CLI is an application,
// shipped as a distribution rather than a jar to depend on. Signing uses an in-memory key from
// `signingInMemoryKey`, `signingInMemoryKeyId` and `signingInMemoryKeyPassword` (in CI, secrets as
// ORG_GRADLE_PROJECT_ variables); without one, as on a laptop, publications are left unsigned, and
// Central refuses them. A release is uploaded, then published by hand from the Central Portal:
// until then it can be dropped, and afterwards it never can.
subprojects {
    pluginManager.withPlugin("java-library") {
        apply(plugin = "com.vanniktech.maven.publish")
        // The javadoc jar ships with each release: a doc comment that breaks it fails here, not then.
        tasks.named("check") { dependsOn("javadoc") }
        // A repository in the build, for the end-to-end tests: Maven resolves the plugin from it
        // as it would from Central, and ~/.m2 is left alone.
        configure<PublishingExtension> {
            repositories {
                maven {
                    name = "samples"
                    url = uri(rootProject.layout.buildDirectory.dir("samples-repo"))
                }
            }
        }
        configure<com.vanniktech.maven.publish.MavenPublishBaseExtension> {
            publishToMavenCentral(automaticRelease = false)
            // Central counts every file of a release against a monthly limit, checksums and
            // signatures too, and requires only an MD5 and a SHA-1 beside each file and none beside
            // a signature (central.sonatype.org/publish/requirements). Gradle writes SHA-256 and
            // SHA-512 too, and checksums of the signatures: left out of the upload, which halves
            // it. The plugin's defaults today, written out so an upgrade can't change them unseen.
            checksums(
                com.vanniktech.maven.publish.Checksum.MD5,
                com.vanniktech.maven.publish.Checksum.SHA1,
            )
            excludeSignatureChecksums()
            if (providers.gradleProperty("signingInMemoryKey").isPresent) {
                signAllPublications()
            }
            pom {
                name = project.name
                description = provider { project.description }
                url = "https://github.com/mutastic/mutastic"
                inceptionYear = "2026"
                licenses {
                    license {
                        name = "Apache-2.0"
                        url = "https://www.apache.org/licenses/LICENSE-2.0"
                    }
                }
                developers {
                    developer {
                        id = "briancorbinxyz"
                        name = "Brian Corbin"
                        url = "https://github.com/briancorbinxyz"
                    }
                }
                scm {
                    url = "https://github.com/mutastic/mutastic"
                    connection = "scm:git:https://github.com/mutastic/mutastic.git"
                    developerConnection = "scm:git:ssh://git@github.com/mutastic/mutastic.git"
                }
            }
        }
    }
}

// What a release uploads to Central, counted as Central counts it: each file a publication has (its
// jars, POM and Gradle module metadata), with its signature, MD5 and SHA-1. Central's free limit is
// a thousand files a month across the namespace, and a release that fits four times leaves room for
// a fix after a release. A new module adds to it, so it's held here rather than found at upload.
val centralFilesPerRelease = 250
val checkCentralFiles by tasks.registering {
    description = "Fails when a release would upload more than $centralFilesPerRelease files to Maven Central."
    notCompatibleWithConfigurationCache("reads every module's publications")
    doLast {
        val files =
            subprojects.sumOf { module ->
                module.extensions
                    .findByType<PublishingExtension>()
                    ?.publications
                    ?.withType<MavenPublication>()
                    ?.sumOf { publication -> filesOf(module, publication) } ?: 0
            }
        logger.lifecycle("A release uploads $files files to Maven Central.")
        if (files > centralFilesPerRelease) {
            throw GradleException(
                "A release would upload $files files to Maven Central, over $centralFilesPerRelease: " +
                    "Central's monthly limit then fits fewer than four releases (RELEASING.md)",
            )
        }
    }
}

// A publication's files, each with its signature, MD5 and SHA-1: its artifacts, its POM, and its
// Gradle module metadata when it has one (a plugin marker has none).
fun filesOf(
    module: Project,
    publication: MavenPublication,
): Int {
    val metadata = "generateMetadataFileFor${publication.name.replaceFirstChar { it.uppercase() }}Publication"
    // A marker's task exists but writes nothing: it has no component, and so no artifacts.
    val hasMetadata = module.tasks.findByName(metadata)?.enabled == true && publication.artifacts.isNotEmpty()
    return 4 * (publication.artifacts.size + 1 + if (hasMetadata) 1 else 0)
}

// Every public declaration has a doc comment, tags aside: the contract's D6 (decision 84). It's a
// source file of its own, run on javac's parser, as Checkstyle's checks don't read `///` comments
// yet (checkstyle/checkstyle#16100): once they do, use them and delete it.
val checkDocComments by tasks.registering(JavaExec::class) {
    description = "Fails when a public declaration has no doc comment."
    group = "verification"
    val sources = subprojects.map { it.file("src/main/java") }.filter { it.isDirectory }
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    mainClass = file("config/doc-comments/DocComments.java").path
    args(sources.map { it.path })
}
tasks.check {
    dependsOn(checkCentralFiles, checkDocComments)
}

// The samples are their own builds, but their code is quoted in the README and the tests: it's
// held to the same layout. So are config/tiers, which every module's unit suite compiles, and
// config/doc-comments, which checkDocComments runs.
spotless {
    java {
        target("samples/*/src/**/*.java", "config/tiers/**/*.java", "config/doc-comments/*.java")
        googleJavaFormat("2.0.0")
        removeUnusedImports()
        trimTrailingWhitespace()
        endWithNewline()
    }
    kotlinGradle {
        target("*.gradle.kts", "samples/*/*.gradle.kts")
        ktlint()
    }
}

// Every resolved version is written down (`gradle.lockfile`), so a build today and one next year
// get the same jars: `./gradlew lockDependencies --write-locks` after changing a version.
allprojects {
    dependencyLocking {
        lockAllConfigurations()
    }
    tasks.register("lockDependencies") {
        description = "Resolves every configuration, so --write-locks records them all."
        notCompatibleWithConfigurationCache("resolves configurations at execution")
        doFirst {
            require(gradle.startParameter.isWriteDependencyLocks) { "run with --write-locks" }
        }
        doLast {
            configurations.filter { it.isCanBeResolved }.forEach { it.resolve() }
        }
    }
}

// What ships, not what builds it: the formatter, checkers and test libraries stay out.
allprojects {
    tasks.withType<org.cyclonedx.gradle.CyclonedxDirectTask>().configureEach {
        includeConfigs = listOf("runtimeClasspath")
    }
}
// The SBOM over every module, which a release attaches, is named for the release: the root project
// has no group or version of its own.
tasks.withType<org.cyclonedx.gradle.CyclonedxAggregateTask>().configureEach {
    componentGroup = "io.mutastic"
    componentVersion = provider { project(":mutastic-cli").version.toString() }
}

jacoco {
    toolVersion = "0.8.14"
}

// Coverage over every module's tests at once: the CLI's end-to-end tests run the engine in
// process, so a module's own tests undercount it, and what they run in other JVMs (the worker,
// Maven, Gradle) is measured there too.
fun JacocoReportBase.overModules() {
    subprojects.filter { it.plugins.hasPlugin("java") }.forEach { module ->
        // Both tiers' tests, where a module has two.
        val tiers = module.tasks.matching { it.name in setOf("test", "integrationTest") }
        dependsOn(tiers)
        val main = module.extensions.getByType<SourceSetContainer>()["main"]
        sourceDirectories.from(main.allJava.srcDirs)
        classDirectories.from(main.output.classesDirs)
        executionData.from(module.layout.buildDirectory.file("jacoco/test.exec"))
        executionData.from(module.layout.buildDirectory.file("jacoco/integrationTest.exec"))
    }
    // What the CLI's end-to-end tests ran outside their own JVM: the worker, Maven and Gradle.
    executionData.from(
        // A worker stopped as it began writing leaves a file too short to hold any data.
        fileTree(project(":mutastic-cli").layout.buildDirectory.dir("jacoco/outside")) { include("*.exec") }
            .filter { it.length() > 64 },
    )
}

val coverageReport by tasks.registering(JacocoReport::class) {
    reports {
        xml.required = true
        html.required = true
    }
}

// The floor is today's coverage, on the way to a target of 85%: it rises as coverage does, and a
// change that drops it fails the build. It is never lowered to pass: a branch whose coverage
// depends on the machine gets a test instead.
val coverageCheck by tasks.registering(JacocoCoverageVerification::class) {
    violationRules {
        rule {
            limit {
                counter = "BRANCH"
                minimum = "0.80".toBigDecimal()
            }
        }
    }
}

// Once every module is configured, so their source sets and test tasks exist.
gradle.projectsEvaluated {
    coverageReport { overModules() }
    coverageCheck { overModules() }
}

tasks.check {
    dependsOn(coverageReport, coverageCheck)
}
