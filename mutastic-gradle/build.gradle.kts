// Gradle builds: an init script added with `-I` reads what each module's `test` task would run.
// Found by the CLI as a BuildTool.
plugins {
    `java-library`
}

description =
    "Internal to mutastic, not for direct use: reads a Gradle build's test setup. To run mutastic from Gradle, apply the io.mutastic plugin."

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

dependencies {
    api(project(":mutastic-api"))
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
