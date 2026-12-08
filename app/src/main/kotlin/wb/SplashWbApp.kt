package org.splashform.wb

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.MenuBarScope
import androidx.compose.ui.window.MenuScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.sync.Mutex
import org.splashform.appUtils.AppHost
import org.splashform.appUtils.AppWindow
import org.splashform.appUtils.PRODUCT_NAME
import org.splashform.appUtils.WindowKind
import org.splashform.awbGui.AwbApp
import org.splashform.bmmWorkbench.WorkbenchApp
import org.splashform.grammarUtils.Logger
import org.splashform.workbenchUi.ConsoleLog
import org.splashform.workbenchUi.WindowPlacement

/**
 * The SPLASH WorkBench application: its [config], and its kinds of windows: the Model windows
 * ([models], the BMM repositories) and the Library windows ([libraries], the archetype libraries,
 * their reference models those of the config); and the [home] window. One [compilerLock] for the BMM and
 * archetype compilers, which share the reference models. Work that outlives the windows starting
 * it is done in [scope]; the application ends by [onExit].
 */
class SplashWbApp(config: SplashWbConfig, scope: CoroutineScope, onExit: () -> Unit) : AppHost {

    val config: SplashWbConfig = config

    override val scope: CoroutineScope = scope

    private val onExit: () -> Unit = onExit

    override val compilerLock: Mutex = Mutex()

    /** The Model windows: BMM repositories. */
    val models: WorkbenchApp = WorkbenchApp(config.models, this)

    /** The Library windows: archetype libraries. */
    val libraries: AwbApp = AwbApp(config.libraries, this)

    /** The Home window: the reference models and libraries to open. */
    val home: HomeWindow = HomeWindow(config.homePlacement)

    /** True while the Home window is open. */
    var isHomeOpen: Boolean by mutableStateOf(false)
        private set

    /** True while the About window is open. */
    var isAboutShown: Boolean by mutableStateOf(false)

    val kinds: List<WindowKind>
        get() = listOf(models, libraries)

    override val windowCount: Int
        get() = kinds.sumOf { it -> it.windows.size } + (if (isHomeOpen) 1 else 0)

    /** The consoles of the windows, to which the log also goes. */
    val consoles: List<ConsoleLog>
        get() = models.windows.map { it -> it.state.console } + libraries.windows.map { it -> it.state.console }

    // ---- Windows ----

    /**
     * Open the windows open when the application last ended, of each kind; and the Home window if
     * it was open too, or if there are none.
     */
    fun openInitialWindows() {
        kinds.forEach { it -> it.openSavedWindows() }
        if (config.isHomeOpen || windowCount == 0)
            showHome()
        config.loadError?.let { it -> Logger.error { "Cannot read the config file ${config.file.path}: $it" } }
    }

    /** Open the Home window, or bring it to the front. */
    fun showHome() {
        isHomeOpen = true
        home.toFront()
    }

    /** Close the Home window; if it is the last window, end the application. */
    fun closeHome() {
        when {
            windowCount <= 1 -> requestExit()
            else -> {
                config.homePlacement = home.placement()
                isHomeOpen = false
            }
        }
    }

    /** Read the configs again if changed by something else (e.g. edited by the user). */
    fun reloadConfigsIfChanged() {
        config.reloadIfChanged()
        models.reloadConfigIfChanged()
        libraries.reloadConfigIfChanged()
    }

    // ---- Exit ----

    override fun requestExit() {
        models.confirmExit { libraries.confirmExit { shutDown() } }
    }

    /** Keep the windows open (of each kind, and Home) in the configs, and end the application. */
    private fun shutDown() {
        config.reloadIfChanged()
        config.isHomeOpen = isHomeOpen
        if (isHomeOpen)
            config.homePlacement = home.placement()
        config.save()?.let { it -> Logger.warn { "Cannot save the config: $it" } }
        kinds.forEach { it -> it.shutDown() }
        onExit()
    }

    // ---- Menus ----

    override val newWindowItems: @Composable MenuScope.() -> Unit = {
        kinds.forEach { kind -> Item("New ${kind.title} window") { kind.openNewWindow() } }
        Item("Home") { showHome() }
    }

    override val commonMenus: @Composable MenuBarScope.() -> Unit = {
        Menu("Window", mnemonic = 'W') {
            Item("Home") { showHome() }
            kinds.filter { it -> it.windows.isNotEmpty() }.forEach { kind ->
                Separator()
                kind.windows.forEach { window -> Item("${kind.title}: ${window.resource ?: "(none)"}") { window.toFront() } }
            }
        }
        Menu("Help", mnemonic = 'H') {
            Item("About $PRODUCT_NAME") { isAboutShown = true }
        }
    }
}

/** The Home window of the application, placed and sized as [placement] if not null. */
class HomeWindow(placement: WindowPlacement?) :
    AppWindow(placement, DpSize(SplashWbConfig.HOME_WIDTH.dp, SplashWbConfig.HOME_HEIGHT.dp)) {

    override val resource: String? = null
}
