package org.splashform.appUtils

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import org.splashform.grammarUtils.LogLevel
import org.splashform.grammarUtils.config.SplashConfig
import org.splashform.workbenchUi.WindowPlacement

/**
 * A config kept over sessions in the JSON [file]: the logging level ([LOGGING_LEVEL]), the
 * members of a subclass ([readMembers], [writeMembers], [knownMembers]), and those of its
 * [ConfigSection]s (e.g. the settings of each kind of window, all in one file). Other members of
 * the file are kept as they are when it is saved, and the members keep their order in the file.
 *
 * The file is read leniently (e.g. strings need not be quoted). If it cannot be read, [loadError]
 * says why, and it is not saved, so that it is not overwritten with what could be read of it. Nor
 * is it saved if changed by something else since read or saved (e.g. edited by the user): it is
 * to be read again first (see [reloadIfChanged]).
 *
 * A subclass calls [load] at the end of its initialisation (once its own properties are set up).
 */
abstract class JsonConfigFile(file: File) {

    val file: File = file

    /** Why the file could not be read; null if it could, or if there is no file yet. */
    var loadError: String? = null
        private set

    var loggingLevel: LogLevel = LogLevel.WARN

    /** The modification time of the file when last read or saved; 0 if there was none. */
    private var fileTime: Long = 0

    /** Top level members of the file not known here, kept as they are. */
    private var otherMembers: Map<String, JsonElement> = emptyMap()

    /** The root of the file when last read; null if none was. */
    private var lastRoot: JsonObject? = null

    /** The sections of the config (see [ConfigSection]). */
    private val sections: MutableList<ConfigSection> = mutableListOf()

    /** The number of times the file has been read, or tried (e.g. for a [ConfigSection] to know it was read again). */
    var loadCount: Int = 0
        private set

    /** The top level members read and written by the subclass (besides [LOGGING_LEVEL]); none by default. */
    protected open val knownMembers: Set<String> = emptySet()

    /** Set the config from the members of [root], the file read; nothing by default. */
    protected open fun readMembers(root: JsonObject) {}

    /** Add the members of the config to [members] (after [LOGGING_LEVEL]); none by default. */
    protected open fun writeMembers(members: MutableMap<String, JsonElement>) {}

    /** Add [section] to the config, setting it from the file read, if it was. */
    internal fun attach(section: ConfigSection) {
        sections.add(section)
        lastRoot?.let { it -> section.readMembers(it) }
    }

    // ---- File ----

    /**
     * Write the config to [file] (replacing it as a whole, so that a failure leaves it as it
     * was), creating its directory if need be. Returns why it could not be written; null if it
     * was.
     */
    fun save(): String? {
        loadError?.let { it -> return "the config file ${file.path} could not be read ($it), so it is not overwritten" }
        if (isChanged)
            return "the config file ${file.path} was changed by something else since read, so it is not overwritten"
        return try {
            file.absoluteFile.parentFile?.mkdirs()
            val temporary = File(file.absoluteFile.parentFile, "${file.name}.tmp")
            temporary.writeText(json.encodeToString(JsonElement.serializer(), toJson()) + "\n")
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            fileTime = file.lastModified()
            null
        } catch (e: IOException) {
            e.message ?: e.toString()
        }
    }

    /** True if the file was changed (or created, or deleted) by something else since read or saved. */
    val isChanged: Boolean
        get() = file.lastModified() != fileTime

    /**
     * Read the file again if [isChanged]; true if so. If it cannot be read now, [loadError] says
     * why, and the config is left as it was.
     */
    fun reloadIfChanged(): Boolean {
        if (!isChanged)
            return false
        loadError = null
        load()
        return true
    }

    /** Read the file, if there is one; if it cannot be read, [loadError] says why. */
    protected fun load() {
        fileTime = file.lastModified()
        // counted when tried, read or not (a section then sees the reading, and its loadError)
        loadCount++
        if (!file.isFile)
            return
        try {
            // the keys of earlier versions of the file renamed (see SplashConfig.upgraded)
            val root = (json.parseToJsonElement(file.readText()) as? JsonObject)?.let { it -> SplashConfig.upgraded(it) }
                ?: throw SerializationException("the root is not a JSON object")
            loggingLevel = (root[LOGGING_LEVEL] as? JsonPrimitive)?.let { it -> logLevel(it.content) } ?: LogLevel.WARN
            readMembers(root)
            sections.forEach { it -> it.readMembers(root) }
            val known = knownMembers + sections.flatMap { it -> it.knownMembers }
            otherMembers = root.filterKeys { it -> it != LOGGING_LEVEL && it !in known }
            lastRoot = root
        } catch (e: SerializationException) {
            loadError = e.message ?: e.toString()
        } catch (e: IllegalArgumentException) {
            loadError = e.message ?: e.toString()
        } catch (e: IOException) {
            loadError = e.message ?: e.toString()
        }
    }

