package org.splashform.awbGui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.splashform.appUtils.JsonConfigFile
import org.splashform.appUtils.WindowConfig
import org.splashform.appUtils.windowConfigs
import org.splashform.appUtils.windowConfigsJson
import java.io.File

/**
 * The config of the archetype workbench, kept over sessions in the JSON [file] (see
 * [DEFAULT_FILE]), shared with the command-line tool (`awb`): the logging level; the archetype
 * libraries that can be opened, by name, and the one opened last; the windows open when the
 * workbench last ended; and the settings of the outputs of the tools ([outputs]). The reference models are not here, but in the config file of the BMM
 * tools (`bmmwb.cfg.json`). Other contents of the file (other keys, e.g. the `reference_models`
 * of earlier versions) are kept as they are when it is saved (see [JsonConfigFile]).
 */
class AwbConfig(file: File) : JsonConfigFile(file) {

    /** Root directories of the archetype libraries that can be opened, by name, in order. */
    var libraries: Map<String, String> by mutableStateOf(emptyMap())
        private set

    /** Name of the library of [libraries] opened last; null if none. */
    var currentLibrary: String? by mutableStateOf(null)

    /** The windows open when the workbench last ended (each by the name of its library), in order. */
    var windows: List<WindowConfig> = emptyList()

    /** The settings of the outputs of the tools (exports, reports, knowledge graph), the same for all libraries. */
    var outputs: OutputSettings by mutableStateOf(OutputSettings())

    /**
     * True to show the codes of artefacts in ADL 1.4 coding (`at0004`, `at0039`), else in their ADL 2
     * coding (`id5`, `at39`), in all the windows (see [CodeDisplay]).
     */
    var isAdl14IdCoding: Boolean by mutableStateOf(false)

    override val knownMembers: Set<String> = setOf(REPOSITORY, WINDOWS, OUTPUTS, ID_CODING)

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

    override fun readMembers(root: JsonObject) {
        val repository = root[REPOSITORY] as? JsonObject ?: JsonObject(emptyMap())
        libraries = (repository[LOCATIONS] as? JsonObject)
            ?.mapNotNull { (name, path) -> (path as? JsonPrimitive)?.let { it -> name to it.content } }?.toMap()
            ?: emptyMap()
        currentLibrary = (repository[CURRENT_LIBRARY_NAME] as? JsonPrimitive)?.content?.takeIf { it -> it in libraries }
        windows = windowConfigs(root[WINDOWS], LIBRARY, DEFAULT_WIDTH, DEFAULT_HEIGHT)
        outputs = (root[OUTPUTS] as? JsonObject)?.let { it -> OutputSettings.fromJson(it) } ?: OutputSettings()
        isAdl14IdCoding = (root[ID_CODING] as? JsonPrimitive)?.content == ID_CODING_ADL14
        otherRepositoryMembers = repository.filterKeys { it -> it !in KNOWN_REPOSITORY_MEMBERS }
    }

    override fun writeMembers(members: MutableMap<String, JsonElement>) {
        val repository = linkedMapOf<String, JsonElement>()
        repository[LOCATIONS] = JsonObject(libraries.mapValues { it -> JsonPrimitive(it.value) })
        currentLibrary?.let { it -> repository[CURRENT_LIBRARY_NAME] = JsonPrimitive(it) }
        repository.putAll(otherRepositoryMembers)
        members[REPOSITORY] = JsonObject(repository)
        if (windows.isNotEmpty())
            members[WINDOWS] = windowConfigsJson(windows, LIBRARY)
        members[OUTPUTS] = outputs.toJson()
        members[ID_CODING] = JsonPrimitive(if (isAdl14IdCoding) ID_CODING_ADL14 else ID_CODING_ADL2)
    }

    companion object {
        /** The config file of the archetype tools: `~/.config/splash/awb.cfg.json`. */
        val DEFAULT_FILE: File = File(JsonConfigFile.CONFIG_DIR, "awb.cfg.json")

        const val DEFAULT_WIDTH: Int = 1400
        const val DEFAULT_HEIGHT: Int = 900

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

        private val KNOWN_REPOSITORY_MEMBERS: Set<String> = setOf(LOCATIONS, CURRENT_LIBRARY_NAME)
    }
}
