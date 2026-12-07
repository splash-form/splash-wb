import org.gradle.internal.extensions.core.extra

// The generic UI components of the workbenches (trees, tables, tabs, split panes, code editor,
// console, Markdown, icons), shared by the BMM workbench and the archetype workbench.
plugins {
    kotlin("jvm")
    id("convention.build-convention")
    id("kotlin-publish")

    // Compose compiler plugin: its version must be that of the Kotlin plugin (from buildSrc)
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.0"
    // Compose Multiplatform (desktop)
    id("org.jetbrains.compose") version "1.8.2"
}

val grammarToolsVersion = extra["grammarToolsVersion"]

dependencies {
    // the Compose types are part of this module's API
    api(compose.desktop.currentOs)
    api(compose.material3)
    // Markdown parser, rendered by Markdown.kt
    implementation("org.jetbrains:markdown:0.7.3")

    // LoggerConsole routes Logger output to the consoles
    api("org.splashform:grammarUtils:$grammarToolsVersion")

    testImplementation(kotlin("test"))
}
