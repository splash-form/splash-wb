import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.splashform.appUtils.JsonConfigFile
import org.splashform.appUtils.WindowConfig
import org.splashform.appUtils.windowConfigs
import org.splashform.appUtils.windowConfigsJson
import org.splashform.grammarUtils.LogLevel
import org.splashform.workbenchUi.WindowPlacement

/** Checks the reading and saving of config files ([JsonConfigFile]), and of their windows. */
class JsonConfigFileTest {

    /** A config with one member of its own, `name`, and its windows, by `thing`. */
    private class TestConfig(file: File) : JsonConfigFile(file) {

        var name: String? = null

        var windows: List<WindowConfig> = emptyList()

        override val knownMembers: Set<String> = setOf("name", "windows")

        init {
            load()
        }

        override fun readMembers(root: JsonObject) {
            name = (root["name"] as? JsonPrimitive)?.content
            windows = windowConfigs(root["windows"], "thing", 800, 600)
        }

        override fun writeMembers(members: MutableMap<String, JsonElement>) {
            name?.let { it -> members["name"] = JsonPrimitive(it) }
            members["windows"] = windowConfigsJson(windows, "thing")
        }
    }

    private val dir: File = createTempDirectory("json-config").toFile()

    @Test
    fun theMembersAreReadAndSavedKeepingTheRest() {
        val file = File(dir, "a.cfg.json").apply {
            writeText("""{ "logging-level": "debug", "name": first, "other": { "x": 1 }, "windows": [ { "thing": "t1", "x": 5, "y": 6 }, { "x": 1 } ] }""")
        }
        val config = TestConfig(file)
        assertNull(config.loadError)
        assertEquals(LogLevel.DEBUG, config.loggingLevel)
        assertEquals("first", config.name)
        // the window without a resource left out; the size by default
        assertEquals(listOf(WindowConfig("t1", WindowPlacement(5, 6, 800, 600))), config.windows)
        config.name = "second"
        config.windows = config.windows + WindowConfig("t2", WindowPlacement(null, null, 100, 200))
        assertNull(config.save())
        val again = TestConfig(file)
        assertEquals("second", again.name)
        assertEquals(config.windows, again.windows)
        assertTrue(file.readText().contains("\"other\""), file.readText())
        // the logging level under its name now (see SplashConfig.upgraded), where it was
        assertTrue(file.readText().trimStart().startsWith("{\n  \"global_logging_level\": \"debug\""), file.readText())
    }

    @Test
    fun aFileChangedOrNotReadIsNotOverwritten() {
        val file = File(dir, "b.cfg.json").apply { writeText("""{ "name": "one" }""") }
        val config = TestConfig(file)
        file.writeText("""{ "name": "two" }""")
        file.setLastModified(file.lastModified() + 2000)
        assertNotNull(config.save())
        assertTrue(config.reloadIfChanged())
        assertEquals("two", config.name)
        assertNull(config.save())

        val broken = File(dir, "c.cfg.json").apply { writeText("[ 1, 2") }
        val unread = TestConfig(broken)
        assertNotNull(unread.loadError)
        assertNotNull(unread.save())
        assertEquals("[ 1, 2", broken.readText())
    }
}
