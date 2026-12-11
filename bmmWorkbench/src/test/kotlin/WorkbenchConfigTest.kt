import org.splashform.bmmCompiler.BmmEnv
import java.io.File
import java.nio.file.Files
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.splashform.bmmWorkbench.JobId
import org.splashform.bmmWorkbench.JobParameter
import org.splashform.bmmWorkbench.PublisherKind
import org.splashform.bmmWorkbench.WorkbenchConfig
import org.splashform.bmmWorkbench.runPublishJob
import org.splashform.grammarUtils.LogLevel
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The config file of the workbench ([WorkbenchConfig]), and the publishing jobs it holds. */
class WorkbenchConfigTest {

    private lateinit var directory: File

    private lateinit var file: File

    @BeforeTest
    fun createDirectory() {
        directory = Files.createTempDirectory("bmmwb-cfg").toFile()
        file = File(directory, "splash/splash-wb.cfg.json")
    }

    @AfterTest
    fun deleteDirectory() {
        directory.deleteRecursively()
    }

    @Test
    fun readsTheFile() {
        file.parentFile.mkdirs()
        // strings need not be quoted; the sources are tags of the reference models
        file.writeText(
            """
            {
              "global_logging_level": "trace",
              "reference_models": { "splash": "/a/splash-bmm", "openehr": "/a/openehr-bmm" },
              "current_reference_model": "openehr",
              "reference_model_settings": {
                "publishing_profiles": {
                  "antora_publisher": {
                    "splash-doc": { "source": splash, "output": "/a/doc", "bmml-gen": true, "compiler-reporting-level": warn },
                    "openehr-doc": { "source": "openehr", "output": "/a/oe-doc", "nav-gen": true }
                  },
                  "ikm_publisher": {
                    "karolinska": { "source": "openehr", "output": "/a/owl", "compiler-reporting-level": error }
                  }
                }
              }
            }
            """.trimIndent()
        )
        val config = WorkbenchConfig(file)
        assertNull(config.loadError)
        assertEquals(LogLevel.TRACE, config.configFile.loggingLevel)
        assertEquals(listOf("splash", "openehr"), config.referenceModels.keys.toList())
        assertEquals("/a/openehr-bmm", config.currentReferenceModelPath)
        assertEquals(listOf("splash-doc", "openehr-doc"), config.jobs[PublisherKind.ANTORA]?.keys?.toList())

        val openehrDoc = assertNotNull(config.jobSettings(JobId(PublisherKind.ANTORA, "openehr-doc")))
        assertEquals("openehr", JobParameter.SOURCE.stringIn(openehrDoc))
        assertEquals("splash", JobParameter.SOURCE.stringIn(assertNotNull(config.jobSettings(JobId(PublisherKind.ANTORA, "splash-doc")))))
        assertEquals("/a/oe-doc", JobParameter.OUTPUT.stringIn(openehrDoc))
        assertTrue(JobParameter.NAV_GEN.booleanIn(openehrDoc))
        assertFalse(JobParameter.BMML_GEN.booleanIn(openehrDoc))

        val karolinska = assertNotNull(config.jobSettings(JobId(PublisherKind.IKM, "karolinska")))
        assertEquals("error", JobParameter.COMPILER_REPORTING_LEVEL.stringIn(karolinska))
    }

    @Test
    fun aForgottenReferenceModelIsRemovedFromTheFileItsJobsKept() {
        file.parentFile.mkdirs()
        file.writeText(
            """
            {
              "reference_models": { "splash": "/a/splash-bmm", "openehr": "/a/openehr-bmm" },
              "current_reference_model": "openehr",
              "reference_model_settings": {
                "publishing_profiles": { "antora_publisher": { "openehr-doc": { "source": "openehr", "output": "/a/oe-doc" } } }
              }
            }
            """.trimIndent()
        )
        val config = WorkbenchConfig(file)
        config.removeReferenceModel("openehr")
        assertEquals(mapOf("splash" to "/a/splash-bmm"), config.referenceModels)
        assertNull(config.currentReferenceModel)
        assertNull(config.save())

        val saved = WorkbenchConfig(file)
        assertEquals(mapOf("splash" to "/a/splash-bmm"), saved.referenceModels)
        assertNull(saved.currentReferenceModel)
        assertNotNull(saved.jobSettings(JobId(PublisherKind.ANTORA, "openehr-doc")))
        // the directory is not touched, and another model current stays so
        config.useReferenceModel("/a/splash-bmm")
        config.removeReferenceModel("absent")
        assertEquals("splash", config.currentReferenceModel)
    }

