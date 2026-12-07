package org.splashform.awbGui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import org.splashform.grammarUtils.LogLevel
import org.splashform.workbenchUi.WindowPlacement
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * A window of the workbench open when it last ended: showing the library [library] (its name
 * in [AwbConfig.libraries]), placed as [placement].
 */
data class WindowConfig(val library: String, val placement: WindowPlacement)

/**
 * The config of the archetype workbench, kept over sessions in the JSON [file] (see
 * [DEFAULT_FILE]), shared with the command-line tool (`awb`): the logging level; the archetype
 * libraries that can be opened, by name, and the one opened last; the windows open when the
 * workbench last ended; and the settings of the outputs of the tools ([outputs]). The reference models are not here, but in the config file of the BMM
 * tools (`bmmwb.cfg.json`). Other contents of the file (other keys, e.g. the `reference_models`
 * of earlier versions) are kept as they are when it is saved.
 *
 * The file is read leniently (e.g. strings need not be quoted). If it cannot be read, [loadError]
 * says why, and it is not saved, so that it is not overwritten with what could be read of it. Nor
 * is it saved if changed by something else since read or saved (e.g. edited by the user): it is
 * to be read again first (see [reloadIfChanged]).
 */
class AwbConfig(file: File) {

    val file: File = file

    /** Why the file could not be read; null if it could, or if there is no file yet. */
    var loadError: String? = null
        private set

    var loggingLevel: LogLevel = LogLevel.WARN

    /** Root directories of the archetype libraries that can be opened, by name, in order. */
    var libraries: Map<String, String> by mutableStateOf(emptyMap())
        private set

    /** Name of the library of [libraries] opened last; null if none. */
    var currentLibrary: String? by mutableStateOf(null)

    /** The windows open when the workbench last ended, in order. */
    var windows: List<WindowConfig> = emptyList()

    /** The settings of the outputs of the tools (exports, reports, knowledge graph), the same for all libraries. */
    var outputs: OutputSettings by mutableStateOf(OutputSettings())

    /**
     * True to show the codes of artefacts in ADL 1.4 coding (`at0004`, `at0039`), else in their ADL 2
     * coding (`id5`, `at39`), in all the windows (see [CodeDisplay]).
     */
    var isAdl14IdCoding: Boolean by mutableStateOf(false)

    /** The modification time of the file when last read or saved; 0 if there was none. */
    private var fileTime: Long = 0

    /** Top level members of the file not known here, kept as they are. */
    private var otherMembers: Map<String, JsonElement> = emptyMap()

    /** Members of the `repository` member of the file not known here, kept as they are. */
    private var otherRepositoryMembers: Map<String, JsonElement> = emptyMap()

    init {
        load()
    }

    /** The name of the library of [libraries] whose root directory is [path]; null if none. */
    fun nameOf(path: String): String? {
        val directory = File(path).absoluteFile
        return libraries.entries.firstOrNull { it -> File(it.value).absoluteFile == directory }?.key
    }

