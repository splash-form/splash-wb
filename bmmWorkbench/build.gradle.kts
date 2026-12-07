import org.gradle.internal.extensions.core.extra
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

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

compose.desktop {
    application {
        // BmmWorkbench.kt declares `@file:JvmName("BmmWorkbench")`
        mainClass = "org.splashform.bmmWorkbench.BmmWorkbench"

        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.Dmg, TargetFormat.Msi)
            packageName = "bmm-workbench"
            packageVersion = "1.0.0"
            linux {
                // the SPLASH logo (splash-media images-src/logo/splash-logo4.png), squared on its own background
                iconFile.set(rootProject.file("appUtils/src/main/resources/icons/app/splash-logo.png"))
            }
        }
    }
}
