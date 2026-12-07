plugins {
    // The Kotlin DSL plugin provides a convenient way to develop convention plugins.
    // Convention plugins are located in `src/main/kotlin`, with the file extension `.gradle.kts`,
    // and are applied in the project's `build.gradle.kts` files as required.
    `kotlin-dsl`
}

repositories {
    gradlePluginPortal()
    mavenCentral()
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation("org.jetbrains.kotlin.jvm:org.jetbrains.kotlin.jvm.gradle.plugin:2.2.0")

    // Add a dependency on the Kotlin Gradle plugin, so that convention plugins can apply it.
    implementation(libs.kotlinGradlePlugin)
    testImplementation(libs.kotlinGradlePlugin)

    // Required so kotlin-publish convention plugin can apply and configure Dokka
    implementation(libs.dokkaGradlePlugin)

    // Required so BuildConvention can apply org.jetbrains.kotlin.plugin.serialization
    implementation("org.jetbrains.kotlin.plugin.serialization:org.jetbrains.kotlin.plugin.serialization.gradle.plugin:2.1.20")
}

gradlePlugin {
    plugins {
        register("build-convention") {
            id = "convention.build-convention"
            implementationClass = "buildsrc.convention.BuildConvention"
        }
    }
}

