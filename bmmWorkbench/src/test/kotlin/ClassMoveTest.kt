import org.splashform.bmmCompiler.BmmEnv
import org.splashform.bmmModel.metaModel.model.BmmModel
import org.splashform.bmmWorkbench.ClassMoveCheck
import org.splashform.bmmWorkbench.ClassMovePlan
import org.splashform.bmmWorkbench.ComponentRef
import org.splashform.bmmWorkbench.classStatuses
import org.splashform.bmmWorkbench.importedComponents
import org.splashform.bmmWorkbench.planClassMove
import org.splashform.bmmWorkbench.withImports
import org.splashform.grammarUtils.LogLevel
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The move of a class to another package ([planClassMove], [ClassMovePlan.apply]), in copies of
 * the `openehr-bmm` repository (a sibling checkout under `~/openEHR`).
 */
class ClassMoveTest {

    private val openEhr = ComponentRef("org.openehr", "representation")
    private val foundation = ComponentRef("org.openehr", "foundation")

    @Test
    fun importsAddedAfterTheLastImportOrTheHeader() {
        val withImport = "+---\n| header\n+---\n\nimport org.openehr:representation ;\n\nclass X\nend"
        assertEquals(
            "+---\n| header\n+---\n\nimport org.openehr:representation ;\nimport org.openehr:foundation;\n\nclass X\nend",
            withImports(withImport, listOf(foundation))
        )
        assertEquals(setOf(openEhr), importedComponents(withImport))
        val withoutImport = "+---\n| header\n+---\n\nclass X\nend"
        assertEquals("+---\n| header\n+---\n\nimport org.openehr:foundation;\n\nclass X\nend", withImports(withoutImport, listOf(foundation)))
        assertEquals("import org.openehr:foundation;\n\nclass X\nend", withImports("class X\nend", listOf(foundation)))
    }

    @Test
    fun moveWithClientsUpdated() {
        withCopy { copy ->
            val bmmModels = compile(copy)
            val partyRef = bmmModels.values.firstNotNullOf { it -> it.classDefinitions["PARTY_REF"] }
            val plan = assertIs<ClassMoveCheck.Possible>(planClassMove(repository(copy), partyRef, demographic(copy))).plan
            println("imports: ${plan.addedImports}\nclients: ${plan.clientFiles.joinToString { it -> it.name }}\nwarnings: ${plan.warnings}")
            // its client in representation (see [prepareMoveTest]) refers to it, and does not import foundation
            assertTrue(plan.clientFiles.any { it -> it.name == "$MOVE_TEST_CLIENT.bmml" })
            assertTrue(plan.clientEdits.all { it -> it.component == foundation })

            assertEquals(emptyList(), plan.apply(updateClients = true))
            assertFalse(plan.source.exists())
            assertTrue(plan.target.isFile)
            plan.clientFiles.forEach { it -> assertTrue(foundation in importedComponents(it.readText()), it.path) }

            // compiled again: in the new package, without errors of PARTY, and found by its client
            // in every model having it (in those including the client by an import of its
            // component, through the import added to it)
            val models = compile(copy)
            val moved = models.values.mapNotNull { it -> it.classDefinitions["PARTY_REF"] }
            assertTrue(moved.isNotEmpty())
            moved.forEach { it -> assertEquals(plan.target.canonicalPath, File(it.sourceDescriptor.filePath).canonicalPath) }
            val clients = models.values.mapNotNull { it -> it.classDefinitions[MOVE_TEST_CLIENT] }
            val errors = (moved + clients).flatMap { it -> classStatuses(it) }.filter { it -> it.level == LogLevel.ERROR }
            println(errors.joinToString("\n"))
            assertEquals(emptyList(), errors)
        }
    }

    @Test
    fun moveWithClientsNotUpdatedFailsInTheClients() {
        withCopy { copy ->
            val bmmModels = compile(copy)
            val partyRef = bmmModels.values.firstNotNullOf { it -> it.classDefinitions["PARTY_REF"] }
            val plan = assertIs<ClassMoveCheck.Possible>(planClassMove(repository(copy), partyRef, demographic(copy))).plan
            assertEquals(emptyList(), plan.apply(updateClients = false))

            val models = compile(copy)
            val clientErrors = models.values.mapNotNull { it -> it.classDefinitions[MOVE_TEST_CLIENT] }
                .flatMap { it -> classStatuses(it) }.filter { it -> it.level == LogLevel.ERROR && "PARTY_REF" in it.status.message }
            println(clientErrors.joinToString("\n"))
            assertTrue(clientErrors.isNotEmpty())
        }
    }

    @Test
    fun moveRefused() {
        withCopy { copy ->
            val bmmModels = compile(copy)
            val partyRef = bmmModels.values.firstNotNullOf { it -> it.classDefinitions["PARTY_REF"] }
            val repository = repository(copy)
            // where it is already
            assertIs<ClassMoveCheck.Refused>(planClassMove(repository, partyRef, File(partyRef.sourceDescriptor.filePath).parentFile))
            // not a package
            assertIs<ClassMoveCheck.Refused>(planClassMove(repository, partyRef, File(copy, "bmm/foundation")))
            // a file of its name in the package
            File(demographic(copy), "Party_Ref.bmml").writeText("")
            val refused = assertIs<ClassMoveCheck.Refused>(planClassMove(repository, partyRef, demographic(copy)))
            println(refused.reason)
        }
    }

    private fun demographic(copy: File): File = File(copy, "bmm/foundation/org.openehr/demographic")

    private fun repository(copy: File) = BmmEnv.bmmRepositories.values.first { it -> it.absSrcRepoDir.canonicalFile == copy.canonicalFile }

    private fun compile(copy: File): Map<String, BmmModel> {
        val repository = BmmEnv.bmmRepositories.values.firstOrNull { it -> it.absSrcRepoDir.canonicalFile == copy.canonicalFile }
        return when (repository) {
            null -> compileRepository(copy.absolutePath)
            else -> {
                repository.clear()
                repository.bmmCompiler.loadRepository()
                repository.bmmModels
            }
        }
    }

    private fun withCopy(test: (File) -> Unit) {
        val copy = Files.createTempDirectory("bmm-move").toFile()
        try {
            File(System.getProperty("user.home"), "openEHR/openehr-bmm/bmm").copyRecursively(File(copy, "bmm"))
            File(System.getProperty("user.home"), "openEHR/openehr-bmm/_repo.json").copyTo(File(copy, "_repo.json"))
            prepareMoveTest(copy)
            test(copy)
        } finally {
            copy.deleteRecursively()
        }
    }
}
