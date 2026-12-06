// Throwaway spike: a server-side NeoForge mod that runs the companion body checks headless and stops the server.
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

neoForge {
    version = providers.gradleProperty("neoforge.version").get()

    runs {
        create("server") {
            server()
            programArgument("--nogui")
        }
    }

    mods {
        create("hallonia_spike") {
            sourceSet(sourceSets.main.get())
        }
    }
}

// ---- the headless run, judged ----

val results = layout.projectDirectory.file("run/spike-results.tsv").asFile

// Results left by an earlier run must not be taken for this one's if the server dies early.
tasks.named("runServer") {
    doFirst {
        if (results.exists() && !results.delete()) {
            throw GradleException("Could not delete $results. An old result could be taken for this run's.")
        }
    }
}

tasks.register<Exec>("headlessChecks") {
    group = "verification"
    description = "Runs every check in a real server and fails unless the results match expected-results.tsv."
    dependsOn("runServer")
    commandLine("python", file("../check_results.py"), results, file("expected-results.tsv"))
}
