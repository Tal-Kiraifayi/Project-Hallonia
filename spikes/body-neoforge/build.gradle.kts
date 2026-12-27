// Throwaway spike: a server-side NeoForge mod that runs the companion body checks headless and stops the server.
//
//   gradlew build                the mod jar, with the shared core inside it, and the guard that looks for it there
//   gradlew headlessChecks       every check in a development server, judged (the run "checks", mode checks)
//   gradlew startFromBuiltJar -PjarStartPort=<port>
//                                every check in a server that loads the mod from the built jar alone, judged
//   (each run in run/ first asks requireCheckServer: run/ must hold an empty .hallonia-check-server)
//   gradlew runServer            the play start (the run "server", mode demo): runs no check and stays up
//   gradlew runServerModOff -PmodOffWorld=<name>
//                                the same start with no mode, in the world named: the mod does nothing
//
// The mod reads the system property hallonia.spike.mode once as it loads (SpikeMod), as the Paper spike does: demo
// plays, checks runs the checks and stops the server, anything else or nothing does nothing.
import java.time.Duration
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

plugins {
    java
    id("net.neoforged.moddev") version "2.0.148"
}

version = "0.0.1"
group = "dev.hallonia.spike"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

// Holds nothing: a server started with it has neither this mod's classes nor the core's on its class path, so it can
// only load them from the built jar in its mods folder.
val noModClasses: SourceSet = sourceSets.create("noModClasses")
// The start from the built jar has a run folder of its own, made for it and removed after it, so no other run ever
// sees the mod twice (once from the build, once from a jar left in a mods folder).
val jarRunFolderName = "run-from-jar"
val jarRunFolder = layout.projectDirectory.dir(jarRunFolderName)
// The mod's one switch, read once as it loads (SpikeMod).
val modeProperty = "hallonia.spike.mode"
// The world the run serverModOff opens, as the game's own --world, given with -PmodOffWorld=<name>: a plain name only,
// the rule copy-run.sh has for a folder name, so the name stays one folder inside the run folder. Windows also refuses a
// folder name ending in '.' and the device names (con, nul, prn, aux, com1-9, lpt1-9, with or without an ending), in
// any case, so those are refused here on every system. Asked only when given.
val windowsDeviceName = Regex("(?i)(con|nul|prn|aux|com[1-9]|lpt[1-9])(\\..*)?")
val modOffWorld: List<String> = providers.gradleProperty("modOffWorld").orNull?.let { name ->
    if (!Regex("[A-Za-z0-9._-]+").matches(name) || name.startsWith("-") || name.endsWith(".") ||
        windowsDeviceName.matches(name)) {
        throw GradleException("modOffWorld must be a plain name of letters, digits, '.', '_' or '-', not ending in '.'" +
            " and not a Windows device name")
    }
    listOf("--world", name)
} ?: emptyList()

neoForge {
    version = providers.gradleProperty("neoforge.version").get()

    runs {
        // The play start: never builds an arena and never stops the server.
        create("server") {
            server()
            programArgument("--nogui")
            systemProperty(modeProperty, "demo")
        }
        // The same start with the mode property absent, so the mod does nothing and says so ("SPIKE|not started"). The
        // conversion's proof (prove_paper_world_conversion.py) starts its NeoForge server by this run alone.
        create("serverModOff") {
            server()
            programArgument("--nogui")
            programArguments.addAll(modOffWorld)
        }
        // The checks, in the same run folder: build their arenas, write the results and stop the server.
        create("checks") {
            server()
            programArgument("--nogui")
            systemProperty(modeProperty, "checks")
        }
        // The same server with the mod read from its mods folder, as a built jar (the shared core story, criterion 6).
        // Still the development launcher, not an installed NeoForge server.
        create("serverWithBuiltJar") {
            server()
            programArgument("--nogui")
            sourceSet = noModClasses
            loadedMods = emptySet()
            gameDirectory = jarRunFolder
            systemProperty(modeProperty, "checks")
        }
    }
    addModdingDependenciesTo(noModClasses)

    mods {
        create("hallonia_spike") {
            sourceSet(sourceSets.main.get())
        }
    }
}

