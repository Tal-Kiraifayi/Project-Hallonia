// The Paper plugin, through the public Paper API only, and the checks that prove it in a real server.
//
//   gradlew check            builds everything and runs the unit tests of the core. No server needed.
//   gradlew test             runs the adapter's own unit tests only; the core's run with check (or :core:test).
//   gradlew headlessChecks   also runs every check in a real server and fails unless the results are as expected.
//
// Three layers, each compiled against the ones before it and nothing else:
//   core      (core/, a build of its own that this one includes)   rules with no game class
//   main      (src/main)           the Paper adapter, its normal start and its demo, against the Paper API only
//   headless  (src/headless)       the check harness, the checks and the plugin's start class for them
//
// Two jars of one build (docs/design/normal-start.md):
//   hallonia.jar         core and main: what a server owner installs, and what testers play (redeploy.sh)
//   hallonia-checks.jar  all three layers: what a run of the checks installs, under the first one's name
import java.net.InetAddress
import java.net.ServerSocket
import java.time.Duration

plugins {
    java
}

group = "dev.hallonia.spike"
// The one place the plugin's version is held: VERSION at the repository's root. plugin.yml gets it as ${pluginVersion},
// and scripts/check_release_version.py refuses a release tag or a jar that does not match it.
version = layout.projectDirectory.file("../../VERSION").asFile.readText().trim()

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

// The AI loop's tool list: one data file at the repository root, the source of the words the AI is shown.
val toolList = layout.projectDirectory.file("../../ai/loop-tools.json")
// The evaluation set (S0.2.6), whose snapshots the adapter's tests compare with the snapshot's wire form.
val evaluationSet = layout.projectDirectory.file("../../ai/evaluation/set.json")
// The give_order argument cases, held once for the game and the evaluation stand-in, which the adapter's tests run.
val orderArgumentCases = layout.projectDirectory.file("../../ai/order-argument-cases.json")

// The core is another build, whose source sets cannot be named from here: its jar is asked for, by the coordinates
// Gradle replaces with that build, and unpacked into the plugin's jar as its classes were copied before.
val coreJar: Configuration = configurations.create("coreJar") {
    isCanBeConsumed = false
    isTransitive = false
}

// The API only, never the server jar, so any use of server internals fails the build.
// The version is the server's own: server/paper-26.4.1-94.jar (beta channel).
val paperApi = "io.papermc.paper:paper-api:26.4.1.build.94-beta"

val headless: SourceSet = sourceSets.create("headless") {
    compileClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath
}

