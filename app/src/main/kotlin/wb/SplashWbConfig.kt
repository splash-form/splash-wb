package org.splashform.wb

import java.io.File
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import org.splashform.appUtils.JsonConfigFile
import org.splashform.awbGui.AwbConfig
import org.splashform.bmmWorkbench.WorkbenchConfig
import org.splashform.grammarUtils.config.SplashConfig
import org.splashform.workbenchUi.WindowPlacement

/**
 * The config of the SPLASH WorkBench, the config file of all the SPLASH tools (see
 * [SplashConfig], [DEFAULT_FILE]): the logging level, the [language] of the texts shown (e.g. of
 * the terminologies), the single windows ([home], `home_window`; [knowledge], the single item of
 * `knowledge`'s `windows`: whether each was open when the application last ended, and its
 * placement), and the sections of the kinds of
 * windows: [models] (the Model windows) and [libraries] (the Library windows). The command-line
 * tools read the same file.
 */
class SplashWbConfig(file: File) : JsonConfigFile(file) {

    /** The config of the Model windows. */
    val models: WorkbenchConfig = WorkbenchConfig(this)

    /** The config of the Library windows. */
    val libraries: AwbConfig = AwbConfig(this)

    /** The Home window: shown on startup unless [SingleWindowSettings.showOnStartup] is false ("Don't show again"). */
    val home: SingleWindowSettings = SingleWindowSettings(HOME_WIDTH, HOME_HEIGHT, isStartupWindow = true)

    /** The Knowledge Resources window: shown on startup if it was open when the application last ended. */
    val knowledge: SingleWindowSettings = SingleWindowSettings(KNOWLEDGE_WIDTH, KNOWLEDGE_HEIGHT, isStartupWindow = false)

    /** The language of the texts shown (e.g. of the terminologies); null for the default (`en`). */
    var language: String? = null

    override val knownMembers: Set<String> = setOf(HOME, KNOWLEDGE, SplashConfig.LANGUAGE)

    /** Members of [KNOWLEDGE] other than its windows (e.g. the directory of the knowledge repository, read by `TerminologyEnv`), kept as they are. */
    private var otherKnowledgeMembers: Map<String, JsonElement> = emptyMap()

    init {
        load()
    }

    override fun readMembers(root: JsonObject) {
        home.read(root[HOME] as? JsonObject)
        val knowledgeMember = root[KNOWLEDGE] as? JsonObject
        knowledge.read((knowledgeMember?.get(SplashConfig.WINDOWS) as? JsonArray)?.firstOrNull() as? JsonObject)
        otherKnowledgeMembers = knowledgeMember?.filterKeys { it -> it != SplashConfig.WINDOWS } ?: emptyMap()
        language = (root[SplashConfig.LANGUAGE] as? JsonPrimitive)?.content?.takeIf { it -> it.isNotBlank() }
    }

    override fun writeMembers(members: MutableMap<String, JsonElement>) {
        language?.let { it -> members[SplashConfig.LANGUAGE] = JsonPrimitive(it) }
        members[HOME] = home.toJson()
        // the other members (e.g. the repository) first, then the single Knowledge Resources window,
        // as the windows of the other kinds
        members[KNOWLEDGE] = JsonObject(otherKnowledgeMembers + (SplashConfig.WINDOWS to JsonArray(listOf(knowledge.toJson()))))
    }

    companion object {
        /** The config file of the SPLASH tools: `~/.config/splash/splash-wb.cfg.json`. */
        val DEFAULT_FILE: File = SplashConfig.DEFAULT_FILE

        const val HOME_WIDTH: Int = 760
        const val HOME_HEIGHT: Int = 560
        const val KNOWLEDGE_WIDTH: Int = 1200
        const val KNOWLEDGE_HEIGHT: Int = 800

        private const val HOME: String = SplashConfig.HOME
        private const val KNOWLEDGE: String = SplashConfig.KNOWLEDGE
    }
}

/**
 * The settings of a single window of the application, of [defaultWidth] by [defaultHeight] if not
 * given: its [placement] (null if never shown); and, for a startup window ([isStartupWindow], e.g.
 * Home), whether it is shown when the application starts ([showOnStartup], `show_on_startup`),
 * else whether it was open when the application last ended ([isOpen], `open`). In the config
 * file: `{ open | show_on_startup, x, y, width, height }`.
 */
class SingleWindowSettings(defaultWidth: Int, defaultHeight: Int, isStartupWindow: Boolean) {

    private val defaultWidth: Int = defaultWidth

    private val defaultHeight: Int = defaultHeight

    val isStartupWindow: Boolean = isStartupWindow

    var isOpen: Boolean = false

    var showOnStartup: Boolean = true

    var placement: WindowPlacement? = null

    /** Set from the member [member] of the config file (none if null). */
    fun read(member: JsonObject?) {
        fun int(key: String): Int? = (member?.get(key) as? JsonPrimitive)?.intOrNull
        isOpen = (member?.get(OPEN) as? JsonPrimitive)?.booleanOrNull ?: false
        showOnStartup = (member?.get(SHOW_ON_STARTUP) as? JsonPrimitive)?.booleanOrNull ?: true
        placement = member?.let { _ -> WindowPlacement(int(X), int(Y), int(WIDTH) ?: defaultWidth, int(HEIGHT) ?: defaultHeight) }
    }

    /** The member of the config file. */
    fun toJson(): JsonObject {
        val members = linkedMapOf<String, JsonElement>(
            if (isStartupWindow) SHOW_ON_STARTUP to JsonPrimitive(showOnStartup) else OPEN to JsonPrimitive(isOpen)
        )
        placement?.let { it ->
            it.x?.let { x -> members[X] = JsonPrimitive(x) }
            it.y?.let { y -> members[Y] = JsonPrimitive(y) }
            members[WIDTH] = JsonPrimitive(it.width)
            members[HEIGHT] = JsonPrimitive(it.height)
        }
        return JsonObject(members)
    }

    private companion object {
        const val OPEN: String = SplashConfig.Window.OPEN
        const val SHOW_ON_STARTUP: String = SplashConfig.Window.SHOW_ON_STARTUP
        const val X: String = SplashConfig.Window.X
        const val Y: String = SplashConfig.Window.Y
        const val WIDTH: String = SplashConfig.Window.WIDTH
        const val HEIGHT: String = SplashConfig.Window.HEIGHT
    }
}