// The shared core, by the coordinates Gradle replaces with the included build in core/. On the class path for
// development and compiling, and as a jar inside the mod jar, which is how a built mod reaches a library: NeoForge's
// jar-in-jar (https://docs.neoforged.net/toolchain/docs/dependencies/nonmclibs/). Without it a server started from the
// built jar stops with NoClassDefFoundError for the core's first class.
dependencies {
    implementation("dev.hallonia:core")
    jarJar("dev.hallonia:core")
}

// ---- the guard: the core inside the mod jar ----

// A green development run proves nothing about the jar: it finds the core on the class path. So "build" opens the
// jar it just made and fails unless the jar-in-jar metadata names the core and the jar it names holds the core's
// way-finding. It reads the jar task's own output, never a folder of jars where an older one may lie, and the
// metadata rather than a file name, which changes with the core's group and version.
val coreInModJar = tasks.register("coreInModJar") {
    group = "verification"
    description = "Fails unless the mod jar holds the shared core as an embedded jar."
    val modJar = tasks.jar.flatMap { it.archiveFile }
    inputs.file(modJar)
    doLast {
        val jar = modJar.get().asFile
        ZipFile(jar).use { zip ->
            val metadata = zip.getEntry("META-INF/jarjar/metadata.json")
                ?: throw GradleException("${jar.name} has no META-INF/jarjar/metadata.json: the core is not embedded.")
            @Suppress("UNCHECKED_CAST")
            val jars = (groovy.json.JsonSlurper().parse(zip.getInputStream(metadata)) as Map<String, Any?>)["jars"]
                as? List<Map<String, Any?>> ?: emptyList()
            val core = jars.firstOrNull {
                val identifier = it["identifier"] as? Map<*, *>
                identifier?.get("group") == "dev.hallonia" && identifier["artifact"] == "core"
            } ?: throw GradleException("${jar.name}: the jar-in-jar metadata names no dev.hallonia:core.")
            val path = core["path"] as? String
            val embedded = path?.let { zip.getEntry(it) }
                ?: throw GradleException("${jar.name}: the metadata names $path for the core, and the jar has no such entry.")
            val bytes = zip.getInputStream(embedded).readBytes()
            val holdsWayFinder = ZipInputStream(bytes.inputStream()).use { inner ->
                generateSequence { inner.nextEntry }.any { it.name == "dev/hallonia/spike/core/WayFinder.class" }
            }
            if (!holdsWayFinder) {
                throw GradleException("${jar.name}: $path holds no dev/hallonia/spike/core/WayFinder.class.")
            }
            logger.lifecycle("${jar.name} holds the core as $path")
        }
    }
}

tasks.check {
    dependsOn(coreInModJar)
}

// ---- the headless run, judged ----

val results = layout.projectDirectory.file("run/spike-results.tsv").asFile

// The play start's console takes the server's commands, "stop" among them: Gradle gives a run no input unless told to.
tasks.named<JavaExec>("runServer") {
    standardInput = System.`in`
}
tasks.named<JavaExec>("runServerModOff") {
    standardInput = System.`in`
}

// Results left by an earlier run must not be taken for this one's if the server dies early.
tasks.named("runChecks") {
    doFirst {
        if (results.exists() && !results.delete()) {
            throw GradleException("Could not delete $results. An old result could be taken for this run's.")
        }
    }
}

// The checks run puts a player with no client on the server's list, so the game's login path writes usercache.json and
// NeoForge's login handler usernamecache.json in run/. Each is kept aside before the run and put back after it, in a
// finalizer, so also when the run fails or hits its time limit; a file that was absent is deleted again. A kept copy
// found at the start is from a killed run (no finalizer ran): it is put back first, before the next checks run and
// before a play start, so it never overwrites what a play start wrote later. Bytes are copied, never read. What a play
// start writes is never kept or put back: those are real players' names, and the server's own. Not needed for the
// start from the built jar: its run-from-jar/ is made fresh and removed whole.
val nameFiles = listOf("usercache.json", "usernamecache.json")
val runFolder = layout.projectDirectory.dir("run").asFile
val nameFilesKept = layout.buildDirectory.dir("name-files-kept").get().asFile

