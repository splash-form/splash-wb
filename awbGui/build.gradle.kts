import org.gradle.internal.extensions.core.extra

// The Library windows of the SPLASH WorkBench (the archetype workbench): archetype libraries,
// each in a window of its own; a library of the app. The command-line tool is the `awb` module of
// amm-tools.
plugins {
    kotlin("jvm")
    id("convention.build-convention")

    // Compose compiler plugin: its version must be that of the Kotlin plugin (from buildSrc)
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.0"
    // Compose Multiplatform (desktop)
    id("org.jetbrains.compose") version "1.8.2"
}

val ammToolsVersion = extra["ammToolsVersion"]
val bmmToolsVersion = extra["bmmToolsVersion"]
val grammarToolsVersion = extra["grammarToolsVersion"]
val kotlinSerializationJsonVersion = extra["kotlinSerializationJsonVersion"]

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    // the generic UI components of the workbenches
    implementation(project(":workbenchUi"))
    // the application elements shared by the windows
    implementation(project(":appUtils"))
    // the BMM icons and closure trees, for the RM over the definition of archetypes
    implementation(project(":bmmUi"))
    // terminologyUi: the views of the terminologies and units, shared with the BMM workbench
    implementation(project(":terminologyUi"))

    // the archetype tools (amm-tools)
    implementation("org.splashform:ammUtils:$ammToolsVersion")
    implementation("org.splashform:ammModel:$ammToolsVersion")
    implementation("org.splashform:ammParser:$ammToolsVersion")
    implementation("org.splashform:adl14Converter:$ammToolsVersion")
    implementation("org.splashform:terminology:$bmmToolsVersion")
    implementation("org.splashform:bmmModel:$bmmToolsVersion")
    implementation("org.splashform:bmmParser:$bmmToolsVersion")
    implementation("org.splashform:grammarUtils:$grammarToolsVersion")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:$kotlinSerializationJsonVersion")

    testImplementation(kotlin("test"))
}
