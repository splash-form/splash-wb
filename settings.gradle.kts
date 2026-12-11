// splash-wb: the SPLASH WorkBench (Splash-WB), the desktop app of the SPLASH tools, and its UI
// modules. The back-end (parsers, models, compilers, converters, publishers) lives in the sibling
// repos, pulled in as Gradle composite builds and referenced by coordinate
// ("org.splashform:<module>:<version>"), substituted with the real projects at source level.

pluginManagement {
    repositories {
        gradlePluginPortal()
        // Hydraulic's repository, for the Conveyor plugin (packaging: conveyor.conf)
        maven("https://maven.hq.hydraulic.software")
    }
}

dependencyResolutionManagement {
    @Suppress("UnstableApiUsage")
    repositories {
        mavenLocal()
        mavenCentral()
        // Compose Multiplatform's AndroidX dependencies
        google()
    }
}

plugins {
    // Use the Foojay Toolchains plugin to automatically download JDKs required by subprojects.
    id("org.gradle.toolchains.foojay-resolver-convention") version "0.8.0"
}

rootProject.name = "splash-wb"

includeBuild("../grammar-tools")
includeBuild("../bmm-tools")
includeBuild("../amm-tools")

// the UI components of the workbenches (trees, tables, tabs, console, code editor, Markdown, ...)
include(":workbenchUi")
// the application elements shared by the windows (config files, window frames, tool windows, ...)
include(":appUtils")
// the BMM views (icons, class closure trees)
include(":bmmUi")
// the views of the terminology and units repositories
include(":terminologyUi")
// the BMM workbench (models)
include(":bmmWorkbench")
// the archetype workbench (archetype libraries)
include(":awbGui")
// the SPLASH WorkBench application
include(":app")