// Hallonia's own rule (TD-24, TD-25): a run writes only in a check server's folder, one marked as such and holding no
// played world's copy. The rule is Paper's, in one place: ../body-paper/check_server.py, which decides by names alone.
// Guarded: the three runs that write in run/ (server, serverModOff, checks), and the task that keeps the name
// files there (the one that puts them back only restores what a guarded run kept), before the run's own preparation can write. Not guarded: serverWithBuiltJar, which writes only
// in run-from-jar/, a folder copy-run.sh makes new and marks, and removes after; a client run (a developer's own game
// folder) is not named here and is not asked: this spike has none.
// The interpreter the run's Python scripts are started with: python, or -Ppython=<interpreter> where there is none by
// that name, as in ../body-paper/build.gradle.kts.
val python = providers.gradleProperty("python").getOrElse("python")
val requireCheckServer = tasks.register<Exec>("requireCheckServer") {
    description = "Fails, saying why, unless run/ is a check server's folder."
    commandLine(python, file("../body-paper/check_server.py"), runFolder)
}
listOf("server", "serverModOff", "checks").forEach { run ->
    val name = run.replaceFirstChar { it.uppercase() }
    tasks.named("prepare${name}Run") { dependsOn(requireCheckServer) }
    tasks.named("run$name") { dependsOn(requireCheckServer) }
}

fun deleteOrFail(file: File) {
    if (file.exists() && !file.delete()) throw GradleException("Could not delete $file.")
}

// Puts each kept file back, or deletes the file where it was kept as absent; nothing kept for a file leaves it alone.
fun putNameFilesBack() {
    nameFiles.forEach { name ->
        val kept = nameFilesKept.resolve(name)
        val absent = nameFilesKept.resolve("$name.absent")
        if (kept.exists()) {
            runFolder.mkdirs()
            kept.copyTo(runFolder.resolve(name), overwrite = true)
        } else if (absent.exists()) {
            deleteOrFail(runFolder.resolve(name))
        }
        deleteOrFail(kept)
        deleteOrFail(absent)
        deleteOrFail(nameFilesKept.resolve("$name.part"))
    }
    nameFilesKept.delete()
}

val keepNameFiles = tasks.register("keepNameFiles") {
    description = "Keeps usercache.json and usernamecache.json of run/ aside, or notes each as absent."
    dependsOn(requireCheckServer)
    doLast {
        putNameFilesBack()
        nameFilesKept.mkdirs()
        nameFiles.forEach { name ->
            val file = runFolder.resolve(name)
            if (file.exists()) {
                // Under its own name only once it is whole, so a run killed here leaves no half copy to put back.
                val part = file.copyTo(nameFilesKept.resolve("$name.part"), overwrite = true)
                if (!part.renameTo(nameFilesKept.resolve(name))) throw GradleException("Could not keep $name aside.")
            } else nameFilesKept.resolve("$name.absent").writeBytes(ByteArray(0))
        }
    }
}

val restoreNameFiles = tasks.register("restoreNameFiles") {
    // Not guarded: it writes only where an earlier, guarded run kept a copy aside, so after a killed run it must also
    // work in a folder whose mark was taken away.
    description = "Puts back the two name files the checks run's server wrote over, and removes the kept copies."
    doLast { putNameFilesBack() }
}

tasks.named("runChecks") {
    dependsOn(keepNameFiles)
    finalizedBy(restoreNameFiles)
}
listOf("runServer", "runServerModOff").forEach { playStart ->
    tasks.named(playStart) { dependsOn(restoreNameFiles) }
}

tasks.register<Exec>("headlessChecks") {
    group = "verification"
    description = "Runs every check in a real server and fails unless the results match expected-results.tsv."
    dependsOn("runChecks")
    commandLine(python, file("../check_results.py"), results, file("expected-results.tsv"))
}

// ---- the start from the built jar (the shared core story, criterion 6) ----

// Its own port, given each time, and the run folder it is copied from by copy-run.sh (default: this spike's run/).
val jarStartPort = providers.gradleProperty("jarStartPort")
val jarStartFrom = providers.gradleProperty("jarStartFrom").orElse("run")
val jarStartResults = layout.buildDirectory.file("jar-start/spike-results.tsv")
val jarStartLog = layout.buildDirectory.file("jar-start/latest.log")

val makeJarRunFolder = tasks.register<Exec>("makeJarRunFolder") {
    description = "Copies a run folder into run-from-jar/ with copy-run.sh, on the port given as -PjarStartPort."
    // The guard first, so a jar without the core stops the start before any folder is made.
    dependsOn(coreInModJar)
    doFirst {
        val port = jarStartPort.orNull ?: throw GradleException("Give the start from the jar a port: -PjarStartPort=<port>.")
        if (jarRunFolder.asFile.exists()) {
            throw GradleException("$jarRunFolderName/ is left from an earlier start; remove it first.")
        }
        jarStartResults.get().asFile.delete()
        jarStartLog.get().asFile.delete()
        commandLine("bash", file("copy-run.sh"), jarStartFrom.get(), port, jarRunFolderName)
    }
}

