// The shared core: a build of its own, which both platform builds include (docs/shared-core-story.md, section 3).
// No wrapper here: it is built with the Gradle of the build that includes it. Alone, its tasks are run through the
// Paper build, for example "./gradlew :core:test" in spikes/body-paper.
rootProject.name = "core"