    @Test
    fun savesWhatItReadsAndKeepsTheRest() {
        file.parentFile.mkdirs()
        file.writeText(
            """
            {
              "reference_models": { "splash": "/a/splash-bmm" },
              "current_reference_model": "splash",
              "window": { "width": 1200 },
              "reference_model_settings": {
                "publishing_profiles": {
                  "antora_publisher": { "doc": { "source": "splash", "output": "/a/doc", "colour": "blue" } },
                  "other_publisher": { "x": { "y": 1 } }
                },
                "kept": true
              }
            }
            """.trimIndent()
        )
        val config = WorkbenchConfig(file)
        config.putJob(JobId(PublisherKind.IKM, "owl"), PublisherKind.IKM.newSettings("splash"))
        assertNull(config.save())

        val saved = Json.parseToJsonElement(file.readText()).jsonObject
        assertEquals(JsonPrimitive(1200), saved["window"]?.jsonObject?.get("width"))
        assertEquals(JsonPrimitive(true), saved["reference_model_settings"]?.jsonObject?.get("kept"))
        val profiles = assertNotNull(saved["reference_model_settings"]?.jsonObject?.get("publishing_profiles")?.jsonObject)
        assertTrue("other_publisher" in profiles)
        assertEquals(JsonPrimitive("blue"), profiles["antora_publisher"]?.jsonObject?.get("doc")?.jsonObject?.get("colour"))

        val again = WorkbenchConfig(file)
        assertEquals(config.referenceModels, again.referenceModels)
        assertEquals("splash", again.currentReferenceModel)
        assertEquals(config.jobs, again.jobs)
    }

    @Test
    fun startsEmptyWithoutAFile() {
        val config = WorkbenchConfig(file)
        assertNull(config.loadError)
        assertTrue(config.referenceModels.isEmpty())
        assertNull(config.currentReferenceModel)

        config.useReferenceModel("/a/openehr-bmm")
        assertNull(config.save())
        assertEquals(mapOf("openehr-bmm" to "/a/openehr-bmm"), WorkbenchConfig(file).referenceModels)
    }

    @Test
    fun usingAReferenceModelAddsItIfNew() {
        val config = WorkbenchConfig(file)
        config.useReferenceModel("/a/bmm")
        config.useReferenceModel("/b/bmm")
        assertEquals(mapOf("bmm" to "/a/bmm", "bmm-2" to "/b/bmm"), config.referenceModels)
        assertEquals("bmm-2", config.currentReferenceModel)

        config.useReferenceModel("/a/bmm")
        assertEquals(2, config.referenceModels.size)
        assertEquals("bmm", config.currentReferenceModel)
    }

    @Test
    fun aFileNotReadIsNotOverwritten() {
        file.parentFile.mkdirs()
        val text = "{ \"reference_models\": { \"splash\": : \"/a\" } }"
        file.writeText(text)
        val config = WorkbenchConfig(file)
        assertNotNull(config.loadError)
        config.useReferenceModel("/b/bmm")
        assertNotNull(config.save())
        assertEquals(text, file.readText())
    }

    @Test
    fun removingAJob() {
        val config = WorkbenchConfig(file)
        val job = JobId(PublisherKind.ANTORA, "doc")
        config.putJob(job, PublisherKind.ANTORA.newSettings("/a/bmm"))
        assertEquals("/a/bmm", JobParameter.SOURCE.stringIn(assertNotNull(config.jobSettings(job))))
        config.removeJob(job)
        assertNull(config.jobSettings(job))
        assertNull(config.save())
        val profiles = Json.parseToJsonElement(file.readText()).jsonObject["reference_model_settings"]?.jsonObject?.get("publishing_profiles")?.jsonObject
        assertEquals(JsonObject(emptyMap()), profiles?.get("antora_publisher"))
    }

