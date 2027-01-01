rootProject.name = "hallonia-body-spike-paper"

// The rules that need no game: a build of its own in core/ at the repository's top level, compiled with nothing on
// its classpath, so a game class in there fails the build. This build and the NeoForge one both include it.
includeBuild("../../core")