dependencies {
    implementation("dev.hallonia:core")
    "coreJar"("dev.hallonia:core")
    compileOnly(paperApi)
    // The adapter's own unit tests (src/test): the tool list against the repository's file. Gson comes with the API.
    testImplementation(paperApi)
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// The harness's pure helpers (Release) are unit-tested without a server.
sourceSets.test {
    compileClasspath += headless.output
    runtimeClasspath += headless.output
}

tasks.test {
    useJUnitPlatform()
    // The tool list's data file, at the repository root, which the tests compare the served list with.
    systemProperty("hallonia.loopTools", toolList.asFile.absolutePath)
    // The evaluation set, whose snapshots must be ones the game can send.
    systemProperty("hallonia.evaluationSet", evaluationSet.asFile.absolutePath)
    // The argument cases, which the game's argument checks must answer as each case expects.
    systemProperty("hallonia.orderArgumentCases", orderArgumentCases.asFile.absolutePath)
    // The two jars and the checks' own classes: which jar holds what (PluginJarsTest).
    val ownersJar = tasks.jar.flatMap { it.archiveFile }
    val checksJar = tasks.named<Jar>("checksJar").flatMap { it.archiveFile }
    inputs.files(ownersJar, checksJar)
    val headlessClasses = headless.java.classesDirectory
    doFirst {
        systemProperty("hallonia.ownersJar", ownersJar.get().asFile.absolutePath)
        systemProperty("hallonia.checksJar", checksJar.get().asFile.absolutePath)
        systemProperty("hallonia.headlessClasses", headlessClasses.get().asFile.absolutePath)
    }
    // The files are inputs, so an edit to any of them runs the tests again rather than leaving them up to date.
    inputs.file(toolList)
    inputs.file(evaluationSet)
    inputs.file(orderArgumentCases)
}

// The commit this build was made from, with "-dirty" if files were changed since. It becomes part of the
// plugin's version, so the server log and the /version command say which build is running.
val headCommit = providers.exec {
    commandLine("git", "rev-parse", "HEAD")
    isIgnoreExitValue = true
}.standardOutput.asText.map { it.trim() }

// Every changed or new file that git does not ignore. "git describe --dirty" would not count a new file,
// and a new source file is in the jar all the same.
val changedFiles = providers.exec {
    commandLine("git", "status", "--porcelain", "--untracked-files=all")
    isIgnoreExitValue = true
}.standardOutput.asText.map { it.trim() }

// Read once per build, so the plugin's version and the stamp handed to the judge come from the same reading.
// The stamp is the full commit; the version shows its first seven characters.
val buildStamp: String by lazy {
    val commit = headCommit.get()
    if (commit.isEmpty()) "unknown" else if (changedFiles.get().isEmpty()) commit else "$commit-dirty"
}
val buildCommit: String by lazy {
    if (buildStamp == "unknown") buildStamp
    else buildStamp.take(7) + (if (buildStamp.endsWith("-dirty")) "-dirty" else "")
}

/** Fills in plugin.yml, which is written once: the build, and the class that jar's plugin starts with. */
fun ProcessResources.fillInDescriptor(startClass: String) {
    val values = mapOf("pluginVersion" to project.version.toString(), "buildCommit" to buildCommit, "startClass" to startClass)
    inputs.properties(values)
    filesMatching("plugin.yml") {
        expand(values)
    }
}

tasks.processResources {
    fillInDescriptor("dev.hallonia.spike.paper.CompanionPlugin")
    // Copied as it is, so the jar serves the file's words unchanged.
    from(toolList)
}

// The checks' own copy of the descriptor, from the same file.
tasks.named<ProcessResources>("processHeadlessResources") {
    from(sourceSets.main.map { it.resources.matching { include("plugin.yml") } })
    fillInDescriptor("dev.hallonia.spike.paper.SpikePlugin")
}

/** The core's classes, inside a plugin jar. */
fun Jar.holdTheCore() {
    // Paper loads a plugin's libraries from Maven Central only, so the core travels inside the plugin jar, as its
    // classes; the core jar's own manifest is not one of them.
    from(coreJar.elements.map { jars -> jars.map { zipTree(it) } }) {
        exclude("META-INF/MANIFEST.MF")
    }
}

// What a server owner installs: no class of the checks is in it (PluginJarsTest).
val pluginFileName = "hallonia.jar"
tasks.jar {
    archiveFileName = pluginFileName
    holdTheCore()
}

val checksJar = tasks.register<Jar>("checksJar") {
    description = "Builds the plugin with the checks in it, for a check server only."
    archiveFileName = "hallonia-checks.jar"
    from(sourceSets.main.map { it.output }) {
        exclude("plugin.yml")
    }
    from(headless.output)
    holdTheCore()
}

// "check" has to mean the whole plugin builds: the checks' jar holds all three layers, both start classes among them.
// It also runs the core's unit tests, once: an included build's tasks run only when a task here depends on them.
tasks.check {
    dependsOn(tasks.jar, checksJar)
    dependsOn(gradle.includedBuild("core").task(":check"))
}

// ---- the headless run ----

// A server folder set up as the README describes. Give a second checkout its own: -PserverDir=<folder>.
val serverDir = layout.projectDirectory.dir(providers.gradleProperty("serverDir").getOrElse("server"))
val results = serverDir.file("spike-results.tsv").asFile
val serverLog = layout.buildDirectory.file("headless-server.log")
// The interpreter the run's Python scripts are started with: python, or -Ppython=<interpreter> where there is none by
// that name (a CI runner may have only python3; test_check_server.py passes its own).
val python = providers.gradleProperty("python").getOrElse("python")
// -Plong adds the one check that takes seven and a half minutes (45 logs to charcoal).
val withLongCheck = providers.gradleProperty("long").isPresent
// -Preload runs the four checks that reload the server's data, alone and one after the other: a reload changes the
// whole server (issue #333).
val reloadCheckAlone = providers.gradleProperty("reload").isPresent
if (reloadCheckAlone && withLongCheck) {
    throw GradleException("-Preload runs one check alone, so it cannot be given together with -Plong.")
}
// -PserverTime=<job, 1 to 12> runs the server-time measurement (step 1, design of pull request #429) instead of the
// checks: it starts the server and has no judge; spikes/server_time.py judges the files. A world of its own.
val serverTimeJob: Int? = providers.gradleProperty("serverTime").orNull?.let { asked ->
    asked.toIntOrNull()?.takeIf { it in 1..12 }
        ?: throw GradleException("-PserverTime takes a job from 1 to 12, not \"$asked\".")
}
// -PserverTimeScenes (with -PserverTime=<job>) is step 2: the four scenes at 25 companions, written to
// server-time-scenes.tsv; -PserverTimeRehearsal makes it one block of each side for each scene, with no verdict.
val serverTimeScenes = providers.gradleProperty("serverTimeScenes").isPresent
val serverTimeRehearsal = providers.gradleProperty("serverTimeRehearsal").isPresent
// -PserverTimeMobs (with -PserverTime=<job>) is step 3 (issue #177, S0.5.4): 200 zombies near one companion for 5
// minutes, with the hunting rule and without it, written to server-time-mobs.tsv; with -PserverTimeRehearsal it is
// one short block of each side and no verdict. It replaces -PserverTimeScenes, it is not combined with it.
val serverTimeMobs = providers.gradleProperty("serverTimeMobs").isPresent
if ((serverTimeScenes || serverTimeRehearsal || serverTimeMobs) && serverTimeJob == null) {
    throw GradleException("-PserverTimeScenes, -PserverTimeMobs and -PserverTimeRehearsal go with -PserverTime=<job>.")
}
if (serverTimeScenes && serverTimeMobs) {
    throw GradleException("-PserverTimeMobs is step 3 and -PserverTimeScenes is step 2: one or the other.")
}
// -PsearchCost=<job, 1 to 12> runs the search-cost measurement (issue #458, docs/search-cost-design.md section 4)
// instead of the checks, as -PserverTime does: it has no judge here, spikes/search_cost.py judges the files.
// -PsearchCostCount makes it the run that counts questions to the world, not the one that takes time.
val searchCostJob: Int? = providers.gradleProperty("searchCost").orNull?.let { asked ->
    asked.toIntOrNull()?.takeIf { it in 1..12 }
        ?: throw GradleException("-PsearchCost takes a job from 1 to 12, not \"$asked\".")
}
val searchCostCount = providers.gradleProperty("searchCostCount").isPresent
if (searchCostCount && searchCostJob == null) {
    throw GradleException("-PsearchCostCount goes with -PsearchCost=<job>.")
}
if (searchCostJob != null && serverTimeJob != null) {
    throw GradleException("-PsearchCost is not combined with -PserverTime.")
}
val measuringRun = serverTimeJob != null || searchCostJob != null
// The checks filled 2 GB (TD-39 in docs/known-issues.md). The measuring runs keep it: their results were taken with it.
val serverHeap = if (measuringRun) "-Xmx2G" else "-Xmx3G"
if (serverTimeJob != null && (withLongCheck || reloadCheckAlone)) {
    throw GradleException("-PserverTime is not combined with -Plong or -Preload.")
}
if (searchCostJob != null && (withLongCheck || reloadCheckAlone)) {
    throw GradleException("-PsearchCost is not combined with -Plong or -Preload.")
}
if (measuringRun && gradle.startParameter.taskNames.any { it.endsWith("headlessChecks") }) {
    throw GradleException("-PserverTime and -PsearchCost start the run with headlessRun: they have no judge here " +
        "(spikes/server_time.py, spikes/search_cost.py).")
}
// The run's own limit (TD-31): Gradle's task timeout ends a run that passes it, the server's process with it (Gradle
// user manual, "Task timeouts"). Whole minutes; -PcheckRunLimitMinutes=<minutes> gives another.
val runLimitMinutes = 10L
val longRunLimitMinutes = 30L
val checkRunLimitMinutes: Long = providers.gradleProperty("checkRunLimitMinutes").orNull?.let { asked ->
    asked.toLongOrNull()?.takeIf { it > 0 }
        ?: throw GradleException("-PcheckRunLimitMinutes takes a whole number of minutes above 0, not \"$asked\".")
} ?: if (withLongCheck || measuringRun) longRunLimitMinutes else runLimitMinutes

// The jars of the earlier test builds, named for the spike: left beside the plugin's own they would load as a second
// plugin of another name, with the same command. Every install takes them out first, into a folder the server does not
// load, and fails with a plain message if one stays (earlier_jars.py). A task of its own, so that it runs also when the
// copy after it is up to date.
val removeEarlierJars = tasks.register<Exec>("removeEarlierJars") {
    description = "Takes the earlier test builds' jars out of the plugins folder, keeping them outside it."
    commandLine(python, file("earlier_jars.py"), serverDir.dir("plugins").asFile, serverDir.dir("earlier-plugins").asFile)
}

// Not guarded: this is how a build gets into the test server (redeploy.sh), which is not a check server.
val installPlugin = tasks.register<Copy>("installPlugin") {
    description = "Puts the plugin jar in the server folder."
    dependsOn(removeEarlierJars)
    from(tasks.jar)
    into(serverDir.dir("plugins"))
}

// Hallonia's own rule (TD-24): a full run writes only in a check server's folder, one marked as such and holding no
// played world's copy. Decided by names alone (check_server.py), before any task of the run writes in the folder.
val requireCheckServer = tasks.register<Exec>("requireCheckServer") {
    description = "Fails, saying why, unless the server folder is a check server's."
    commandLine(python, file("check_server.py"), serverDir.asFile)
}

// The same removal for a check server's installs: it depends on the guard, so that a refused folder keeps its jars also
// under --continue (a task whose dependency failed does not run). Not mustRunAfter, which would not stop it.
val removeEarlierJarsFromCheckServer = tasks.register<Exec>("removeEarlierJarsFromCheckServer") {
    description = "Takes the earlier test builds' jars out of a check server's plugins folder, after the guard."
    dependsOn(requireCheckServer)
    commandLine(python, file("earlier_jars.py"), serverDir.dir("plugins").asFile, serverDir.dir("earlier-plugins").asFile)
}

// The run's own install, which waits for the guard, so that a refused folder gets nothing, also under --continue. Under
// the file name of the owner's jar, which it replaces: two jars of one plugin in a folder would be one too many.
// At its start it says that it is the checks' build (SpikePlugin).
val installPluginForChecks = tasks.register<Copy>("installPluginForChecks") {
    description = "Puts the plugin with the checks in it in a check server's folder, for a run."
    dependsOn(requireCheckServer, removeEarlierJarsFromCheckServer)
    from(checksJar) {
        rename { pluginFileName }
    }
    into(serverDir.dir("plugins"))
}

/** The one server jar in the server folder. */
fun paperJar(): File =
    serverDir.asFile.listFiles { file -> file.name.startsWith("paper-") && file.name.endsWith(".jar") }
        ?.singleOrNull()
        ?: throw GradleException("No single paper-*.jar in ${serverDir.asFile}. Set the server folder up as the README describes.")

// The Java a server is started with: the toolchain's.
val serverJava = javaToolchains.launcherFor(java.toolchain).map { it.executablePath.asFile.absolutePath }

/**
 * The check server never uses the AI loop's default port (25580), which the test server holds. A free loopback port is
 * found now (bound on port 0, read, let go) and written as the plugin's only setting, replacing any earlier file.
 * The checks read the port from the settings the plugin started with, never from a constant.
 */
fun writeLoopPortForTheChecks() {
    val port = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
    val settings = serverDir.file("plugins/Hallonia/config.yml").asFile
    settings.parentFile.mkdirs()
    settings.writeText("ai-loop:\n  port: $port\n")
}

val startCheck = file("demo_start_check.py")

// First of all, because a start check that was killed half way left its made-up operator in the files the checks'
// server starts with. It does nothing when there is nothing to put back, and if it fails that server does not start.
val putBackAfterStartCheck = tasks.register<Exec>("putBackAfterStartCheck") {
    description = "Puts back the server's files a start check that was killed half way left changed."
    dependsOn(requireCheckServer)
    commandLine(python, startCheck, "--put-back", serverDir.asFile)
}

val headlessRun = tasks.register<Exec>("headlessRun") {
    group = "verification"
    description = "Starts the server, which runs every check at once, writes spike-results.tsv and stops."
    dependsOn(requireCheckServer, putBackAfterStartCheck, installPluginForChecks)
    timeout.set(Duration.ofMinutes(checkRunLimitMinutes))
    finalizedBy("reportRunLimit")
    workingDir = serverDir.asFile
    doFirst {
        val paper = paperJar()
        // Results left by an earlier run must not be taken for this one's if the server dies early.
        if (results.exists() && !results.delete()) {
            throw GradleException("Could not delete $results. An old result could be taken for this run's.")
        }
        if (!measuringRun) {
            // The server-time run starts no AI loop, so it needs no port.
            writeLoopPortForTheChecks()
        } else {
            for (name in listOf("server-time.tsv", "server-time-scenes.tsv", "server-time-mobs.tsv", "search-cost.tsv")) {
                val old = serverDir.file(name).asFile
                if (old.exists() && !old.delete()) {
                    throw GradleException("Could not delete $old. An old result could be taken for this run's.")
                }
            }
        }
        serverLog.get().asFile.parentFile.mkdirs()
        standardOutput = serverLog.get().asFile.outputStream()
        // The repository's tool list file, which loop_tools_list_matches_the_file compares the served list with: the
        // file itself, never the copy in the plugin jar.
        val asked = mutableListOf(serverJava.get(), serverHeap, "-Dhallonia.spike.mode=checks",
            "-Dhallonia.loopTools=" + toolList.asFile.absolutePath)
        // Paper's own option, in seconds of real time (30 by default). A check's player answers no keep-alive, and its
        // check ends at a count of ticks: on a server that is behind, 400 ticks can last longer than 30 seconds.
        asked += "-Dpaper.playerconnection.keepalive=300"
        if (withLongCheck) {
            asked += "-Dhallonia.spike.long=true"
        }
        if (reloadCheckAlone) {
            asked += "-Dhallonia.spike.reload=true"
        }
        // The reload check's pack never comes near the world the other runs start with, also if its run is killed.
        if (serverTimeJob != null) {
            asked += "-Dhallonia.spike.serverTime=$serverTimeJob"
            if (serverTimeScenes) {
                asked += "-Dhallonia.spike.serverTimeScenes=true"
            }
            if (serverTimeMobs) {
                asked += "-Dhallonia.spike.serverTimeMobs=true"
            }
            if (serverTimeRehearsal) {
                asked += "-Dhallonia.spike.serverTimeRehearsal=true"
            }
        }
        if (searchCostJob != null) {
            asked += "-Dhallonia.spike.searchCost=$searchCostJob"
            if (searchCostCount) {
                asked += "-Dhallonia.spike.searchCostCount=true"
            }
        }
        val world = if (reloadCheckAlone) "reload-check" else if (serverTimeJob != null) "server-time" else if (searchCostJob != null) "search-cost" else "world"
        commandLine(asked + listOf("-jar", paper.name, "--nogui", "--world", world))
    }
}

// Gradle fails a task its timeout ended with exactly this, and no task with it otherwise (TimeoutStep, Gradle 9.8.2).
fun endedByTheLimit(task: Task) = generateSequence(task.state.failure) { it.cause }
    .any { it.javaClass == GradleException::class.java && it.message == "Timeout has been exceeded" }

tasks.register("reportRunLimit") {
    description = "Prints one line when the check run was ended by its time limit, and nothing otherwise."
    doLast {
        if (endedByTheLimit(headlessRun.get())) {
            val limit = if (checkRunLimitMinutes == 1L) "1 minute" else "$checkRunLimitMinutes minutes"
            logger.error("The check run passed its limit of $limit and was ended, its server with it " +
                "(-PcheckRunLimitMinutes overrides the limit).")
        }
    }
}

// The demo's own start, which no check inside the server can make. It adds its two rows to the results, and the judge
// decides: if the script breaks, its rows are missing, the total is short and the run is FAILED. So that the judge
// still runs then, and records it, the script's exit status is not this build's.
val demoStartCheck = tasks.register<Exec>("demoStartCheck") {
    description = "Starts the server twice in demo mode and adds a row for each start to spike-results.tsv."
    dependsOn(headlessRun)
    isIgnoreExitValue = true
    // The reload check's run has one row; the demo's two would break its total.
    onlyIf { !reloadCheckAlone && !measuringRun }
    doFirst {
        commandLine(python, startCheck, serverJava.get(), paperJar(), results, layout.buildDirectory.get().asFile)
    }
}

// The stop and the two kills, and the option on another world: servers of their own, ended by their handle. Four rows,
// added after the demo's two; the same rule about a broken script as above.
val stopKillCheck = tasks.register<Exec>("stopKillCheck") {
    description = "Stops one server and kills two, in demo mode with the live record, and adds a row for each case."
    dependsOn(demoStartCheck)
    isIgnoreExitValue = true
    onlyIf { !reloadCheckAlone && serverTimeJob == null }
    doFirst {
        commandLine(python, file("stop_kill_check.py"), serverJava.get(), paperJar(), results,
            layout.buildDirectory.get().asFile)
    }
}

// The normal start, with the jar a server owner installs. No part of headlessChecks: it adds no row to the results, and
// the next run of the checks puts the checks' jar back in this one's place.
val installPluginForNormalStart = tasks.register<Copy>("installPluginForNormalStart") {
    description = "Puts the plugin a server owner installs in a check server's folder, for the normal start check."
    dependsOn(requireCheckServer, removeEarlierJarsFromCheckServer)
    // Asked for together with a run of the checks: only once the run and its start checks are done with their jar.
    mustRunAfter("stopKillCheck", "headlessChecks")
    from(tasks.jar)
    into(serverDir.dir("plugins"))
}

tasks.register<Exec>("normalStartCheck") {
    group = "verification"
    description = "Starts a check server with the plugin off, then with no flag, and compares."
    dependsOn(putBackAfterStartCheck, installPluginForNormalStart)
    doFirst {
        commandLine(python, file("normal_start_check.py"), serverJava.get(), paperJar(),
            layout.buildDirectory.get().asFile)
    }
}

tasks.register<Exec>("headlessChecks") {
    group = "verification"
    description = "Runs every check in a real server and fails unless the results match expected-results.tsv."
    dependsOn(stopKillCheck)
    // The build's stamp, so the judge records the run against the commit the plugin was built from (decision record 3
    // and its amendment; ../run_record.py).
    // The reload check's run is judged on its own list and is never put in the run record the deploy gate reads.
    val judge = mutableListOf<Any>(python, file("../check_results.py"), results,
        file(if (reloadCheckAlone) "expected-reload-results.tsv" else "expected-results.tsv"))
    if (reloadCheckAlone) {
        judge += "recipe_reload_refresh"
        judge += "recipe_reload_changed_recipe_replaces_the_old"
        judge += "recipe_reload_removed_recipe_is_no_longer_planned_or_offered"
        judge += "recipe_reload_removed_recipe_ends_work_begun"
    } else {
        judge += "--stamp=$buildStamp"
    }
    if (withLongCheck) {
        // Asked for by name, so that a long run in which it did not run is not taken for a pass.
        judge += "smelt_45_spruce_logs"
    }
    commandLine(judge)
}
