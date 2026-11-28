// Lombok before 1.18.34, which marks nothing it writes as its own: `@Data`'s `equals` and
// `canEqual` carry no `@lombok.Generated`, as 1.18.34's do. Its `canEqual`, only `return other
// instanceof Order`, says they're Lombok's.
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
    compileOnly("org.projectlombok:lombok:1.18.30")
    annotationProcessor("org.projectlombok:lombok:1.18.30")

    testImplementation(platform("org.junit:junit-bom:5.12.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}
