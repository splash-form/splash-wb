import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.splashform.archetypeLibrary.ArchetypeLibraryInterface
import org.splashform.awbGui.AwbApp
import org.splashform.awbGui.AwbConfig
import org.splashform.awbGui.LibraryAddition
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Adding an archetype library chosen by the user to the config of the workbench: only a valid
 * library not in the config already is added, and the config is saved; else the reason is given.
 */
class AwbLibraryAdditionTest {

    private lateinit var directory: File

    private lateinit var scope: CoroutineScope

    private lateinit var configFile: File

    private lateinit var app: AwbApp

    @BeforeTest
    fun createApp() {
        directory = Files.createTempDirectory("awb-add-library").toFile()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        configFile = File(directory, "awb.cfg.json")
        // no BMM config: no reference models, which adding a library does not need
        app = AwbApp(AwbConfig(configFile), File(directory, "bmmwb.cfg.json"), scope) { }
    }

    @AfterTest
    fun deleteDirectory() {
        scope.cancel()
        directory.deleteRecursively()
    }

    // ---- Added ----

    @Test
    fun aValidLibraryIsAddedByItsKeyAndSaved() {
        val root = library("lib", "My library", "acme")
        val added = assertIs<LibraryAddition.Added>(app.addLibrary(root.path))
        assertEquals("acme-My_library", added.name)
        assertEquals(mapOf("acme-My_library" to root.canonicalPath), app.config.libraries)
        assertEquals(mapOf("acme-My_library" to root.canonicalPath), AwbConfig(configFile).libraries)
    }

    // ---- Rejected ----

    @Test
    fun notADirectory() {
        assertReason("is not a directory", File(directory, "none"))
    }

    @Test
    fun noDefinitionFile() {
        val root = File(directory, "plain").also { it -> File(it, ArchetypeLibraryInterface.LEGACY_FILES_DIR).mkdirs() }
        assertReason("has no ${ArchetypeLibraryInterface.DEFINITION_FILE_NAME} file", root)
    }

    @Test
    fun noSourceDirectory() {
        val root = library("nosrc", "x", "y")
        File(root, ArchetypeLibraryInterface.LEGACY_FILES_DIR).deleteRecursively()
        assertReason("has no ${ArchetypeLibraryInterface.LEGACY_FILES_DIR} directory", root)
    }

    @Test
    fun alreadyInTheConfig() {
        val root = library("lib", "My library", "acme")
        app.addLibrary(root.path)
        assertReason("is already in the list of libraries, as acme-My_library", root)
    }

    @Test
    fun theSameKeyAsALibraryInTheConfig() {
        app.addLibrary(library("lib1", "My library", "acme").path)
        assertReason("a library with the key acme-My_library is already in the list", library("lib2", "My library", "acme"))
        assertEquals(1, app.config.libraries.size)
    }

    // ---- Implementation ----

    private fun assertReason(expected: String, root: File) {
        val rejected = assertIs<LibraryAddition.Rejected>(app.addLibrary(root.path))
        assertTrue(expected in rejected.reason, rejected.reason)
    }

    /** A library [dirName] in the test directory, with a definition file of [name] and [issuer], and an empty source directory. */
    private fun library(dirName: String, name: String, issuer: String): File {
        val root = File(directory, dirName)
        File(root, ArchetypeLibraryInterface.LEGACY_FILES_DIR).mkdirs()
        File(root, ArchetypeLibraryInterface.DEFINITION_FILE_NAME).writeText("""{"name": "$name", "issuer": "$issuer"}""")
        return root
    }
}
