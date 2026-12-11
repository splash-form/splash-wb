package org.splashform.bmmWorkbench

import org.splashform.appUtils.AppHost
import org.splashform.appUtils.ConfigSection
import org.splashform.appUtils.AppWindow
import org.splashform.appUtils.SingleKindHost
import org.splashform.appUtils.WindowKind
import org.splashform.appUtils.Confirmation
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.splashform.bmmCompiler.BmmEnv
import org.splashform.bmmRepository.BmmRepository
import org.splashform.grammarUtils.Logger
import org.splashform.workbenchUi.WindowPlacement

/**
 * The Model windows of the SPLASH WorkBench (the BMM workbench), hosted by [host]: their
 * [config], their [windows], each showing a BMM repository (not the same one as another window),
 * and the [publishState] of the window of the publishing jobs. Each reference model of the
 * [config] has a [BmmRepository] in the [BmmEnv] from the start, compiled only once shown. The BMM
 * compiler is used by one window or publishing job at a time, and not at the same time as the
 * archetype compiler (see [useCompiler]).
 */
class WorkbenchApp(config: WorkbenchConfig, host: AppHost) : WindowKind {

    /** The Model windows on their own (e.g. for tests), the application ending by [onExit]. */
    constructor(config: WorkbenchConfig, scope: CoroutineScope, onExit: () -> Unit) : this(config, SingleKindHost(scope, onExit)) {
        (host as SingleKindHost).kind = this
    }

    val config: WorkbenchConfig = config

    val host: AppHost = host

    /** Work that outlives the windows starting it is done in this scope (the application's). */
    val scope: CoroutineScope
        get() = host.scope

    override val title: String = "Model"

    /** The windows open, in the order opened. */
    override val windows: MutableList<WorkbenchWindow> = mutableStateListOf()

    /** The window focused last, if any. */
    var focusedWindow: WorkbenchWindow? = null

    /** True while the BMM compiler is in use, by a window or a publishing job. */
    var isBusy: Boolean by mutableStateOf(false)
        private set

    /** True while a publishing job runs (see [publish]). */
    var isPublishing: Boolean by mutableStateOf(false)
        private set

    val publishState: PublishState = PublishState(this, scope)

    init {
        registerRepositories()
    }

    // ---- Windows ----

    /**
     * Open the windows to show at first: those open when the application last ended (see
     * [WorkbenchConfig.windows]), and only those; if none, one on [initialPath] if given (e.g. on
     * the command line), else on the repository to load at first ([initialRepositoryPath]), or on
     * none.
     */
    fun openInitialWindows(initialPath: String?) {
        openSavedWindows()
        if (windows.isEmpty())
            openWindow(initialPath?.let { it -> File(it).canonicalPath } ?: initialRepositoryPath)
    }

    /** Open the windows open when the application last ended (see [WorkbenchConfig.windows]). */
    override fun openSavedWindows() {
        config.windows.filter { it -> it.resource in config.referenceModels }.distinctBy { it -> it.resource }
            .forEach { it -> openWindow(config.referenceModels[it.resource], it.placement) }
    }

    /** Show the reference model [tag] (of the config): in the window showing it, brought to the front, if any; else in a new one. */
    fun showReferenceModel(tag: String) {
        when (val showing = windows.firstOrNull { it -> it.state.referenceModelTag == tag }) {
            null -> config.referenceModels[tag]?.let { it -> openWindow(it) }
            else -> showing.toFront()
        }
    }

    /** The window showing the reference model [tag] of the config, or to show it once loaded; null if none. */
    fun windowShowing(tag: String): WorkbenchWindow? =
        windows.firstOrNull { it -> (it.state.repositoryPath ?: it.initialPath)?.let { path -> config.tagOf(path) } == tag }

    /**
     * Forget the reference model [tag]: removed from the config, which is saved; its directory is
     * not changed (its repository stays in the [BmmEnv] until the application ends). Not while a
     * window shows it. Returns why it was not forgotten; null if it was (or was not in the config).
     */
    fun forgetReferenceModel(tag: String): String? {
        reloadConfigIfChanged()
        return when {
            tag !in config.referenceModels -> null
            windowShowing(tag) != null -> "The reference model $tag is shown in a Model window: close that window first."
            else -> {
                config.removeReferenceModel(tag)
                saveConfig()?.let { it -> "Cannot save the config: $it" }
            }
        }
    }

    /**
     * Show the class [className] of the model [modelId] of the reference model [tag] (of the
     * config): in the window showing it, brought to the front, if any; else in a new window,
     * once the reference model is loaded.
     */
    fun showClass(tag: String, modelId: String, className: String) {
        when (val showing = windows.firstOrNull { it -> it.state.referenceModelTag == tag }) {
            null -> config.referenceModels[tag]?.let { it -> openWindow(it).initialClass = modelId to className }
            else -> {
                showing.toFront()
                showing.state.selectModelClass(modelId, className)
            }
        }
    }

    /**
     * Open a window, loading the repository at [path] once shown, if not null; placed and sized as
     * [placement] if not null, else where the platform puts new windows.
     */
    fun openWindow(path: String?, placement: WindowPlacement? = null): WorkbenchWindow {
        val window = WorkbenchWindow(WorkbenchState(this), placement, path)
        windows.add(window)
        return window
    }

    override fun openNewWindow() {
        openWindow(null)
    }

