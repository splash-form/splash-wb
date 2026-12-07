package org.splashform.awbGui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.splashform.adl2Common.ArchetypeEnv
import org.splashform.archetypeLibrary.ArchetypeLibraries
import org.splashform.archetypeLibrary.ArchetypeLibraryDefinition
import org.splashform.archetypeLibrary.ArchetypeLibraryInterface
import org.splashform.grammarUtils.Logger
import org.splashform.workbenchUi.PlacedWindow
import org.splashform.workbenchUi.WindowPlacement

/**
 * The archetype workbench application: its [config], and its [windows], each showing an
 * archetype library (not the same one as another window). The reference models are those of the
 * BMM config file [bmmConfigFile], loaded once at the start (see [awaitReferenceModels]). The
 * archetype compiler (and the libraries of the [ArchetypeEnv]) are used by one window at a time
 * (see [useCompiler]). Work that outlives the windows starting it is done in [scope]; the
 * application ends by [onExit].
 */
class AwbApp(config: AwbConfig, bmmConfigFile: File, scope: CoroutineScope, onExit: () -> Unit) {

    val config: AwbConfig = config

    val bmmConfigFile: File = bmmConfigFile

    val scope: CoroutineScope = scope

    private val onExit: () -> Unit = onExit

    /** The windows open, in the order opened. */
    val windows: MutableList<AwbWindow> = mutableStateListOf()

    /** True once the reference models are loaded (whether all could be or not). */
    var referenceModelsLoaded: Boolean by mutableStateOf(false)
        private set

    private val compilerLock: Mutex = Mutex()

    /** The loading of the reference models, started at once; its problems go to the log. */
    private val referenceModels: Deferred<Unit> = scope.async(Dispatchers.IO) {
        compilerLock.withLock {
            ArchetypeEnv.loadReferenceModels(bmmConfigFile).forEach { it -> Logger.warn { it } }
        }
        referenceModelsLoaded = true
    }

    /** Wait until the reference models are loaded. */
    suspend fun awaitReferenceModels() {
        referenceModels.await()
    }

    // ---- Windows ----

    /**
     * Open the windows to show at first: those open when the application last ended (see
     * [AwbConfig.windows]), and one on the library [initialLibrary] (a name of the config, or the
     * root directory of one) if given and not shown by one of those; if none, one on the
     * current library of the config, if any, else on none.
     */
    fun openInitialWindows(initialLibrary: String?) {
        val saved = config.windows.filter { it -> it.library in config.libraries }.distinctBy { it -> it.library }
        saved.forEach { it -> openWindow(it.library, it.placement) }
        val initialName = initialLibrary?.let { it -> if (it in config.libraries) it else config.nameOf(it) }
        if (initialLibrary != null && initialName == null)
            Logger.warn { "No archetype library $initialLibrary in the config file ${config.file.path}" }
        when {
            initialName != null && saved.none { it -> it.library == initialName } -> openWindow(initialName)
            windows.isEmpty() -> openWindow(config.currentLibrary)
        }
    }

    /**
     * Show the library [name] (of the config) in a window: in the window already showing it, if
     * any, brought to the front; else in a new one, placed and sized as [placement] if not null,
     * else where the platform puts new windows. If [name] is null, open a window showing none.
     */
    fun openWindow(name: String?, placement: WindowPlacement? = null) {
        val showing = name?.let { it -> windowShowing(it) }
        when (showing) {
            null -> windows.add(AwbWindow(LibraryState(this), placement, name))
            else -> showing.toFront()
        }
    }

    /** Close [window]; if the last one, end the application. */
    fun closeWindow(window: AwbWindow) {
        when {
            windows.size <= 1 -> exit()
            else -> {
                window.state.close()
                windows.remove(window)
                saveWindows()
            }
        }
    }

    /** End the application, keeping the windows open in the [config], to be opened again next time. */
    fun exit() {
        saveWindows()
        windows.forEach { it -> it.state.close() }
        onExit()
    }

    /** The window showing the library [name], other than [except]; null if none. */
    fun windowShowing(name: String, except: LibraryState? = null): AwbWindow? =
        windows.firstOrNull { it -> it.state !== except && it.libraryName == name }

    /** Keep the windows showing a library in the [config], their places and sizes, and save it. */
    fun saveWindows() {
        config.windows = windows.mapNotNull { it -> it.config() }
        saveConfig()
    }

    // ---- Compiler ----

    /** Do [action] with the archetype compiler and libraries, once no other window is using them. */
    suspend fun <T> useCompiler(action: suspend () -> T): T =
        compilerLock.withLock { action() }

    // ---- Config ----

    /**
     * Read the config file again if changed by something else (e.g. edited by the user); true
     * if so. If it cannot be read now, say why in the log.
     */
    fun reloadConfigIfChanged(): Boolean {
        if (!config.reloadIfChanged())
            return false
        config.loadError?.let { it -> Logger.error { "Cannot read the config file ${config.file.path}: $it" } }
        return true
    }