    /** Add the library [name] at [path] to the [libraries], last. Requires [name] not to be one already. */
    fun addLibrary(name: String, path: String) {
        require(name !in libraries) { "library $name already in the config" }
        libraries = libraries + (name to path)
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

    private fun load() {
        fileTime = file.lastModified()
        if (!file.isFile)
            return
        try {
            val root = json.parseToJsonElement(file.readText()) as? JsonObject
                ?: throw SerializationException("the root is not a JSON object")
            fromJson(root)
        } catch (e: SerializationException) {
            loadError = e.message ?: e.toString()
        } catch (e: IllegalArgumentException) {
            loadError = e.message ?: e.toString()
        } catch (e: IOException) {
            loadError = e.message ?: e.toString()
        }
    }

    private fun fromJson(root: JsonObject) {
        loggingLevel = (root[LOGGING_LEVEL] as? JsonPrimitive)?.let { it -> logLevel(it.content) } ?: LogLevel.WARN
        val repository = root[REPOSITORY] as? JsonObject ?: JsonObject(emptyMap())
        libraries = (repository[LOCATIONS] as? JsonObject)
            ?.mapNotNull { (name, path) -> (path as? JsonPrimitive)?.let { it -> name to it.content } }?.toMap()
            ?: emptyMap()
        currentLibrary = (repository[CURRENT_LIBRARY_NAME] as? JsonPrimitive)?.content?.takeIf { it -> it in libraries }
        windows = (root[WINDOWS] as? JsonArray)?.mapNotNull { it -> (it as? JsonObject)?.let { window -> windowConfig(window) } } ?: emptyList()
        outputs = (root[OUTPUTS] as? JsonObject)?.let { it -> OutputSettings.fromJson(it) } ?: OutputSettings()
        isAdl14IdCoding = (root[ID_CODING] as? JsonPrimitive)?.content == ID_CODING_ADL14
        otherRepositoryMembers = repository.filterKeys { it -> it !in KNOWN_REPOSITORY_MEMBERS }
        otherMembers = root.filterKeys { it -> it !in KNOWN_MEMBERS }
    }

    /** The window of the config [window]; null if it has no library. */
    private fun windowConfig(window: JsonObject): WindowConfig? {
        fun int(key: String): Int? = (window[key] as? JsonPrimitive)?.intOrNull
        val library = (window[LIBRARY] as? JsonPrimitive)?.content ?: return null
        return WindowConfig(library, WindowPlacement(int(X), int(Y), int(WIDTH) ?: DEFAULT_WIDTH, int(HEIGHT) ?: DEFAULT_HEIGHT))
    }

    private fun toJson(window: WindowConfig): JsonObject {
        val members = linkedMapOf<String, JsonElement>(LIBRARY to JsonPrimitive(window.library))
        window.placement.x?.let { it -> members[X] = JsonPrimitive(it) }
        window.placement.y?.let { it -> members[Y] = JsonPrimitive(it) }
        members[WIDTH] = JsonPrimitive(window.placement.width)
        members[HEIGHT] = JsonPrimitive(window.placement.height)
        return JsonObject(members)
    }

    private fun toJson(): JsonObject {
        val repository = linkedMapOf<String, JsonElement>()
        repository[LOCATIONS] = JsonObject(libraries.mapValues { it -> JsonPrimitive(it.value) })
        currentLibrary?.let { it -> repository[CURRENT_LIBRARY_NAME] = JsonPrimitive(it) }
        repository.putAll(otherRepositoryMembers)
        val members = linkedMapOf<String, JsonElement>()
        members[LOGGING_LEVEL] = JsonPrimitive(loggingLevel.name.lowercase())
        members[REPOSITORY] = JsonObject(repository)
        if (windows.isNotEmpty())
            members[WINDOWS] = JsonArray(windows.map { it -> toJson(it) })
        members[OUTPUTS] = outputs.toJson()
        members[ID_CODING] = JsonPrimitive(if (isAdl14IdCoding) ID_CODING_ADL14 else ID_CODING_ADL2)
        members.putAll(otherMembers)
        return JsonObject(members)
    }

    companion object {
        /** The config file of the archetype tools: `~/.config/splash/awb.cfg.json`. */
        val DEFAULT_FILE: File = File(System.getProperty("user.home"), ".config${File.separator}splash${File.separator}awb.cfg.json")

        const val DEFAULT_WIDTH: Int = 1400
        const val DEFAULT_HEIGHT: Int = 900

        const val LOGGING_LEVEL: String = "logging-level"
        const val REPOSITORY: String = "repository"
        const val LOCATIONS: String = "locations"
        const val CURRENT_LIBRARY_NAME: String = "current_library_name"
        const val WINDOWS: String = "windows"
        const val OUTPUTS: String = "outputs"

        /** The coding in which codes are shown: [ID_CODING_ADL14] or [ID_CODING_ADL2]. */
        const val ID_CODING: String = "display_id_coding"
        const val ID_CODING_ADL14: String = "adl14"
        const val ID_CODING_ADL2: String = "adl2"

        private const val LIBRARY: String = "library"
        private const val X: String = "x"
        private const val Y: String = "y"
        private const val WIDTH: String = "width"
        private const val HEIGHT: String = "height"

        private val KNOWN_MEMBERS: Set<String> = setOf(LOGGING_LEVEL, REPOSITORY, WINDOWS, OUTPUTS, ID_CODING)

        private val KNOWN_REPOSITORY_MEMBERS: Set<String> = setOf(LOCATIONS, CURRENT_LIBRARY_NAME)

        fun logLevel(name: String): LogLevel? = LogLevel.entries.firstOrNull { it -> it.name.equals(name, ignoreCase = true) }

        @OptIn(ExperimentalSerializationApi::class)
        private val json: Json = Json {
            isLenient = true
            prettyPrint = true
            prettyPrintIndent = "  "
        }
    }
}