    /** The file to write: its members in their order when read, then those new. */
    private fun toJson(): JsonObject {
        val written = linkedMapOf<String, JsonElement>()
        written[LOGGING_LEVEL] = JsonPrimitive(loggingLevel.name.lowercase())
        writeMembers(written)
        sections.forEach { it -> it.writeMembers(written) }
        val members = linkedMapOf<String, JsonElement>()
        (listOf(LOGGING_LEVEL) + (lastRoot?.keys ?: emptySet()) + written.keys + otherMembers.keys).distinct().forEach { key ->
            (written[key] ?: otherMembers[key])?.let { it -> members[key] = it }
        }
        return JsonObject(members)
    }

    companion object {
        const val LOGGING_LEVEL: String = SplashConfig.LOGGING_LEVEL

        /** The directory of the config files of the SPLASH tools: `~/.config/splash`. */
        val CONFIG_DIR: File = SplashConfig.CONFIG_DIR

        /** The log level named [name] (ignoring case); null if none. */
        fun logLevel(name: String): LogLevel? = LogLevel.entries.firstOrNull { it -> it.name.equals(name, ignoreCase = true) }

        @OptIn(ExperimentalSerializationApi::class)
        private val json: Json = Json {
            isLenient = true
            prettyPrint = true
            prettyPrintIndent = "  "
        }
    }
}

/** A config file with no members of its own, only those of its sections (e.g. for a section on its own, in tests). */
class PlainConfigFile(file: File) : JsonConfigFile(file) {
    init {
        load()
    }
}

// ---- Sections ----

/**
 * A section of the config [configFile]: some of its members ([knownMembers], [readMembers],
 * [writeMembers]), e.g. the settings of a kind of window. Saving it, or reading it again, saves
 * or reads the whole file. A subclass calls [attach] at the end of its initialisation (once its
 * own properties are set up), which sets it from the file, if read.
 */
abstract class ConfigSection(configFile: JsonConfigFile) {

    val configFile: JsonConfigFile = configFile

    /** The top level members of the file read and written by this section. */
    abstract val knownMembers: Set<String>

    /** Set the section from the members of [root], the file read. */
    abstract fun readMembers(root: JsonObject)

    /** Add the members of the section to [members]. */
    abstract fun writeMembers(members: MutableMap<String, JsonElement>)

    /** The number of reads of the file this section has seen (see [reloadIfChanged]). */
    private var seenLoads: Int = 0

    val file: File
        get() = configFile.file

    val loadError: String?
        get() = configFile.loadError

    val isChanged: Boolean
        get() = configFile.isChanged

    /** Save the whole file (see [JsonConfigFile.save]). */
    fun save(): String? = configFile.save()

    /**
     * Read the file again if changed by something else (see [JsonConfigFile.reloadIfChanged]);
     * true if it was read again since this section last asked (e.g. by another section).
     */
    fun reloadIfChanged(): Boolean {
        configFile.reloadIfChanged()
        val isRead = configFile.loadCount != seenLoads
        seenLoads = configFile.loadCount
        return isRead
    }

    /** Add the section to its file, setting it from the file read, if it was. */
    protected fun attach() {
        configFile.attach(this)
        seenLoads = configFile.loadCount
    }

    /** The object member [name] of [root]; empty if none. */
    protected fun objectMember(root: JsonObject, name: String): JsonObject = root[name] as? JsonObject ?: JsonObject(emptyMap())
}

// ---- Windows ----

/**
 * A window open when an application last ended: showing the resource [resource] (e.g. the name of
 * a library, the tag of a reference model), placed as [placement].
 */
data class WindowConfig(val resource: String, val placement: WindowPlacement)

/**
 * The windows of the `windows` member [array] of a config file, the resource of each its member
 * [resourceKey] (those without one left out), sized [defaultWidth] by [defaultHeight] if not
 * given.
 */
fun windowConfigs(array: JsonElement?, resourceKey: String, defaultWidth: Int, defaultHeight: Int): List<WindowConfig> =
    (array as? JsonArray)?.mapNotNull { element ->
        val window = element as? JsonObject
        fun int(key: String): Int? = (window?.get(key) as? JsonPrimitive)?.intOrNull
        (window?.get(resourceKey) as? JsonPrimitive)?.content?.let { it ->
            WindowConfig(it, WindowPlacement(int(WINDOW_X), int(WINDOW_Y), int(WINDOW_WIDTH) ?: defaultWidth, int(WINDOW_HEIGHT) ?: defaultHeight))
        }
    } ?: emptyList()

/** The `windows` member of a config file for [windows], the resource of each as the member [resourceKey]. */
fun windowConfigsJson(windows: List<WindowConfig>, resourceKey: String): JsonArray =
    JsonArray(windows.map { window ->
        val members = linkedMapOf<String, JsonElement>(resourceKey to JsonPrimitive(window.resource))
        window.placement.x?.let { it -> members[WINDOW_X] = JsonPrimitive(it) }
        window.placement.y?.let { it -> members[WINDOW_Y] = JsonPrimitive(it) }
        members[WINDOW_WIDTH] = JsonPrimitive(window.placement.width)
        members[WINDOW_HEIGHT] = JsonPrimitive(window.placement.height)
        JsonObject(members)
    })

private const val WINDOW_X: String = SplashConfig.Window.X
private const val WINDOW_Y: String = SplashConfig.Window.Y
private const val WINDOW_WIDTH: String = SplashConfig.Window.WIDTH
private const val WINDOW_HEIGHT: String = SplashConfig.Window.HEIGHT