    /** Close [window] (its edits not saved being dropped); if the last window of the application, end it. */
    fun closeWindow(window: WorkbenchWindow) {
        when {
            host.windowCount <= 1 -> host.requestExit()
            else -> {
                windows.remove(window)
                if (focusedWindow === window)
                    focusedWindow = null
                saveWindows()
            }
        }
    }

    /**
     * Have the user confirm dropping the edits of sources not saved, if some windows have any (in
     * the first of those), then [proceed].
     */
    override fun confirmExit(proceed: () -> Unit) {
        val edited = windows.filter { it -> it.state.hasUnsavedSources }
        when {
            edited.isEmpty() -> proceed()
            else -> edited.first().state.ask(
                Confirmation(
                    "Edited source files are not saved in the windows of:\n" +
                        edited.joinToString("\n") { it -> it.state.referenceModelTag ?: "?" } +
                        "\n\nExit, and drop the edits?",
                    "Exit",
                    action = proceed
                )
            )
        }
    }

    override fun shutDown() {
        saveWindows()
    }

    /** The window showing [bmmRepository], other than [except]; null if none. */
    fun windowShowing(repository: BmmRepository, except: WorkbenchState? = null): WorkbenchWindow? =
        windows.firstOrNull { it -> it.state !== except && it.state.repository === repository }

    /**
     * Keep the windows showing a reference model of the [config], their places and sizes, in
     * the [config], and save it.
     */
    fun saveWindows() {
        config.windows = windows.mapNotNull { it -> it.config() }
        saveConfig()
    }

    // ---- Compiler ----

    /**
     * Do [action] with the BMM compiler (off the UI thread meanwhile, if it uses it), once
     * no other window or publishing job is using it.
     */
    suspend fun <T> useCompiler(action: suspend () -> T): T =
        host.compilerLock.withLock {
            isBusy = true
            try {
                action()
            } finally {
                isBusy = false
            }
        }

    /**
     * Run the publishing [job] (off the UI thread), unless the compiler is in use. Returns what
     * [job] does; false if it was not run.
     */
    suspend fun publish(job: () -> Boolean): Boolean {
        if (isBusy)
            return false
        isPublishing = true
        return try {
            useCompiler { withContext(Dispatchers.IO) { job() } }
        } finally {
            isPublishing = false
        }
    }

    // ---- Repositories ----

    /**
     * The repository to load at first: the current reference model of the [config]; null if none,
     * or no longer there.
     */
    val initialRepositoryPath: String?
        get() = config.currentReferenceModelPath?.takeIf { it -> File(it).isDirectory }

    /**
     * Add a [BmmRepository] (not compiled) to the [BmmEnv] for each reference model of the
     * [config] whose directory has none yet.
     */
    private fun registerRepositories() {
        config.referenceModels.forEach { (tag, path) -> registeredRepository(tag, path) }
    }

    /**
     * The repository of the [BmmEnv] whose root directory is [path]; if none, one added to it
     * as [tag] (replacing any of that tag at another path, e.g. after the config was edited, whose
     * state is then dropped by the windows). Null if [path] is not a directory.
     */
    fun registeredRepository(tag: String, path: String): BmmRepository? {
        val replaced = BmmEnv.bmmRepositories[tag]
        val repository = BmmEnv.registerRepository(tag, path)
        when {
            repository == null -> Logger.warn { "BMM repository $tag: $path is not a directory" }
            replaced != null && replaced !== repository && BmmEnv.bmmRepositories[tag] === repository -> windows.forEach { it -> it.state.forget(replaced) }
        }
        return repository
    }

    // ---- Config ----

    /**
     * Read the config file again if changed by something else (e.g. edited by the user), and
     * tell the windows; true if so. If it cannot be read now, say why in the log.
     */
    override val configSection: ConfigSection
        get() = config

    override fun reloadConfigIfChanged(): Boolean {
        if (!config.reloadIfChanged())
            return false
        val error = config.loadError
        when (error) {
            null -> registerRepositories()
            else -> Logger.error { "Cannot read the config file ${config.file.path}: $error" }
        }
        windows.forEach { it -> it.state.configReloaded(error) }
        publishState.configReloaded()
        return true
    }

    /** Save the [config]; returns why it could not be, also said in the log; null if it was. */
    fun saveConfig(): String? =
        config.save()?.also { it -> Logger.warn { "Cannot save the config: $it" } }

    companion object {

        const val DEFAULT_WIDTH: Int = 1200
        const val DEFAULT_HEIGHT: Int = 800
    }
}

/**
 * A window of the [WorkbenchApp]: its [state], placed and sized as [placement] if not null (see
 * [AppWindow]); it loads the repository at [initialPath] once shown, if not null.
 */
class WorkbenchWindow(state: WorkbenchState, placement: WindowPlacement?, initialPath: String?) :
    AppWindow(placement, DpSize(WorkbenchApp.DEFAULT_WIDTH.dp, WorkbenchApp.DEFAULT_HEIGHT.dp)) {

    val state: WorkbenchState = state

    val initialPath: String? = initialPath

    /** The class to select once the repository [initialPath] is loaded, as model id and class name; null if none. */
    var initialClass: Pair<String, String>? = null

    /** The tag of the reference model shown; null if none. */
    override val resource: String?
        get() = state.referenceModelTag
}
