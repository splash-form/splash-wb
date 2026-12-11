import org.splashform.archetypeCompiler.ExportOutput
import org.splashform.archetypeGraph.KgSourceForm
import org.splashform.archetypeReporting.ReportOutput
import org.splashform.awbGui.AwbConfig
import org.splashform.awbGui.ExportCoding
import org.splashform.awbGui.OutputSettings
import org.splashform.appUtils.WindowConfig
import org.splashform.workbenchUi.WindowPlacement
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The config of the Library windows (the archetype workbench), a section of the config file of the SPLASH tools, shared with the command-line tool. */
class AwbConfigTest {

    private lateinit var directory: File

    @BeforeTest
    fun createDirectory() {
        directory = Files.createTempDirectory("awb-config").toFile()
    }

    @AfterTest
    fun deleteDirectory() {
        directory.deleteRecursively()
    }

    @Test
    fun theOutputSettingsHaveTheirDefaultsAndAreSaved() {
        val file = File(directory, "splash-wb.cfg.json")
        val config = AwbConfig(file)
        assertEquals(OutputSettings(), config.outputs)
        assertEquals(setOf(ExportOutput.ADL2_DIFF, ExportOutput.ADL2_OPT, ExportOutput.ADL2_OPT_RM, ExportOutput.JSON_DIFF,
            ExportOutput.JSON_FLAT, ExportOutput.JSON_OPT_RM), config.outputs.exports)
        assertEquals(ReportOutput.entries.toSet(), config.outputs.reports)
        assertTrue(config.outputs.isSimpleKg && !config.outputs.isIkm)

        val changed = OutputSettings(setOf(ExportOutput.JSON_OPT), ExportCoding.ADL2, setOf(ReportOutput.VALUE_SETS), isSimpleKg = false,
            isIkm = true, kgForm = KgSourceForm.FLAT, ikmLanguages = "en, sv", isIkmOptDefinitions = true)
        config.outputs = changed
        assertNull(config.save())
        assertEquals(changed, AwbConfig(file).outputs)
        assertTrue("\"json_opt\"" in file.readText(), file.readText())
    }

    @Test
    fun theIdCodingShownIsSaved() {
        val file = File(directory, "splash-wb.cfg.json")
        val config = AwbConfig(file)
        // ADL 2 by default
        assertTrue(!config.isAdl14IdCoding)
        config.isAdl14IdCoding = true
        assertNull(config.save())
        assertTrue(AwbConfig(file).isAdl14IdCoding)
        assertTrue("\"display_id_coding\": \"adl14\"" in file.readText(), file.readText())
    }

    @Test
    fun outputSettingsNotValidHaveTheirDefaults() {
        val file = File(directory, "splash-wb.cfg.json")
        file.writeText("""{ "archetype_library_settings": { "generation_settings": { "exports": ["json_flat", "gone"], "export_coding": "klingon", "kg_ikm": true } } }""")
        val outputs = AwbConfig(file).outputs
        assertEquals(setOf(ExportOutput.JSON_FLAT), outputs.exports)
        assertEquals(ExportCoding.ORIGINAL, outputs.exportCoding)
        assertEquals(ReportOutput.defaults, outputs.reports)
        assertTrue(outputs.isIkm)
    }

    @Test
    fun theLibrariesAndWindowsAreReadAndSavedKeepingTheRest() {
        val file = File(directory, "splash-wb.cfg.json")
        file.writeText(
            """
            {
              "reference_models": { "openehr": "/rm/openehr" },
              "archetype_libraries": {
                "locations": { "ref": "/libraries/ref", "ckm": "/libraries/ckm" },
                "current_library_name": "ckm",
                "other": 1
              },
              "archetype_library_settings": { "kept": true },
              "archetype_tools": { "general": { "namespaces": { "oe": "org.openehr" } } }
            }
            """.trimIndent()
        )
        val config = AwbConfig(file)
        assertNull(config.loadError)
        assertEquals(mapOf("ref" to "/libraries/ref", "ckm" to "/libraries/ckm"), config.libraries)
        assertEquals("ckm", config.currentLibrary)
        assertEquals("ref", config.nameOf("/libraries/ref/"))

        config.windows = listOf(WindowConfig("ref", WindowPlacement(10, 20, 800, 600)), WindowConfig("ckm", WindowPlacement(null, null, 900, 700)))
        assertNull(config.save())

        val saved = AwbConfig(file)
        assertEquals(config.libraries, saved.libraries)
        assertEquals(config.windows, saved.windows)
        val text = file.readText()
        // the members not known are kept
        assertTrue("reference_models" in text && "namespaces" in text && "\"other\"" in text && "\"kept\"" in text, text)
    }

    @Test
    fun aForgottenLibraryIsRemovedFromTheFileTheRestKept() {
        val file = File(directory, "splash-wb.cfg.json")
        file.writeText(
            """
            {
              "archetype_libraries": {
                "locations": { "ref": "/libraries/ref", "ckm": "/libraries/ckm" },
                "current_library_name": "ckm",
                "other": 1
              }
            }
            """.trimIndent()
        )
        val config = AwbConfig(file)
        config.removeLibrary("ref")
        // another library current stays so
        assertEquals("ckm", config.currentLibrary)
        config.removeLibrary("ckm")
        assertEquals(emptyMap(), config.libraries)
        assertNull(config.currentLibrary)
        assertNull(config.save())

        val saved = AwbConfig(file)
        assertEquals(emptyMap(), saved.libraries)
        assertNull(saved.currentLibrary)
        assertTrue("\"other\"" in file.readText(), file.readText())
    }

    @Test
    fun aFileChangedSinceReadIsNotOverwritten() {
        val file = File(directory, "splash-wb.cfg.json")
        file.writeText("{ \"archetype_libraries\": { \"locations\": {} } }")
        val config = AwbConfig(file)
        file.writeText("{ \"archetype_libraries\": { \"locations\": { \"a\": \"/a\" } } }")
        file.setLastModified(file.lastModified() + 2000)
        assertNotNull(config.save())
        assertTrue(config.reloadIfChanged())
        assertEquals(mapOf("a" to "/a"), config.libraries)
    }

    @Test
    fun aFileNotReadIsNotOverwritten() {
        val file = File(directory, "splash-wb.cfg.json")
        file.writeText("{ \"repository\": ")
        val config = AwbConfig(file)
        assertNotNull(config.loadError)
        assertNotNull(config.save())
        assertEquals("{ \"repository\": ", file.readText())
    }
}
