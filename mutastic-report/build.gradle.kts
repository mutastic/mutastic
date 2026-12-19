// The formats: people's (full, brief, concise, grouped), agents', JSON Lines, and the report
// files other tools read. They know the result model, not how the engine found it.
plugins {
    `java-library`
}

description =
    "Internal to mutastic, not for direct use: its output formats, for people, for agents, JSON Lines, and report files other tools read."

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

dependencies {
    api(project(":mutastic-api"))

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.assertj)
    testImplementation(libs.json.schema.validator)
    testRuntimeOnly(libs.junit.platform.launcher)
}

// The HTML report's page, built in report-ui/ (node report-ui/build.mjs) and committed there with
// its checksum, which ReportFilesTest holds it to.
val reportPage = rootDir.resolve("report-ui/report.html")

tasks.processResources {
    from(reportPage) { into("io/mutastic/report") }
}

tasks.test {
    systemProperty("mutastic.reportPage", rootDir.resolve("report-ui").absolutePath)
    inputs.dir(rootDir.resolve("report-ui")).withPathSensitivity(PathSensitivity.RELATIVE)
    useJUnitPlatform()
    // The schemas docs.mutastic.io serves, which every event the tests write is checked against.
    val schemas = rootDir.resolve("docs/public/schemas")
    systemProperty("mutastic.schemas", schemas.absolutePath)
    inputs.dir(schemas).withPathSensitivity(PathSensitivity.RELATIVE)
    // SchemaCompatibilityTest holds the schema to the last 1.0+ release's, once there is one.
    systemProperty(
        "mutastic.lastStableRelease",
        providers.gradleProperty("lastStableRelease").getOrElse(""),
    )
}
