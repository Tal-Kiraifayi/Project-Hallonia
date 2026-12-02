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
