package org.splashform.awbGui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.splashform.appUtils.ConfigSection
import org.splashform.appUtils.JsonConfigFile
import org.splashform.appUtils.PlainConfigFile
import org.splashform.appUtils.WindowConfig
import org.splashform.appUtils.windowConfigs
import org.splashform.appUtils.windowConfigsJson
import org.splashform.grammarUtils.config.SplashConfig
import java.io.File

/**
 * The config of the Library windows (the archetype workbench): a section of the config file of
 * the SPLASH tools ([configFile], see [SplashConfig]), shared with the command-line tool (`awb`):
 * the archetype libraries that can be opened, by name, and the one opened last ([LIBRARIES]); how
 * codes are shown ([ID_CODING]); and, in [LIBRARY_WINDOWS], the windows open when the application
 * last ended and the settings of the outputs of the tools ([outputs]). The reference models are
 * the file's `reference_models`. Other contents (other members of [LIBRARIES] and
 * [LIBRARY_WINDOWS]) are kept as they are when the file is saved.
 */
class AwbConfig(configFile: JsonConfigFile) : ConfigSection(configFile) {

    /** The config of the Library windows on its own, in [file] (e.g. for tests). */
    constructor(file: File) : this(PlainConfigFile(file))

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

    override val knownMembers: Set<String> = setOf(LIBRARIES, ID_CODING, LIBRARY_WINDOWS)

    /** Members of [LIBRARIES] not known here, kept as they are. */
    private var otherLibrariesMembers: Map<String, JsonElement> = emptyMap()

    /** Members of [LIBRARY_WINDOWS] not known here, kept as they are. */
    private var otherWindowsMembers: Map<String, JsonElement> = emptyMap()

    init {
        attach()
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

    /** Remove the library [name] from the [libraries] (and as the [currentLibrary], if it is); its directory is not changed. */
    fun removeLibrary(name: String) {
        libraries = libraries - name
        if (currentLibrary == name)
            currentLibrary = null
    }

    // ---- File ----

    override fun readMembers(root: JsonObject) {
        val librariesMember = objectMember(root, LIBRARIES)
        libraries = (librariesMember[LOCATIONS] as? JsonObject)
            ?.mapNotNull { (name, path) -> (path as? JsonPrimitive)?.let { it -> name to it.content } }?.toMap()
            ?: emptyMap()
        currentLibrary = (librariesMember[CURRENT_LIBRARY_NAME] as? JsonPrimitive)?.content?.takeIf { it -> it in libraries }
        otherLibrariesMembers = librariesMember.filterKeys { it -> it != LOCATIONS && it != CURRENT_LIBRARY_NAME }
        val windowsMember = objectMember(root, LIBRARY_WINDOWS)
        windows = windowConfigs(windowsMember[WINDOWS], LIBRARY, DEFAULT_WIDTH, DEFAULT_HEIGHT)
        outputs = (windowsMember[OUTPUTS] as? JsonObject)?.let { it -> OutputSettings.fromJson(it) } ?: OutputSettings()
        otherWindowsMembers = windowsMember.filterKeys { it -> it != WINDOWS && it != OUTPUTS }
        isAdl14IdCoding = (root[ID_CODING] as? JsonPrimitive)?.content == ID_CODING_ADL14
    }

    override fun writeMembers(members: MutableMap<String, JsonElement>) {
        val librariesMember = linkedMapOf<String, JsonElement>()
        librariesMember[LOCATIONS] = JsonObject(libraries.mapValues { it -> JsonPrimitive(it.value) })
        currentLibrary?.let { it -> librariesMember[CURRENT_LIBRARY_NAME] = JsonPrimitive(it) }
        librariesMember.putAll(otherLibrariesMembers)
        members[LIBRARIES] = JsonObject(librariesMember)
        members[ID_CODING] = JsonPrimitive(if (isAdl14IdCoding) ID_CODING_ADL14 else ID_CODING_ADL2)
        val windowsMember = linkedMapOf<String, JsonElement>()
        if (windows.isNotEmpty())
            windowsMember[WINDOWS] = windowConfigsJson(windows, LIBRARY)
        windowsMember[OUTPUTS] = outputs.toJson()
        windowsMember.putAll(otherWindowsMembers)
        members[LIBRARY_WINDOWS] = JsonObject(windowsMember)
    }

    companion object {
        const val DEFAULT_WIDTH: Int = 1400
        const val DEFAULT_HEIGHT: Int = 900

        const val LIBRARIES: String = SplashConfig.LIBRARIES
        const val LOCATIONS: String = SplashConfig.LOCATIONS
        const val CURRENT_LIBRARY_NAME: String = SplashConfig.CURRENT_LIBRARY_NAME
        const val LIBRARY_WINDOWS: String = SplashConfig.LIBRARY_WINDOWS
        const val WINDOWS: String = SplashConfig.WINDOWS
        const val OUTPUTS: String = SplashConfig.OUTPUTS

        /** The coding in which codes are shown: [ID_CODING_ADL14] or [ID_CODING_ADL2]. */
        const val ID_CODING: String = SplashConfig.ID_CODING
        const val ID_CODING_ADL14: String = "adl14"
        const val ID_CODING_ADL2: String = "adl2"

        private const val LIBRARY: String = SplashConfig.Window.LIBRARY
    }
}
