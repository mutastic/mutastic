// The `mutastic` command: reads a Gradle project's setup, runs the engine, prints the result.
plugins {
    application
    // Also a library: the Maven plugin runs it, from the plugin's own classpath.
    `java-library`
}

description = "The mutastic command, which the build plugins run too."

// Its jar goes in the distribution and its end-to-end tests.
evaluationDependsOn(":mutastic-plugins")
// Its tests check output with the report module's schema checks.
evaluationDependsOn(":mutastic-report")

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

dependencies {
    implementation(project(":mutastic-engine"))
    implementation(project(":mutastic-report"))
    // Found at run time as BuildTools: the CLI names none of them.
    runtimeOnly(project(":mutastic-gradle"))
    runtimeOnly(project(":mutastic-maven"))
    // Shipped: the engine starts it as its own process, as a Java agent. Compiled against for its
    // rule for test names (TestNames), which `--exclude-tests` is split by.
    implementation(project(":mutastic-worker"))

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.assertj)
    testImplementation(libs.archunit)
    testImplementation(libs.json.schema.validator)
    // The schema checks the report module's tests use, so both hold output to them the same way.
    testImplementation(rootProject.project(":mutastic-report").the<SourceSetContainer>()["test"].output)
    // Only so ArchUnit sees the annotations module; the CLI never uses it.
    testRuntimeOnly(project(":mutastic-annotations"))
    testRuntimeOnly(libs.junit.platform.launcher)
}

application {
    applicationName = "mutastic"
    mainClass = "io.mutastic.cli.Main"
}

// Progress goes to stderr, and Java can only ask whether stdin and stdout are a terminal: the
// start script asks of stderr, and says, unless whatever started it (the native launcher) has. Nor
// can Java ask a terminal's width, so the script says that too, for the live block to fit.
tasks.startScripts {
    val exec = "exec \"\$JAVACMD\" \"\$@\""
    val stderr =
        """
        if [ -z "${'$'}{MUTASTIC_STDERR_TTY+set}" ]; then
            if [ -t 2 ]; then MUTASTIC_STDERR_TTY=1; else MUTASTIC_STDERR_TTY=0; fi
            export MUTASTIC_STDERR_TTY
        fi
        if [ -z "${'$'}{MUTASTIC_COLUMNS+set}" ] && [ "${'$'}MUTASTIC_STDERR_TTY" = 1 ]; then
            MUTASTIC_COLUMNS=${'$'}(stty size < /dev/tty 2> /dev/null | cut -d ' ' -f 2)
            export MUTASTIC_COLUMNS
        fi

        """.trimIndent()
    // mutastic runs on JDK 25, the project's build on the JDK it was given (src/scripts): each
    // script picks mutastic's before it works out the java to run.
    val findJava = "# Determine the Java command to use to start the JVM."
    val findJavaExe = "@rem Find java.exe"
    val engineJdk = layout.projectDirectory.file("src/scripts/engine-jdk.sh")
    val engineJdkBat = layout.projectDirectory.file("src/scripts/engine-jdk.bat")
    inputs.files(engineJdk, engineJdkBat).withPathSensitivity(PathSensitivity.RELATIVE)
    doLast {
        val scripts = this as CreateStartScripts
        val script = scripts.unixScript
        val text = script.readText()
        if (!text.contains(exec) || !text.contains(findJava)) {
            throw GradleException("the start script no longer has `$findJava` and `$exec`")
        }
        script.writeText(
            text
                .replace(findJava, engineJdk.asFile.readText() + "\n" + findJava)
                .replace(exec, stderr + "\n" + exec),
        )
        val bat = scripts.windowsScript
        val batText = bat.readText()
        if (!batText.contains(findJavaExe)) {
            throw GradleException("the Windows start script no longer has `$findJavaExe`")
        }
        val snippet =
            engineJdkBat.asFile
                .readText()
                .replace("\r\n", "\n")
                .replace("\n", "\r\n")
        bat.writeText(batText.replace(findJavaExe, snippet + findJavaExe))
    }
}

// The operators mutastic makes as plugins, for a project to list under `plugins:`: off the
// classpath, so that listing them is what turns them on.
distributions {
    main {
        contents {
            into("plugins") {
                from(project(":mutastic-plugins").tasks.named("jar"))
                from(rootDir.resolve("docs/src/data/plugins/bigdecimal.yaml"))
                from(rootDir.resolve("docs/src/data/plugins/reactive.yaml"))
            }
        }
    }
}

