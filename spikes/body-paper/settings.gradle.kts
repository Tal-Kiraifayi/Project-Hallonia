rootProject.name = "hallonia-body-spike-paper"

// The rules that need no game. Built first and alone, so a game class in there fails the build.
// Its folder is core/ at the repository's top level, outside this build's own folder.
include("core")
project(":core").projectDir = file("../../core")
