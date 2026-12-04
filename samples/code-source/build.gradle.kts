// A JDK 17 project whose code finds its own files from its classes' code source, as Spring Boot's
// `ApplicationHome` and many libraries do: `Shelf.class.getProtectionDomain().getCodeSource()` is
// the build's classes directory in Gradle's test JVM. For mutastic's end-to-end tests: its tests
// must pass in mutastic's worker as they do in Gradle's.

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