// The output the docs show (docs/src/data/output): mutastic's own, on the pricing sample, and
// the operator pages' cards, on samples/operator-docs.
val docsOutput = rootDir.resolve("docs/src/data/output")

// Every card mutastic gives on the samples (src/test/cards), so a change to their words is a diff.
val cards = layout.projectDirectory.dir("src/test/cards").asFile

// Mutants' ids in a fixed set of class files (src/test/ids), which every later version must keep.
val ids = layout.projectDirectory.dir("src/test/ids").asFile

// Every one of these tasks runs mutastic on copies of the samples, and each copy is a new
// temporary directory, so Gradle forks a javac worker for it rather than reusing the identical one
// it forked for the last copy. A worker belongs to the daemon that forked it and outlives the
// build with it, for the three hours a daemon waits by default: a few runs of these tests left
// hundreds of idle JVMs, gigabytes of them, and starved everything else on the machine. A daemon
// that goes twenty seconds after the samples stop using it takes its workers with it, so a run
// leaves nothing, and the samples' builds still share a daemon while the tests are using it: that
// costs a few per cent, where giving them no daemon at all costs about three quarters.
//
// In the environment rather than each copy's gradle.properties, because a test may move a copy's
// build root (RunningElsewhereTest), and because every build that a sample's build starts inherits
// it. MAVEN_OPTS below reaches the samples' Maven builds the same way.
tasks.withType<Test>().configureEach {
    environment("GRADLE_OPTS", "-Dorg.gradle.daemon.idletimeout=20000")
}

// Both tiers (AGENTS.md's "Test tiers") are given the same: the unit tier's tests read the docs,
// the cards and the kept ids too. Only the end-to-end tests, in integrationTest, run mutastic on
// the samples, and they're given what that needs below.
tasks.withType<Test>().matching { it.name in setOf("test", "integrationTest") }.configureEach {
    useJUnitPlatform()
    // A failure's message in the log, not only in the report: CardsTest's is a diff of the card,
    // and a Windows job's reports have not always been uploaded.
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
    // A time limit on each test, so one that hangs fails and says where, rather than holding a CI
    // job until it's cut off with no log (Windows's, now and then). The slowest take under a
    // minute (a card, on Windows); five is far past that. Before JUnit interrupts a test,
    // TimeoutDump writes what every thread and process was doing to build/reports/timeouts.
    // `-Pmutastic.testTimeout=2s` makes every test time out, to see a dump.
    systemProperty(
        "junit.jupiter.execution.timeout.default",
        providers.gradleProperty("mutastic.testTimeout").getOrElse("5m"),
    )
    systemProperty("junit.jupiter.extensions.autodetection.enabled", "true")
    systemProperty(
        "junit.jupiter.extensions.autodetection.include",
        "io.mutastic.cli.TimeoutDump,io.mutastic.cli.WorkerLogs",
    )
    val timeoutDumps = layout.buildDirectory.dir("reports/timeouts")
    systemProperty("mutastic.timeoutDumps", timeoutDumps.get().asFile.absolutePath)
    doFirst { timeoutDumps.get().asFile.deleteRecursively() }
    // A failed test's mutastic logs, which its @TempDir would delete (WorkerLogs): kept with the
    // reports, which CI uploads.
    val workerLogs = layout.buildDirectory.dir("reports/worker-logs")
    systemProperty("mutastic.workerLogs", workerLogs.get().asFile.absolutePath)
    doFirst { workerLogs.get().asFile.deleteRecursively() }
    // The end-to-end tests run mutastic against the sample projects, each its own Gradle build.
    systemProperty("mutastic.samples", rootDir.resolve("samples").absolutePath)
    // ProptasticSampleTest runs samples/proptastic against its fixture of proptastic's surface,
    // and against the library too once `-Pproptastic=io.proptastic:proptastic:<version>` (or that
    // line in gradle.properties) names it: until it's on Maven Central, CI can't fetch it.
    providers.gradleProperty("proptastic").orNull?.let { systemProperty("mutastic.proptastic", it) }
    // A JDK 17 for the samples on a Gradle that can't run on 25 (gradle-no-launcher's 8.6): its
    // copy's gradle.properties names it as the daemon's JDK.
    systemProperty(
        "mutastic.jdk17",
        javaToolchains
            .launcherFor { languageVersion = JavaLanguageVersion.of(17) }
            .get()
            .metadata.installationPath.asFile.absolutePath,
    )
    // DocsCommandsTest parses every command the docs show.
    systemProperty("mutastic.docs", rootDir.resolve("docs/src/content/docs").absolutePath)
    // An input, so a change to the docs alone runs it again.
    inputs.dir(rootDir.resolve("docs/src/content/docs")).withPathSensitivity(PathSensitivity.RELATIVE)
    // DocsOutputTest checks the output the docs show is what mutastic prints.
    systemProperty("mutastic.docsOutput", docsOutput.absolutePath)
    inputs.dir(docsOutput).withPathSensitivity(PathSensitivity.RELATIVE)
    // AridRulesTest checks the docs' list of arid rules is the engine's and the contract's.
    inputs.file(rootDir.resolve("docs/src/data/arid.json")).withPathSensitivity(PathSensitivity.RELATIVE)
    // CardsTest checks every card on the samples is the one kept.
    systemProperty("mutastic.cards", cards.absolutePath)
    inputs.dir(cards).withPathSensitivity(PathSensitivity.RELATIVE)
    // StableIdsTest holds the mutants of a fixed set of class files to the ids kept beside them.
    systemProperty("mutastic.ids", ids.absolutePath)
    inputs.dir(ids).withPathSensitivity(PathSensitivity.RELATIVE)
    // RulesFileFormatTest holds the rules files of the last 1.0+ release, once there is one.
    systemProperty(
        "mutastic.lastStableRelease",
        providers.gradleProperty("lastStableRelease").getOrElse(""),
    )
    // The plugins' end-to-end tests list the jar as a project would.
    val pluginsJar = project(":mutastic-plugins").tasks.named<Jar>("jar").flatMap { it.archiveFile }
    inputs.file(pluginsJar).withPathSensitivity(PathSensitivity.NONE)
    systemProperty("mutastic.pluginsJar", pluginsJar.get().asFile.absolutePath)
    // Every event a run writes, and every mutastic.yaml and rules file the tests read, is checked
    // against the schemas docs.mutastic.io serves; mutation.json against the report schema's. The
    // checks are the report module's (its test classes, Schemas).
    val schemas = rootDir.resolve("docs/public/schemas")
    systemProperty("mutastic.schemas", schemas.absolutePath)
    inputs.dir(schemas).withPathSensitivity(PathSensitivity.RELATIVE)
    // ContractTest holds this edition to the editions' contract, published beside the schemas.
    inputs.dir(rootDir.resolve("docs/public/contract")).withPathSensitivity(PathSensitivity.RELATIVE)
    // DocsPluginsTest reads the example plugins the docs show.
    inputs.dir(rootDir.resolve("docs/src/data/plugins")).withPathSensitivity(PathSensitivity.RELATIVE)
    // The Maven plugin's test resolves it, and everything it needs, from a repository in the build.
    systemProperty(
        "mutastic.samplesRepository",
        rootProject.layout.buildDirectory
            .dir("samples-repo")
            .get()
            .asFile.absolutePath,
    )
    systemProperty("mutastic.version", project.version.toString())
}

