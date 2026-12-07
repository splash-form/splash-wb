import org.splashform.bmmCompiler.BmmEnv
import org.splashform.bmmModel.metaModel.model.BmmPackage
import org.splashform.bmmModel.metaModel.model.BmmPackageContainer
import org.splashform.bmmWorkbench.classBadges
import org.splashform.bmmWorkbench.classStatuses
import org.splashform.bmmWorkbench.containerBadges
import org.splashform.grammarUtils.LogLevel
import org.splashform.grammarUtils.logger.CompileStatus
import org.splashform.workbenchUi.IconBadge
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The statuses of the compiler for a class ([classStatuses]), in a copy of the `openehr-bmm`
 * repository (a sibling checkout under `~/openEHR`) in which COMPOSITION has an error.
 */
class ClassStatusesTest {

    @Test
    fun statusesOfClassInError() {
        val copy = Files.createTempDirectory("bmm-validity").toFile()
        try {
            File(System.getProperty("user.home"), "openEHR/openehr-bmm/bmm").copyRecursively(File(copy, "bmm"))
            File(System.getProperty("user.home"), "openEHR/openehr-bmm/_repo.json").copyTo(File(copy, "_repo.json"))
            val file = File(copy, "bmm/foundation/org.openehr/subject_record/composition/COMPOSITION.bmml")
            // LOCATABLE.name is a DV_TEXT: an Integer does not conform to it
            file.writeText(file.readText().replace("feature_group (\"access\")\n", "feature_group (\"access\")\n\n    prop name : Integer ;\n"))
            val bmmModels = compileRepository(copy.absolutePath)

            val composition = bmmModels.values.mapNotNull { it -> it.classDefinitions["COMPOSITION"] }.first()
            val statuses = classStatuses(composition)
            println(statuses.joinToString("\n"))
            // its one error; its warnings are of names not resolved in its invariants
            val errors = statuses.filter { it -> it.level == LogLevel.ERROR }
            assertEquals(1, errors.size)
            assertTrue(errors.single().status.message.contains("name"))
            assertTrue(statuses.all { it -> it.level == LogLevel.ERROR || it.level == LogLevel.WARN })

            val section = bmmModels.values.mapNotNull { it -> it.classDefinitions["SECTION"] }.first()
            assertEquals(emptyList(), classStatuses(section))

            val badges = classBadges(listOf(composition, section))
            assertEquals(mapOf(composition.classPath to IconBadge.ERROR), badges)

            // every model and package on the way down to COMPOSITION carries its error, and
            // nothing else carries a badge
            val models = bmmModels.values.toList()
            val containers = containerBadges(models, badges)
            fun pathTo(container: BmmPackageContainer): List<BmmPackageContainer>? =
                when {
                    container is BmmPackage && container.classes.any { it -> it.classPath == composition.classPath } -> listOf(container)
                    else -> container.packages.values.firstNotNullOfOrNull { it -> pathTo(it) }?.let { it -> listOf(container) + it }
                }
            val paths = models.mapNotNull { it -> pathTo(it) }
            assertTrue(paths.isNotEmpty())
            assertEquals(paths.flatten().toSet(), containers.keys)
            assertTrue(containers.values.all { it -> it == IconBadge.ERROR })
        } finally {
            copy.deleteRecursively()
        }
    }

    /**
     * A class in error in some of the models that include it only: PARTY_PROXY (of the
     * representation package) refers to PARTY, of the demographic package, which is not in all
     * those models. Its statuses are those of all of them, whichever instance is shown.
     */
    @Test
    fun statusesOfClassInErrorInSomeModels() {
        val copy = Files.createTempDirectory("bmm-validity").toFile()
        try {
            File(System.getProperty("user.home"), "openEHR/openehr-bmm/bmm").copyRecursively(File(copy, "bmm"))
            File(System.getProperty("user.home"), "openEHR/openehr-bmm/_repo.json").copyTo(File(copy, "_repo.json"))
            val file = File(copy, "bmm/representation/org.openehr/data_structures/PARTY_PROXY.bmml")
            file.writeText(file.readText().replace("feature_group (\"access\")\n", "feature_group (\"access\")\n\n    prop party : PARTY ;\n"))
            val bmmModels = compileRepository(copy.absolutePath)

            val instances = bmmModels.values.mapNotNull { it -> it.classDefinitions["PARTY_PROXY"] }
            val partyError = { status: CompileStatus -> status.level == LogLevel.ERROR && "PARTY " in status.message }
            // the models in which it is in error, not all those that have it
            val inError = BmmEnv.bmmRepositories.values.flatMap { it -> it.items.values }
                .filter { it -> it.model.classDefinitions["PARTY_PROXY"] != null }
                .filter { it -> it.errorReporter.statusListForPath("PARTY_PROXY").any(partyError) }
                .map { it -> it.model.modelId }
            assertTrue(inError.isNotEmpty())
            assertTrue(inError.size < instances.size)
            instances.forEach { it ->
                val error = classStatuses(it).single { status -> partyError(status.status) }
                println(error)
                // reported once, with the models in which it is in error
                assertEquals(inError, error.models)
                assertTrue(error.toString().endsWith(error.modelsText) && inError.all { model -> model in error.modelsText })
            }
            assertEquals(instances.map { it -> it.classPath to IconBadge.ERROR }.toMap(), classBadges(instances))
        } finally {
            copy.deleteRecursively()
        }
    }

    /**
     * The statuses of a class are those of its own repository: another one with a class of the
     * same path (here, a copy of the repository) in error does not give it its errors.
     */
    @Test
    fun statusesOfOwnRepositoryOnly() {
        val inError = Files.createTempDirectory("bmm-validity").toFile()
        val clean = Files.createTempDirectory("bmm-validity").toFile()
        try {
            listOf(inError, clean).forEach { copy ->
                File(System.getProperty("user.home"), "openEHR/openehr-bmm/bmm").copyRecursively(File(copy, "bmm"))
                File(System.getProperty("user.home"), "openEHR/openehr-bmm/_repo.json").copyTo(File(copy, "_repo.json"))
            }
            val file = File(inError, "bmm/foundation/org.openehr/subject_record/composition/COMPOSITION.bmml")
            file.writeText(file.readText().replace("feature_group (\"access\")\n", "feature_group (\"access\")\n\n    prop name : Integer ;\n"))
            val compositionInError = compileRepository(inError.absolutePath).values.firstNotNullOf { it -> it.classDefinitions["COMPOSITION"] }
            val composition = compileRepository(clean.absolutePath).values.firstNotNullOf { it -> it.classDefinitions["COMPOSITION"] }
            assertEquals(compositionInError.classPath, composition.classPath)
            assertTrue(classStatuses(compositionInError).any { it -> it.level == LogLevel.ERROR })
            assertTrue(classStatuses(composition).none { it -> it.level == LogLevel.ERROR }, classStatuses(composition).toString())
        } finally {
            inError.deleteRecursively()
            clean.deleteRecursively()
        }
    }
}
