import org.gradle.internal.extensions.core.extra

// The BMM views shared by the BMM workbench and the archetype workbench: the icons of BMM elements, and the closure of a class under its
// properties as a tree.
plugins {
    kotlin("jvm")
    id("convention.build-convention")
    id("kotlin-publish")

    // Compose compiler plugin: its version must be that of the Kotlin plugin (from buildSrc)
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.0"
    // Compose Multiplatform (desktop)
    id("org.jetbrains.compose") version "1.8.2"
}

val bmmToolsVersion = extra["bmmToolsVersion"]

dependencies {
    api(project(":workbenchUi"))
    api("org.splashform:bmmModel:$bmmToolsVersion")

    testImplementation(kotlin("test"))
}