// The end-to-end tests, which run mutastic on the samples.
tasks.named<Test>("integrationTest") {
    // mutastic's own code that these tests run outside their JVM is measured too: the worker, in
    // a JVM of its own; the Maven extension and plugin, inside Maven; the Gradle plugin, inside
    // the samples' Gradle daemons. Each writes to its own file in jacoco/outside, which the
    // coverage report reads.
    val outside = layout.buildDirectory.dir("jacoco/outside")
    outputs.dir(outside)
    doFirst {
        val agent = the<JacocoTaskExtension>().asJvmArg.substringAfter("-javaagent:").substringBefore("=")
        val directory = outside.get().asFile
        directory.deleteRecursively()
        directory.mkdirs()

        fun measured(name: String) = "-javaagent:$agent=destfile=$directory/$name.exec,append=true,includes=io.mutastic.*"
        systemProperty("mutastic.workerJvmArgs", measured("worker-{worker}"))
        systemProperty("mutastic.coverageAgent", measured("gradle"))
        environment("MAVEN_OPTS", measured("maven"))
    }
    // How many Gradle workers were already running when the tests began. Everything these tests
    // depend on has been built by then, so this is what the build forked to compile mutastic's own
    // JDK 17 modules: the workers that are this build's and not the samples'. CI subtracts it from
    // what is running afterwards, so the step that holds the samples to leaving nothing compares
    // the tests' own leftovers rather than a count that rises and falls with how much each shard
    // had to compile. It is written here, where the task begins, because that is the one moment
    // every dependency has finished and no test has forked anything yet.
    val workersBefore = layout.buildDirectory.file("gradle-workers-before.txt")
    doFirst {
        val running =
            ProcessHandle
                .allProcesses()
                .filter {
                    it
                        .info()
                        .commandLine()
                        .orElse("")
                        .contains("GradleWorkerMain")
                }.count()
        val file = workersBefore.get().asFile
        file.parentFile.mkdirs()
        file.writeText(running.toString())
    }
    dependsOn(rootProject.subprojects.map { "${it.path}:publishAllPublicationsToSamplesRepository" })
}

