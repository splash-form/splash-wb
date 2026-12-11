package org.splashform.awbGui

import org.splashform.appUtils.AppHost
import org.splashform.appUtils.ConfigSection
import org.splashform.appUtils.AppWindow
import org.splashform.appUtils.SingleKindHost
import org.splashform.appUtils.WindowConfig
import org.splashform.appUtils.WindowKind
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
import kotlinx.coroutines.sync.withLock
import org.splashform.adl2Common.ArchetypeEnv
import org.splashform.archetypeLibrary.ArchetypeLibraries
import org.splashform.archetypeLibrary.ArchetypeLibraryDefinition
import org.splashform.archetypeLibrary.ArchetypeLibraryInterface
import org.splashform.grammarUtils.Logger
import org.splashform.workbenchUi.WindowPlacement

/**
 * The Library windows of the SPLASH WorkBench (the archetype workbench), hosted by [host]: their
 * [config], and their [windows], each showing an archetype library (not the same one as another
 * window). The reference models are those of the config file (its `reference_models`), loaded once at
 * the start (see [awaitReferenceModels]). The archetype compiler (and the libraries of the
 * [ArchetypeEnv]) are used by one window at a time, and not at the same time as the BMM compiler
 * (see [useCompiler]).
 */
class AwbApp(config: AwbConfig, host: AppHost) : WindowKind {

    /** The Library windows on their own (e.g. for tests), the application ending by [onExit]. */
    constructor(config: AwbConfig, scope: CoroutineScope, onExit: () -> Unit) : this(config, SingleKindHost(scope, onExit)) {
        (host as SingleKindHost).kind = this
    }

    val config: AwbConfig = config

    val host: AppHost = host

    /** Work that outlives the windows starting it is done in this scope (the application's). */
    val scope: CoroutineScope
        get() = host.scope

    override val title: String = "Library"

    /** The windows open, in the order opened. */
    override val windows: MutableList<AwbWindow> = mutableStateListOf()

    /** True once the reference models are loaded (whether all could be or not). */
    var referenceModelsLoaded: Boolean by mutableStateOf(false)
        private set

    /** The loading of the reference models, started at once; its problems go to the log. */
    private val referenceModels: Deferred<Unit> = scope.async(Dispatchers.IO) {
        host.compilerLock.withLock {
            ArchetypeEnv.loadReferenceModels(config.file).forEach { it -> Logger.warn { it } }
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
        val saved = savedWindows()
        saved.forEach { it -> openWindow(it.resource, it.placement) }
        val initialName = initialLibrary?.let { it -> if (it in config.libraries) it else config.nameOf(it) }
        if (initialLibrary != null && initialName == null)
            Logger.warn { "No archetype library $initialLibrary in the config file ${config.file.path}" }
        when {
            initialName != null && saved.none { it -> it.resource == initialName } -> openWindow(initialName)
            windows.isEmpty() -> openWindow(config.currentLibrary)
        }
    }

    /** Open the windows open when the application last ended (see [AwbConfig.windows]). */
    override fun openSavedWindows() {
        savedWindows().forEach { it -> openWindow(it.resource, it.placement) }
    }

    private fun savedWindows(): List<WindowConfig> = config.windows.filter { it -> it.resource in config.libraries }.distinctBy { it -> it.resource }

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

    override fun openNewWindow() {
        openWindow(null)
    }

    /** Close [window]; if the last window of the application, end it. */
    fun closeWindow(window: AwbWindow) {
        when {
            host.windowCount <= 1 -> host.requestExit()
            else -> {
                window.state.close()
                windows.remove(window)
                saveWindows()
            }
        }
    }

    /** Nothing to confirm: the windows have no edits to save. */
    override fun confirmExit(proceed: () -> Unit) {
        proceed()
    }

    override fun shutDown() {
        saveWindows()
        windows.forEach { it -> it.state.close() }
    }

    /** The window showing the library [name], other than [except]; null if none. */
    fun windowShowing(name: String, except: LibraryState? = null): AwbWindow? =
        windows.firstOrNull { it -> it.state !== except && it.libraryName == name }

    /**
     * Forget the library [name]: removed from the config, which is saved; its directory is not
     * changed. Not while a window shows it. Returns why it was not forgotten; null if it was (or
     * was not in the config).
     */
    fun forgetLibrary(name: String): String? {
        reloadConfigIfChanged()
        return when {
            name !in config.libraries -> null
            windowShowing(name) != null -> "The archetype library $name is shown in a Library window: close that window first."
            else -> {
                config.removeLibrary(name)
                saveConfig()?.let { it -> "Cannot save the config: $it" }
            }
        }
    }

    /** Keep the windows showing a library in the [config], their places and sizes, and save it. */
    fun saveWindows() {
        config.windows = windows.mapNotNull { it -> it.config() }
        saveConfig()
    }

    // ---- Compiler ----

    /** Do [action] with the archetype compiler and libraries, once no other window is using them. */
    suspend fun <T> useCompiler(action: suspend () -> T): T =
        host.compilerLock.withLock { action() }

    // ---- Config ----

    /**
     * Read the config file again if changed by something else (e.g. edited by the user); true
     * if so. If it cannot be read now, say why in the log.
     */
    override val configSection: ConfigSection
        get() = config

    override fun reloadConfigIfChanged(): Boolean {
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
 * [AppWindow]); it opens the library [initialLibrary] (a name of the config) once shown, if
 * not null.
 */
class AwbWindow(state: LibraryState, placement: WindowPlacement?, initialLibrary: String?) :
    AppWindow(placement, DpSize(AwbConfig.DEFAULT_WIDTH.dp, AwbConfig.DEFAULT_HEIGHT.dp)) {

    val state: LibraryState = state

    val initialLibrary: String? = initialLibrary

    /** Name of the library shown, or to be once shown; null if none. */
    val libraryName: String?
        get() = state.libraryName ?: initialLibrary.takeIf { _ -> !state.hasOpened }

    override val resource: String?
        get() = libraryName
}

/** The result of [AwbApp.addLibrary]: the library [Added], by its name in the config, or [Rejected], and why. */
sealed interface LibraryAddition {
    data class Added(val name: String) : LibraryAddition

    data class Rejected(val reason: String) : LibraryAddition
}
