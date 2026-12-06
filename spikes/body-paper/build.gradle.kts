// Throwaway spike: a Paper plugin that proves the companion body through the public Paper API only.
//
//   gradlew check            builds everything and runs the unit tests of the core. No server needed.
//   gradlew headlessChecks   also runs every check in a real server and fails unless the results are as expected.
//
// Three layers, each compiled against the ones before it and nothing else:
//   core      (the core project)   rules with no game class
//   main      (src/main)           the Paper adapter and the demo, against the Paper API only
//   headless  (src/headless)       the check harness, the checks and the plugin's entry point
plugins {
    java
}

group = "dev.hallonia.spike"
version = "0.0.1"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

evaluationDependsOn(":core")
val coreClasses = project(":core").the<SourceSetContainer>()["main"].output

// The API only, never the server jar, so any use of server internals fails the build.
// The version is the server's own: server/paper-26.3-273.jar.
val paperApi = "io.papermc.paper:paper-api:26.3.build.273-stable"

val headless: SourceSet = sourceSets.create("headless") {
    compileClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath
}

dependencies {
    implementation(project(":core"))
    compileOnly(paperApi)
}

// The commit this build was made from, with "-dirty" if files were changed since. It becomes part of the
// plugin's version, so the server log and the /version command say which build is running.
val headCommit = providers.exec {
    commandLine("git", "rev-parse", "--short=7", "HEAD")
    isIgnoreExitValue = true
}.standardOutput.asText.map { it.trim() }

// Every changed or new file that git does not ignore. "git describe --dirty" would not count a new file,
// and a new source file is in the jar all the same.
val changedFiles = providers.exec {
    commandLine("git", "status", "--porcelain", "--untracked-files=all")
    isIgnoreExitValue = true
}.standardOutput.asText.map { it.trim() }

val buildCommit = headCommit.zip(changedFiles) { commit, changed ->
    if (commit.isEmpty()) "unknown" else if (changed.isEmpty()) commit else "$commit-dirty"
}

tasks.processResources {
    val commit = buildCommit.get()
    inputs.property("buildCommit", commit)
    filesMatching("plugin.yml") {
        expand("buildCommit" to commit)
    }
}

tasks.jar {
    archiveFileName = "hallonia-body-spike.jar"
    from(headless.output)
    from(coreClasses)
}

// "check" has to mean the whole plugin builds: the jar holds all three layers, the entry point among them.
tasks.check {
    dependsOn(tasks.jar)
}

// ---- the headless run ----

// A server folder set up as the README describes. Give a second checkout its own: -PserverDir=<folder>.
val serverDir = layout.projectDirectory.dir(providers.gradleProperty("serverDir").getOrElse("server"))
val results = serverDir.file("spike-results.tsv").asFile
val serverLog = layout.buildDirectory.file("headless-server.log")
// -Plong adds the one check that takes seven and a half minutes (45 logs to charcoal).
val withLongCheck = providers.gradleProperty("long").isPresent

val installPlugin = tasks.register<Copy>("installPlugin") {
    description = "Puts the plugin jar in the server folder."
    from(tasks.jar)
    into(serverDir.dir("plugins"))
}

val headlessRun = tasks.register<Exec>("headlessRun") {
    group = "verification"
    description = "Starts the server, which runs every check at once, writes spike-results.tsv and stops."
    dependsOn(installPlugin)
    workingDir = serverDir.asFile
    val java = javaToolchains.launcherFor(project.java.toolchain).map { it.executablePath.asFile.absolutePath }
    doFirst {
        val paper = serverDir.asFile.listFiles { file -> file.name.startsWith("paper-") && file.name.endsWith(".jar") }
            ?.singleOrNull()
            ?: throw GradleException("No single paper-*.jar in ${serverDir.asFile}. Set the server folder up as the README describes.")
        // Results left by an earlier run must not be taken for this one's if the server dies early.
        if (results.exists() && !results.delete()) {
            throw GradleException("Could not delete $results. An old result could be taken for this run's.")
        }
        serverLog.get().asFile.parentFile.mkdirs()
        standardOutput = serverLog.get().asFile.outputStream()
        val asked = mutableListOf(java.get(), "-Xmx2G", "-Dhallonia.spike.mode=checks")
        if (withLongCheck) {
            asked += "-Dhallonia.spike.long=true"
        }
        commandLine(asked + listOf("-jar", paper.name, "--nogui", "--world", "world"))
    }
}

tasks.register<Exec>("headlessChecks") {
    group = "verification"
    description = "Runs every check in a real server and fails unless the results match expected-results.tsv."
    dependsOn(headlessRun)
    val judge = mutableListOf<Any>("python", file("../check_results.py"), results, file("expected-results.tsv"))
    if (withLongCheck) {
        // Asked for by name, so that a long run in which it did not run is not taken for a pass.
        judge += "smelt_45_spruce_logs"
    }
    commandLine(judge)
}
