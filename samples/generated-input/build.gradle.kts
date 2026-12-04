// A JDK 17 project whose tests read a file a task of its own writes, which its test task depends
// on, as proptastic's tests read the TLC jar its `fetchTlaTools` task fetches. For mutastic's
// end-to-end tests: mutastic must build what the test task depends on, or the tests fail in its
// coverage pass on a fresh checkout and nowhere else.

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

dependencies {
    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val rates = layout.buildDirectory.file("rates.txt")

val writeRates by tasks.registering {
    outputs.file(rates)
    doLast { rates.get().asFile.writeText("20\n") }
}

tasks.test {
    useJUnitPlatform()
    dependsOn(writeRates)
    systemProperty("rates", rates.get().asFile.absolutePath)
}
