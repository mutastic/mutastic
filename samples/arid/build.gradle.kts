// A small project for the docs' Arid rules page: a class for each rule, each with a test that
// checks the behaviour the rule's skip could hide, which MUTASTIC_ARID=audit shows it catching.
// On JDK 25, as gatherers came in 24.
plugins {
    java
}

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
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
