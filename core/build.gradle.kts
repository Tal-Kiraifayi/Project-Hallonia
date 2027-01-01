// The rules a companion follows that need no game: hunger, planning a craft, fuel, break time, reach.
// Nothing is on the compile classpath, so a Bukkit, Paper or Minecraft class in here fails the build.
plugins {
    `java-library`
}

// The coordinates both platform builds ask for it by, dev.hallonia:core; Gradle gives them this build in its place.
// The version also names the jar embedded in the mod and its range there.
group = "dev.hallonia"
version = "0.0.1"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}
