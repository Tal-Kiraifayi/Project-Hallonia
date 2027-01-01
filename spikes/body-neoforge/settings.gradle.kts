rootProject.name = "hallonia-body-spike-neoforge"

// The shared core, the build the Paper spike includes too (docs/shared-core-story.md, section 3).
includeBuild("../../core")

pluginManagement {
    repositories {
        gradlePluginPortal()
        maven("https://maven.neoforged.net/releases") {
            content { includeGroupAndSubgroups("net.neoforged") }
        }
    }
}