// CI runs the end-to-end tests in parallel jobs, a share of the test classes each:
// `-Pmutastic.shard=2/4` runs the second of four. Classes go, slowest first, to the share with
// the least time so far, by the seconds each took on CI; a class not listed counts as a short one.
// A number gone stale only unbalances the shares: every class still runs in exactly one.
val secondsOnCi =
    mapOf(
        "CardsTest" to 138,
        "GradlePluginTest" to 119,
        "PluginOperatorsTest" to 94,
        "GateTest" to 59,
        "ParallelTest" to 50,
        "DocsOutputTest" to 60,
        "DocsAridTest" to 60,
        "DocsOperatorsTest" to 25,
        "PricingSampleTest" to 44,
        "MavenPluginTest" to 41,
        "KotlinShapesTest" to 40,
        "SuggestionsTest" to 40,
        "OperatorsTest" to 40,
        "TestsFromTest" to 39,
        "ModuleNamesTest" to 40,
        "IgnoreTest" to 38,
        "BaselineTest" to 35,
        "ReplacedWorkersTest" to 33,
        "IdenticalLinesTest" to 30,
        "NextTest" to 30,
        "LifecycleTest" to 28,
        "ScratchTest" to 28,
        "QuarkusTest" to 27,
        "FalseCatchesTest" to 26,
        "SuitesTest" to 22,
        "ByNameTest" to 16,
        "ExplainTest" to 14,
        "FlakyRunsTest" to 13,
        "RunningElsewhereTest" to 12,
        "NestedTest" to 11,
        "TestSelectionRunsTest" to 11,
        "LombokTest" to 10,
        "ExcludeTestsTest" to 10,
        "ObservableTest" to 9,
        "PolicyTest" to 9,
        "TestNgTest" to 8,
        "SinceTest" to 7,
        "NothingRunsTest" to 6,
        "KillMatrixTest" to 5,
        "ShardTest" to 30,
    )
providers.gradleProperty("mutastic.shard").orNull?.let { shard ->
    val (index, count) = shard.split("/").map(String::toInt)
    val root = file("src/integrationTest/java")
    val classes =
        fileTree(root) { include("**/*Test.java") }
            .files
            .map {
                it
                    .relativeTo(root)
                    .path
                    .removeSuffix(".java")
                    .replace(File.separatorChar, '.')
            }.sortedWith(compareByDescending<String> { secondsOnCi[it.substringAfterLast('.')] ?: 3 }.thenBy { it })
    val load = IntArray(count)
    val mine = mutableListOf<String>()
    for (name in classes) {
        val share = load.indices.minBy { load[it] }
        load[share] += secondsOnCi[name.substringAfterLast('.')] ?: 3
        if (share == index - 1) {
            mine += name
        }
    }
    tasks.named<Test>("integrationTest") {
        filter { mine.forEach { includeTestsMatching(it) } }
    }
}

tasks.jar {
    manifest {
        attributes("Implementation-Version" to project.version)
    }
}

