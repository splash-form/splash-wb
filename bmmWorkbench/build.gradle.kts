import org.gradle.internal.extensions.core.extra

// The Model windows of the SPLASH WorkBench (the BMM workbench): BMM repositories, each in a
// window of its own, and the publishing jobs; a library of the app.
plugins {
    kotlin("jvm")
    id("convention.build-convention")

    // Compose compiler plugin: its version must be that of the Kotlin plugin (from buildSrc)
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.0"
    // Compose Multiplatform (desktop)
    id("org.jetbrains.compose") version "1.8.2"
}

val bmmToolsVersion = extra["bmmToolsVersion"]
val grammarToolsVersion = extra["grammarToolsVersion"]

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    // the generic UI components (trees, tables, tabs, console, Markdown, ...)
    implementation(project(":workbenchUi"))
    // the application elements shared by the windows
    implementation(project(":appUtils"))
    // the BMM icons and the closure tree of a class
    implementation(project(":bmmUi"))
    implementation(project(":terminologyUi"))

    implementation("org.splashform:bmmParser:$bmmToolsVersion")
    implementation("org.splashform:bmmModel:$bmmToolsVersion")
    // the publishers run as jobs of the Publish window
    implementation("org.splashform:bmmPublish:$bmmToolsVersion")
    implementation("org.splashform:grammarUtils:$grammarToolsVersion")

    testImplementation(kotlin("test"))
}
