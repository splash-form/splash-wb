package org.splashform.appUtils

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.MenuBarScope
import androidx.compose.ui.window.MenuScope
import androidx.compose.ui.window.rememberDialogState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.splashform.grammarUtils.Logger
import kotlinx.coroutines.sync.Mutex

// ---- Host ----

/**
 * The application hosting the windows of the kinds of windows ([WindowKind]s, e.g. those of the
 * models, of the archetype libraries): what they share. Work that outlives the windows starting
 * it is done in [scope]; the back-end compilers (BMM, archetypes), which share the reference
 * models, are used by one window or tool at a time, under [compilerLock].
 */
interface AppHost {

    val scope: CoroutineScope

    /** The lock of the back-end compilers, one for the application. */
    val compilerLock: Mutex

    /** The number of main windows open, of all kinds. */
    val windowCount: Int

    /**
     * End the application, once each kind has had the user confirm dropping the work not saved
     * in its windows (if any), each kind's windows kept in its config, to be opened again next time.
     */
    fun requestExit()

    /**
     * The action showing the resource of the terminologies (a value set, else a code set) [id]
     * of [issuer] (e.g. of a value constraint of a BMM type, `«openehr.setting»`) in the Knowledge
     * Resources window; null if there is none.
     */
    fun knowledgeLink(issuer: String, id: String): (() -> Unit)?

    /**
     * Open the config file of the application in the editor of the platform (saving it first if
     * there is none yet); its edits are read again when a window is next focused ([reloadConfig]).
     * If it cannot be opened, say why in the log.
     */
    fun editConfig()

    /** Read the config file again if changed by something else (e.g. edited after File > Settings...), each part of the application taking its changes. */
    fun reloadConfig()

    /**
     * Show the class [className] of the BMM model [modelId] (e.g. `openehr:healthcare`, the RM of an
     * archetype) in a Model window: that showing the reference model holding the model, brought to
     * the front, else a new one; if no reference model holds it, say so in the log.
     */
    fun showRmClass(modelId: String, className: String)

    /** The items of the File menu of every main window, first: a new window of each kind, Home. */
    val newWindowItems: @Composable MenuScope.() -> Unit

    /** The menus of every main window, after its own: Window (the windows open), Help. */
    val commonMenus: @Composable MenuBarScope.() -> Unit
}

/**
 * A kind of main window of the application (e.g. those of the models, of the archetype
 * libraries), titled [title] (e.g. "Model"), its [windows] open.
 */
interface WindowKind {

    val title: String

    val windows: List<AppWindow>

    /** Open the windows of this kind open when the application last ended. */
    fun openSavedWindows()

    /** Open a new window of this kind, showing nothing yet. */
    fun openNewWindow()

    /** The section of the config file of this kind of window. */
    val configSection: ConfigSection

    /** Read the config file again if changed by something else, the windows taking the changes; true if it was read again. */
    fun reloadConfigIfChanged(): Boolean

    /** Have the user confirm dropping the work not saved in the windows (if any), then [proceed]. */
    fun confirmExit(proceed: () -> Unit)

    /** Keep the windows open in the config, to be opened again next time, and release them: the application ends. */
    fun shutDown()
}

/**
 * The host of a single kind of window ([kind], set once the kind is made), e.g. for tests: it
 * ends ([onExit]) when asked, or when the last window of the kind is closed; no common menus.
 */
class SingleKindHost(scope: CoroutineScope, onExit: () -> Unit) : AppHost {

    override val scope: CoroutineScope = scope

    private val onExit: () -> Unit = onExit

    override val compilerLock: Mutex = Mutex()

    lateinit var kind: WindowKind

    override val windowCount: Int
        get() = kind.windows.size

    override fun requestExit() {
        kind.confirmExit {
            kind.shutDown()
            onExit()
        }
    }

    override fun editConfig() {
        openConfigInEditor(kind.configSection.configFile, scope)
    }

    override fun reloadConfig() {
        kind.reloadConfigIfChanged()
    }

    /** No Model windows: said in the log. */
    override fun showRmClass(modelId: String, className: String) {
        Logger.warn { "No Model windows to show $modelId::$className in" }
    }

    /** No Knowledge Resources window. */
    override fun knowledgeLink(issuer: String, id: String): (() -> Unit)? = null

    override val newWindowItems: @Composable MenuScope.() -> Unit = { Item("New window") { kind.openNewWindow() } }

    override val commonMenus: @Composable MenuBarScope.() -> Unit = {}
}

/** The item of the File menu of every main window opening the settings (the config file) of [host] in the editor. */
@Composable
fun MenuScope.SettingsItem(host: AppHost) {
    Item(SETTINGS_ITEM) { host.editConfig() }
}

/**
 * Open [configFile] in the editor of the platform (off the UI thread, in [scope]), saving it
 * first if there is no file yet; if it cannot be opened, say why in the log.
 */
fun openConfigInEditor(configFile: JsonConfigFile, scope: CoroutineScope) {
    val file = configFile.file
    if (!file.isFile)
        configFile.save()?.let { it -> Logger.warn { "Cannot save the config: $it" } }
    scope.launch(Dispatchers.IO) {
        Platform.openInEditor(file)?.let { it -> Logger.warn { "Cannot open ${file.path}: $it" } }
    }
}

private const val SETTINGS_ITEM: String = "Settings..."

/** The title of a window of [kind] (e.g. "Model") showing [resource], if any: `SPLASH WorkBench - Model: openehr`. */
fun windowTitle(kind: String, resource: String?): String =
    "$PRODUCT_NAME - $kind" + (resource?.let { it -> ": $it" } ?: "")

// ---- About ----

/** The About window of the SPLASH WorkBench, with the SPLASH logo; [onClose] once closed. */
@Composable
fun AboutWindow(onClose: () -> Unit) {
    DialogWindow(onCloseRequest = onClose, title = "About $PRODUCT_NAME", state = rememberDialogState(width = 440.dp, height = 440.dp), resizable = false) {
        val logo = remember { Platform.appIcon() }
        WorkbenchTheme {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Image(logo, contentDescription = "SPLASH logo", modifier = Modifier.size(ABOUT_LOGO_SIZE.dp))
                    Text(PRODUCT_NAME, style = MaterialTheme.typography.titleLarge)
                    Text(APP_VERSION?.let { it -> "Version $it" } ?: "Development build", style = MaterialTheme.typography.bodyMedium)
                    Text(ABOUT_TEXT, textAlign = TextAlign.Center)
                    Text(ABOUT_PACKAGING, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = onClose) { Text("OK") }
                }
            }
        }
    }
}
