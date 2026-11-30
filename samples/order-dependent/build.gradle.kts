// A JDK 17 project whose test classes pass only in the order the build runs them, by class name:
// ABootstrapTest sets logging up for the whole JVM, BResetTest puts it back, and CLocalLoggerTest
// needs it as it was. Run without BResetTest, as a mutant only the other two reach is,
// CLocalLoggerTest fails whatever the mutant does. For mutastic's end-to-end tests.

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

tasks.test {
    useJUnitPlatform()
}
