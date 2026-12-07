import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.publish.maven.MavenPublication
import org.jetbrains.dokka.gradle.DokkaExtension

plugins {
    // Javadoc format plugin — applies DokkaBasePlugin transitively.
    // Required for config-cache compatibility (Dokka V2 mode).
    id("org.jetbrains.dokka-javadoc")
    `maven-publish`
    `signing`
}

// ── Dokka ────────────────────────────────────────────────────────────────────

// Suppress ANTLR-generated parser/lexer packages from Javadoc output.
// configure<> is required because precompiled script plugins don't get
// the auto-generated 'dokka { }' DSL accessor.
extensions.configure<DokkaExtension> {
    dokkaSourceSets.configureEach {
        perPackageOption {
            matchingRegex.set(".*\\.generated(\\..*)?")
            suppress.set(true)
        }
    }
}

// Javadoc JAR for Maven Central — uses Dokka V2 generate task name
val javadocJar by tasks.registering(Jar::class) {
    archiveClassifier.set("javadoc")
    from(tasks.named("dokkaGeneratePublicationJavadoc"))
}

// Sources JAR for Maven Central — excludes ANTLR-generated Kotlin sources (in build/generatedSrc/)
val sourcesJar by tasks.registering(Jar::class) {
    archiveClassifier.set("sources")
    from(project.provider {
        project.extensions.getByType(JavaPluginExtension::class.java)
            .sourceSets.getByName("main").allSource.srcDirs
            .filter { !it.absolutePath.startsWith(project.layout.buildDirectory.get().asFile.absolutePath) }
    })
}

// ── Publishing ───────────────────────────────────────────────────────────────

publishing {
    publications {
        create<MavenPublication>("mavenKotlin") {
            from(components["java"])
            artifact(javadocJar)
            artifact(sourcesJar)

            pom {
                name.set(project.name)
                description.set(
                    "splash-wb — the SPLASH WorkBench (Splash-WB): the desktop modelling platform " +
                    "over the SPLASH BMM, archetype and terminology tools."
                )
                url.set("https://github.com/splash-form/splash-wb")

                licenses {
                    license {
                        name.set("GPL-3.0-only")
                        url.set("https://www.gnu.org/licenses/gpl-3.0.txt")
                    }
                }

                developers {
                    developer {
                        id.set("thomas-beale")
                        name.set("Thomas Beale")
                        email.set("thomas.beale@arssemantica.com")
                    }
                }

                scm {
                    connection.set("scm:git:git://github.com/splash-form/splash-wb.git")
                    developerConnection.set("scm:git:ssh://github.com/splash-form/splash-wb.git")
                    url.set("https://github.com/splash-form/splash-wb")
                }
            }
        }
    }

    repositories {
        // Publishes to a local staging tree ready for Central Portal upload:
        //   ./gradlew publishAllPublicationsToStagingDeployRepository
        // Then zip build/staging-deploy/ and upload at https://central.sonatype.com/publishing
        maven {
            name = "stagingDeploy"
            url = uri(rootProject.layout.buildDirectory.dir("staging-deploy"))
        }
    }
}

// ── Signing ───────────────────────────────────────────────────────────────────
//
// Set in ~/.gradle/gradle.properties (never commit these):
//   signingKey=<ASCII-armored private key, with literal \n between lines>
//   signingPassword=<passphrase>
//
// Export the armored key:  gpg --armor --export-secret-keys <KEY_ID>
//
// Signing is skipped automatically when signingKey is absent (e.g. local dev).

val signingKey = providers.gradleProperty("signingKey")
val signingPassword = providers.gradleProperty("signingPassword")

signing {
    useInMemoryPgpKeys(signingKey.orNull, signingPassword.orNull)
    sign(publishing.publications)
}

// Skip Sign tasks when no key is configured. Using `enabled` (a plain Boolean)
// rather than `onlyIf { }` (a closure) avoids the config-cache "script object
// reference" serialization error.
tasks.withType<Sign>().configureEach {
    enabled = signingKey.isPresent
}
