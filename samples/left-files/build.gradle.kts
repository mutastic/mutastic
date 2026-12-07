// A JDK 17 project whose code keeps unsent messages in a file in the working directory, which its
// test starts from, as persistasaurus's tests meet the flows its SQLite execution log holds. A
// mutant that keeps a sent message leaves the file behind, and the test then fails on its own,
// mutant or not, until the file goes: in a clean copy of the working directory, it passes.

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
    testImplementation(platform("org.junit:junit-bom:5.12.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}