    /** Show codes in ADL 1.4 coding if [isAdl14] (else ADL 2), in all the windows, saved in the config. */
    fun setAdl14IdCoding(isAdl14: Boolean) {
        reloadConfigIfChanged()
        config.isAdl14IdCoding = isAdl14
        saveConfig()
    }

    /**
     * Keep [outputs] as the settings of the outputs of the tools in the [config], and save it,
     * after reading it again if changed by something else (keeping [outputs]).
     */
    fun saveOutputs(outputs: OutputSettings) {
        reloadConfigIfChanged()
        config.outputs = outputs
        saveConfig()
    }

    // ---- Libraries ----

    /**
     * Add the archetype library at [path] to the libraries of the [config], named by its key
     * (`issuer-name`, from its definition file), and save the config (after reading it again if
     * changed by something else); if it cannot be saved now, it is on exit. The library must be
     * a valid new one ([ArchetypeLibraries.validCandidateLibrary]) not in the config already;
     * if not, the result says why.
     */
    fun addLibrary(path: String): LibraryAddition {
        reloadConfigIfChanged()
        val canonicalPath = File(path).canonicalPath
        val isCandidate = runCatching { ArchetypeEnv.libraries.validCandidateLibrary(canonicalPath) }.getOrDefault(false)
        val rejection = when {
            !isCandidate -> whyNotCandidate(canonicalPath)
            else -> {
                val name = ArchetypeLibraryDefinition.readFrom(ArchetypeLibraryInterface.definitionFile(canonicalPath)).key
                when {
                    config.nameOf(canonicalPath) != null -> "$canonicalPath is already in the list of libraries, as ${config.nameOf(canonicalPath)}"
                    name in config.libraries -> "a library with the key $name is already in the list, at ${config.libraries[name]}"
                    else -> {
                        config.addLibrary(name, canonicalPath)
                        saveConfig()
                        return LibraryAddition.Added(name)
                    }
                }
            }
        }
        return LibraryAddition.Rejected(rejection)
    }

    /** Why [path] is not a library that can be added ([ArchetypeLibraries.validCandidateLibrary] being false). */
    private fun whyNotCandidate(path: String): String {
        val definitionFile = ArchetypeLibraryInterface.definitionFile(path)
        val definition = runCatching { ArchetypeLibraryDefinition.readFrom(definitionFile) }
        return when {
            !File(path).isDirectory -> "$path is not a directory"
            !definitionFile.isFile ->
                "$path has no ${ArchetypeLibraryInterface.DEFINITION_FILE_NAME} file, so is not the root directory of an archetype library"
            !ArchetypeLibraryInterface.libraryLegacyDir(path).isDirectory ->
                "$path has no ${ArchetypeLibraryInterface.LEGACY_FILES_DIR} directory (of the archetype sources), so is not an archetype library"
            definition.isFailure ->
                "the ${ArchetypeLibraryInterface.DEFINITION_FILE_NAME} file of $path cannot be read: ${definition.exceptionOrNull()?.message}"
            config.nameOf(path) != null || ArchetypeEnv.libraries.hasPath(path) ->
                "$path is already in the list of libraries${config.nameOf(path)?.let { it -> ", as $it" } ?: ""}"
            else ->
                "a library with the key ${definition.getOrNull()?.key} is already open"
        }
    }

    /** Save the [config]; returns why it could not be, also said in the log; null if it was. */
    fun saveConfig(): String? =
        config.save()?.also { it -> Logger.warn { "Cannot save the config: $it" } }
}

/**
 * A window of the [AwbApp]: its [state], placed and sized as [placement] if not null (see
 * [PlacedWindow]); it opens the library [initialLibrary] (a name of the config) once shown, if
 * not null.
 */
class AwbWindow(state: LibraryState, placement: WindowPlacement?, initialLibrary: String?) :
    PlacedWindow(placement, DpSize(AwbConfig.DEFAULT_WIDTH.dp, AwbConfig.DEFAULT_HEIGHT.dp)) {

    val state: LibraryState = state

    val initialLibrary: String? = initialLibrary

    /** Name of the library shown, or to be once shown; null if none. */
    val libraryName: String?
        get() = state.libraryName ?: initialLibrary.takeIf { _ -> !state.hasOpened }

    /** The config of this window: the library shown, and its placement; null if none shown. */
    fun config(): WindowConfig? = libraryName?.let { it -> WindowConfig(it, placement()) }
}

/** The result of [AwbApp.addLibrary]: the library [Added], by its name in the config, or [Rejected], and why. */
sealed interface LibraryAddition {
    data class Added(val name: String) : LibraryAddition

    data class Rejected(val reason: String) : LibraryAddition
}
