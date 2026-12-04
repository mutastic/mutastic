// A JDK 17 project with a security provider of its own, which its tests register with the JDK's
// provider list (`java.security.Security`) and then ask for by name. That list is the JVM's, and
// `Security.addProvider` keeps the first provider of a name, so a test worker that ran the tests
// before keeps that first registration. For mutastic's end-to-end tests: every mutant of
// `SumDigest` changes every digest, so the tests catch each one.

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
