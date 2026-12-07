package org.splashform.bmmWorkbench

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import java.io.File
import java.util.prefs.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.splashform.bmmCompiler.BmmEnv
import org.splashform.bmmRepository.BmmRepository
import org.splashform.grammarUtils.Logger
import org.splashform.workbenchUi.PlacedWindow
import org.splashform.workbenchUi.WindowPlacement

/**
 * The BMM workbench application: its [config], its [windows], each showing a BMM repository
 * (not the same one as another window), and the [publishState] of the window of the publishing
 * jobs. Each reference model of the [config] has a [BmmRepository] in the [BmmEnv] from the
 * start, compiled only once shown. The BMM compiler is used by one window or publishing job at a
 * time (see [useCompiler]). Work that outlives the windows starting it is done in [scope]; the
 * application ends by [onExit].
 */
class WorkbenchApp(config: WorkbenchConfig, scope: CoroutineScope, onExit: () -> Unit) {

    val config: WorkbenchConfig = config

    val scope: CoroutineScope = scope

    private val onExit: () -> Unit = onExit

    /** The windows open, in the order opened. */
    val windows: MutableList<WorkbenchWindow> = mutableStateListOf()

    /** The window focused last, if any. */
    var focusedWindow: WorkbenchWindow? = null

    /** True while the BMM compiler is in use, by a window or a publishing job. */
    var isBusy: Boolean by mutableStateOf(false)
        private set

    /** True while a publishing job runs (see [publish]). */
    var isPublishing: Boolean by mutableStateOf(false)
        private set

    val publishState: PublishState = PublishState(this, scope)

    private val compilerLock: Mutex = Mutex()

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
        config.windows.filter { it -> it.referenceModel in config.referenceModels }.distinctBy { it -> it.referenceModel }
            .forEach { it -> openWindow(config.referenceModels[it.referenceModel], it) }
        if (windows.isEmpty())
            openWindow(initialPath?.let { it -> File(it).canonicalPath } ?: initialRepositoryPath)
    }

    /**
     * Open a window, loading the repository at [path] once shown, if not null; placed and sized as
     * [placement] if not null, else where the platform puts new windows.
     */
    fun openWindow(path: String?, placement: WindowConfig? = null): WorkbenchWindow {
        val window = WorkbenchWindow(WorkbenchState(this), placement?.let { it -> WindowPlacement(it.x, it.y, it.width, it.height) }, path)
        windows.add(window)
        return window
    }

    /** Close [window] (its edits not saved being dropped); if the last one, end the application. */
    fun closeWindow(window: WorkbenchWindow) {
        when {
            windows.size <= 1 -> exit()
            else -> {
                windows.remove(window)
                if (focusedWindow === window)
                    focusedWindow = null
                saveWindows()
            }
        }
    }

    /**
     * End the application from [window], keeping the windows open in the [config], to be opened
     * again next time; if edits of sources are not saved in some, only once the user has
     * confirmed in [window].
     */
    fun requestExit(window: WorkbenchWindow) {
        val edited = windows.filter { it -> it.state.hasUnsavedSources }
        when {
            edited.isEmpty() -> exit()
            else -> window.state.ask(
                Confirmation(
                    "Edited source files are not saved in the windows of:\n" +
                        edited.joinToString("\n") { it -> it.state.referenceModelTag ?: "?" } +
                        "\n\nExit, and drop the edits?",
                    "Exit",
                    action = { exit() }
                )
            )
        }
    }

    private fun exit() {
        saveWindows()
        onExit()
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
        compilerLock.withLock {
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
     * The repository to load at first: the current reference model of the [config]; else that
     * last loaded by earlier versions of the workbench (kept in the user's preferences); null if
     * none, or no longer there.
     */
    val initialRepositoryPath: String?
        get() = (config.currentReferenceModelPath ?: runCatching { preferences.get(LAST_REPOSITORY_KEY, null) }.getOrNull())
            ?.takeIf { it -> File(it).isDirectory }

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
    fun reloadConfigIfChanged(): Boolean {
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
        /** Key of the repository last loaded in the user's preferences, by earlier versions (now in the [config]). */
        private const val LAST_REPOSITORY_KEY: String = "lastRepositoryPath"

        private val preferences: Preferences = Preferences.userNodeForPackage(WorkbenchApp::class.java)

        const val DEFAULT_WIDTH: Int = 1200
        const val DEFAULT_HEIGHT: Int = 800
    }
}

/**
 * A window of the [WorkbenchApp]: its [state], placed and sized as [placement] if not null (see
 * [PlacedWindow]); it loads the repository at [initialPath] once shown, if not null.
 */
class WorkbenchWindow(state: WorkbenchState, placement: WindowPlacement?, initialPath: String?) :
    PlacedWindow(placement, DpSize(WorkbenchApp.DEFAULT_WIDTH.dp, WorkbenchApp.DEFAULT_HEIGHT.dp)) {

    val state: WorkbenchState = state

    val initialPath: String? = initialPath

    /**
     * The config of this window: the reference model shown, the place of the window, and the size
     * of its content; null if none shown.
     */
    fun config(): WindowConfig? {
        val tag = state.referenceModelTag ?: return null
        val placement = placement()
        return WindowConfig(tag, placement.x, placement.y, placement.width, placement.height)
    }
}