    @Test
    fun aFileChangedElsewhereIsReadAgainNotOverwritten() {
        val config = WorkbenchConfig(file)
        config.useReferenceModel("/a/bmm")
        assertNull(config.save())
        assertFalse(config.reloadIfChanged())

        // edited by the user
        file.writeText("{ \"reference_models\": { \"x\": \"/x/bmm\" }, \"current_reference_model\": \"x\" }")
        file.setLastModified(file.lastModified() + 2000)
        assertTrue(config.isChanged)
        config.useReferenceModel("/b/bmm")
        assertNotNull(config.save())
        assertTrue("/x/bmm" in file.readText())

        assertTrue(config.reloadIfChanged())
        assertEquals(mapOf("x" to "/x/bmm"), config.referenceModels)
        assertEquals("x", config.currentReferenceModel)
        assertNull(config.save())
    }

    @Test
    fun aFileEditedBadlyLeavesTheConfigAsItWas() {
        val config = WorkbenchConfig(file)
        config.useReferenceModel("/a/bmm")
        assertNull(config.save())
        file.writeText("{ \"reference_models\": ")
        file.setLastModified(file.lastModified() + 2000)
        assertTrue(config.reloadIfChanged())
        assertNotNull(config.loadError)
        assertEquals(mapOf("bmm" to "/a/bmm"), config.referenceModels)
        assertNotNull(config.save())
    }

    // ---- Jobs ----

    @Test
    fun aJobWhoseSourceIsNotAReferenceModelFails() {
        val output = JobParameter.OUTPUT.key to JsonPrimitive(File(directory, "out").path)
        val none = File(directory, "none").path
        // a directory, not a tag
        assertFalse(runPublishJob(PublisherKind.IKM, PublisherKind.IKM.newSettings(none) + output, mapOf("none" to none)))
        // a tag, but not of a repository registered
        assertFalse(runPublishJob(PublisherKind.IKM, PublisherKind.IKM.newSettings("none") + output, mapOf("none" to none)))
    }

    @Test
    fun anIkmJobPublishes() {
        val source = File(System.getProperty("user.home"), "openEHR/openehr-bmm")
        assertNotNull(BmmEnv.registerRepository("openehr", source.path))
        val output = File(directory, "owl")
        val settings = PublisherKind.IKM.newSettings("openehr") +
            (JobParameter.OUTPUT.key to JsonPrimitive(output.path)) +
            (JobParameter.COMPILER_REPORTING_LEVEL.key to JsonPrimitive("error"))
        assertTrue(runPublishJob(PublisherKind.IKM, settings, mapOf("openehr" to source.path)))
        assertTrue(output.listFiles().orEmpty().any { it -> it.name.startsWith("ikm-") }, output.listFiles().orEmpty().joinToString())
    }

    @Test
    fun aRepositoryWithoutARepoFileIsNotPublished() {
        // a copy of the openEHR BMM repository without its _repo.json
        val source = File(directory, "openehr-no-repo-file")
        File(System.getProperty("user.home"), "openEHR/openehr-bmm/bmm").copyRecursively(File(source, "bmm"))
        assertNotNull(BmmEnv.registerRepository("openehr-no-repo-file", source.path))
        val output = File(directory, "owl-none")
        val settings = PublisherKind.IKM.newSettings("openehr-no-repo-file") + (JobParameter.OUTPUT.key to JsonPrimitive(output.path))
        assertFalse(runPublishJob(PublisherKind.IKM, settings, mapOf("openehr-no-repo-file" to source.path)))
        assertTrue(output.listFiles().orEmpty().isEmpty(), output.listFiles().orEmpty().joinToString())
    }
}
