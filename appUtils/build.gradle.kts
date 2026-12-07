import org.gradle.internal.extensions.core.extra

// The application elements shared by the windows of the SPLASH WorkBench, not specific to a kind
// of window (models, libraries, knowledge resources): the config files, the window frames, the
// tool windows, the platform helpers, the common dialogs. On workbenchUi, which stays purely
// UI components.
plugins {
    kotlin("jvm")
    id("convention.build-convention")

    // Compose compiler plugin: its version must be that of the Kotlin plugin (from buildSrc)
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.0"
    // Compose Multiplatform (desktop)
    id("org.jetbrains.compose") version "1.8.2"
}

val grammarToolsVersion = extra["grammarToolsVersion"]
val kotlinSerializationJsonVersion = extra["kotlinSerializationJsonVersion"]

dependencies {
    api(project(":workbenchUi"))
    api("org.splashform:grammarUtils:$grammarToolsVersion")
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:$kotlinSerializationJsonVersion")

    testImplementation(kotlin("test"))
}