// The docs reference's model of the commands and options (docs/src/data/commands.json), written
// from the CLI's own declarations, as `--help` is. Committed, so the docs build needs no Java; the
// check fails while the committed copy and the code disagree.
val docsModel = rootProject.layout.projectDirectory.file("docs/src/data/commands.json")
val writeDocsModel by tasks.registering(JavaExec::class) {
    description = "Writes the docs' model of the commands and options to build/docs."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "io.mutastic.cli.DocsModel"
    val out = layout.buildDirectory.file("docs/commands.json")
    args(out.get().asFile.absolutePath)
    outputs.file(out)
}
tasks.register<Copy>("exportDocsModel") {
    description = "Writes the docs' model of the commands and options to docs/src/data."
    from(writeDocsModel)
    into(docsModel.asFile.parentFile)
}
val checkDocsModel by tasks.registering {
    description = "Fails when docs/src/data/commands.json isn't what the code declares."
    val written = writeDocsModel.map { it.outputs.files.singleFile }
    val committed = docsModel.asFile
    inputs.files(written, committed)
    doLast {
        if (!committed.exists() || committed.readText() != written.get().readText()) {
            throw GradleException(
                "docs/src/data/commands.json is out of date: just docs-output " +
                    "(./gradlew :mutastic-cli:exportDocsModel)",
            )
        }
    }
}
tasks.check {
    dependsOn(checkDocsModel)
}
// Writes the docs' copy of mutastic's output again, after a change to what it prints. Committed, so
// the docs build needs no Java; DocsOutputTest fails while the copy and the code disagree.
tasks.register<Test>("exportDocsOutput") {
    description = "Writes the output the docs show to docs/src/data/output."
    // Either tier's classes: the integration tier's classpath has the unit tier's.
    testClassesDirs = sourceSets.test
        .get()
        .output.classesDirs + sourceSets["integrationTest"].output.classesDirs
    classpath = sourceSets["integrationTest"].runtimeClasspath
    useJUnitPlatform()
    filter {
        includeTestsMatching("io.mutastic.cli.DocsOutputTest")
        // The arid pages' captures.
        includeTestsMatching("io.mutastic.cli.DocsAridTest")
        // The errors page's captures.
        includeTestsMatching("io.mutastic.cli.ErrorsPageTest")
        // The cards on the operator pages.
        includeTestsMatching("io.mutastic.cli.DocsOperatorsTest")
        // The arid rules' page's list.
        includeTestsMatching("io.mutastic.cli.AridRulesTest")
    }
    systemProperty("mutastic.samples", rootDir.resolve("samples").absolutePath)
    systemProperty("mutastic.docs", rootDir.resolve("docs/src/content/docs").absolutePath)
    systemProperty("mutastic.docsOutput", docsOutput.absolutePath)
    systemProperty("mutastic.docsOutput.write", "true")
    // Its JSON Lines run is checked against the events schema, as in the tests.
    systemProperty("mutastic.schemas", rootDir.resolve("docs/public/schemas").absolutePath)
    outputs.upToDateWhen { false }
}

// Writes the samples' cards again, after a change to what they say: read the diff before committing.
tasks.register<Test>("exportCards") {
    description = "Writes every card on the samples to src/test/cards."
    // Either tier's classes: the integration tier's classpath has the unit tier's.
    testClassesDirs = sourceSets.test
        .get()
        .output.classesDirs + sourceSets["integrationTest"].output.classesDirs
    classpath = sourceSets["integrationTest"].runtimeClasspath
    useJUnitPlatform()
    filter { includeTestsMatching("io.mutastic.cli.CardsTest") }
    systemProperty("mutastic.samples", rootDir.resolve("samples").absolutePath)
    systemProperty("mutastic.cards", cards.absolutePath)
    systemProperty("mutastic.cards.write", "true")
    systemProperty("mutastic.schemas", rootDir.resolve("docs/public/schemas").absolutePath)
    outputs.upToDateWhen { false }
}

// Writes the kept ids again, after a new operator or a change meant to move ids: read the diff
// before committing, since a moved id breaks the ignores and baselines that name it.
tasks.register<Test>("exportIds") {
    description = "Writes the kept ids (src/test/ids/ids.tsv), and how released rules files and mutastic.yaml read."
    // Either tier's classes: the integration tier's classpath has the unit tier's.
    testClassesDirs = sourceSets.test
        .get()
        .output.classesDirs + sourceSets["integrationTest"].output.classesDirs
    classpath = sourceSets["integrationTest"].runtimeClasspath
    useJUnitPlatform()
    filter {
        includeTestsMatching("io.mutastic.cli.StableIdsTest")
        includeTestsMatching("io.mutastic.cli.RulesFileFormatTest")
        includeTestsMatching("io.mutastic.cli.ConfigurationFormatTest")
    }
    val pluginsJar = project(":mutastic-plugins").tasks.named<Jar>("jar").flatMap { it.archiveFile }
    inputs.file(pluginsJar).withPathSensitivity(PathSensitivity.NONE)
    systemProperty("mutastic.pluginsJar", pluginsJar.get().asFile.absolutePath)
    systemProperty("mutastic.docs", rootDir.resolve("docs/src/content/docs").absolutePath)
    systemProperty("mutastic.ids", ids.absolutePath)
    systemProperty("mutastic.ids.write", "true")
    systemProperty(
        "mutastic.lastStableRelease",
        providers.gradleProperty("lastStableRelease").getOrElse(""),
    )
    outputs.upToDateWhen { false }
}
