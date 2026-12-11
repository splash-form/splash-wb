import org.gradle.internal.extensions.core.extra
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// The SPLASH WorkBench (Splash-WB): the one desktop application of the SPLASH tools, with its
// kinds of windows (Model: bmmWorkbench, Library: awbGui), the Home and Knowledge Resources
// (terminologyUi) windows, and the shared menus.
plugins {
    kotlin("jvm")
    id("convention.build-convention")

    // Compose compiler plugin: its version must be that of the Kotlin plugin (from buildSrc)
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.0"
    // Compose Multiplatform (desktop)
    id("org.jetbrains.compose") version "1.8.2"
    // Hydraulic Conveyor: generates generated.conveyor.conf, included by conveyor.conf (packaging)
    id("dev.hydraulic.conveyor") version "2.0"
}

val bmmToolsVersion = extra["bmmToolsVersion"]
val grammarToolsVersion = extra["grammarToolsVersion"]

dependencies {
    implementation(compose.desktop.currentOs)
    // the Compose runtimes of the platforms packaged by Conveyor (it ignores currentOs)
    linuxAmd64(compose.desktop.linux_x64)
    macAmd64(compose.desktop.macos_x64)
    macAarch64(compose.desktop.macos_arm64)
    windowsAmd64(compose.desktop.windows_x64)
    implementation(compose.material3)
    implementation(project(":workbenchUi"))
    implementation(project(":appUtils"))
    implementation(project(":bmmWorkbench"))
    implementation(project(":awbGui"))
    implementation(project(":terminologyUi"))

    implementation("org.splashform:bmmParser:$bmmToolsVersion")
    implementation("org.splashform:bmmModel:$bmmToolsVersion")
    implementation("org.splashform:grammarUtils:$grammarToolsVersion")

    testImplementation(kotlin("test"))
}

compose.desktop {
    application {
        // SplashWorkBench.kt declares `@file:JvmName("SplashWorkBench")`
        mainClass = "org.splashform.wb.SplashWorkBench"

        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.Dmg, TargetFormat.Msi)
            packageName = "splash-wb"
            packageVersion = "1.0.0"
            description = "SPLASH WorkBench"
            vendor = "Ars Semantica"
            linux {
                // the SPLASH logo (splash-media images-src/logo/splash-logo4.png), squared on its own background
                iconFile.set(rootProject.file("appUtils/src/main/resources/icons/app/splash-logo.png"))
            }
        }
    }
}

// Skiko (Compose's graphics) has an Android and a desktop (AWT) variant, which the configurations
// resolved by Conveyor's plugin (per platform, some detached: they ask for no `ui`) cannot choose
// between. Its Android variant is given a capability of its own, so that only the desktop one
// provides Skiko itself (JetBrains compose-jb issue 1404).
abstract class SkikoDesktopOnly : ComponentMetadataRule {
    override fun execute(context: ComponentMetadataContext) {
        val id = context.details.id
        context.details.withVariant(ANDROID_VARIANT) {
            withCapabilities {
                removeCapability(id.group, id.name)
                addCapability(id.group, "${id.name}-android", id.version)
            }
        }
    }

    companion object {
        const val ANDROID_VARIANT: String = "androidRuntimeElements-published"
    }
}

dependencies.components.withModule<SkikoDesktopOnly>("org.jetbrains.skiko:skiko")