// The run's own preparation makes its game folder, so the copy comes first, into a folder that is not there yet.
tasks.named("prepareServerWithBuiltJarRun") {
    dependsOn(makeJarRunFolder)
}

val putBuiltJar = tasks.register<Copy>("putBuiltJar") {
    description = "Puts the built mod jar in the mods folder of run-from-jar/."
    dependsOn(makeJarRunFolder, coreInModJar)
    from(tasks.jar)
    into(jarRunFolder.dir("mods"))
}

// Keeps what the start wrote, then removes its folder, whether the start passed or not.
val removeJarRunFolder = tasks.register("removeJarRunFolder") {
    description = "Keeps the results and log of the start from the jar under build/jar-start, and removes run-from-jar/."
    doLast {
        val folder = jarRunFolder.asFile
        folder.resolve("spike-results.tsv").takeIf { it.exists() }?.copyTo(jarStartResults.get().asFile, overwrite = true)
        folder.resolve("logs/latest.log").takeIf { it.exists() }?.copyTo(jarStartLog.get().asFile, overwrite = true)
        if (folder.exists() && !folder.deleteRecursively()) {
            throw GradleException("Could not remove $folder. Remove it before any other run.")
        }
    }
}

tasks.named<JavaExec>("runServerWithBuiltJar") {
    dependsOn(putBuiltJar)
    finalizedBy(removeJarRunFolder)
    val coreBuild = file("../../core/build").canonicalFile
    val modOutput = layout.buildDirectory.get().asFile.canonicalFile
    doFirst {
        // Nothing of this repository's builds on the class path, or the start would prove nothing about the jar.
        val ours = classpath.files.map { it.canonicalFile }.filter { it.startsWith(coreBuild) || it.startsWith(modOutput) }
        if (ours.isNotEmpty()) {
            throw GradleException("The start from the jar has this repository's builds on its class path: ${ours.map { it.name }}")
        }
    }
}

tasks.register<Exec>("startFromBuiltJar") {
    group = "verification"
    description = "Starts a server that loads the mod from the built jar alone, runs every check and judges the results."
    dependsOn("runServerWithBuiltJar", removeJarRunFolder)
    commandLine(python, file("../check_results.py"), jarStartResults.get().asFile, file("expected-results.tsv"))
}

// ---- the run's own limit (TD-31) ----

// Gradle's task timeout ends a check run that passes it, the server's process with it (Gradle user manual, "Task
// timeouts"). Whole minutes; -PcheckRunLimitMinutes=<minutes> gives another. Not on the play starts.
val runLimitMinutes = 5L
val checkRunLimitMinutes: Long = providers.gradleProperty("checkRunLimitMinutes").orNull?.let { asked ->
    asked.toLongOrNull()?.takeIf { it > 0 }
        ?: throw GradleException("-PcheckRunLimitMinutes takes a whole number of minutes above 0, not \"$asked\".")
} ?: runLimitMinutes
val checkRuns = setOf("runChecks", "runServerWithBuiltJar")

// Gradle fails a task its timeout ended with exactly this, and no task with it otherwise (TimeoutStep, Gradle 9.8.2).
fun endedByTheLimit(task: Task) = generateSequence(task.state.failure) { it.cause }
    .any { it.javaClass == GradleException::class.java && it.message == "Timeout has been exceeded" }

val reportRunLimit = tasks.register("reportRunLimit") {
    description = "Prints one line when a check run was ended by its time limit, and nothing otherwise."
    doLast {
        if (gradle.taskGraph.allTasks.any { it.name in checkRuns && endedByTheLimit(it) }) {
            val limit = if (checkRunLimitMinutes == 1L) "1 minute" else "$checkRunLimitMinutes minutes"
            logger.error("The check run passed its limit of $limit and was ended, its server with it " +
                "(-PcheckRunLimitMinutes overrides the limit).")
        }
    }
}
checkRuns.forEach { name ->
    tasks.named(name) {
        timeout.set(Duration.ofMinutes(checkRunLimitMinutes))
        finalizedBy(reportRunLimit)
    }
}
