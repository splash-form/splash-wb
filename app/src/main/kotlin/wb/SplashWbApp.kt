package org.splashform.wb

import org.splashform.bmmCompiler.BmmEnv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.MenuBarScope
import androidx.compose.ui.window.MenuScope
import androidx.compose.ui.window.WindowPosition
import java.awt.Rectangle
import java.awt.Toolkit
import java.awt.Window
import javax.swing.JFrame
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.sync.Mutex
import org.splashform.appUtils.AppHost
import org.splashform.appUtils.AppWindow
import org.splashform.appUtils.PRODUCT_NAME
import org.splashform.appUtils.WindowKind
import org.splashform.appUtils.openConfigInEditor
import org.splashform.awbGui.AwbApp
import org.splashform.bmmWorkbench.WorkbenchApp
import org.splashform.grammarUtils.Logger
import org.splashform.terminologyUi.KnowledgeKind
import org.splashform.workbenchUi.ConsoleLog

/**
 * The SPLASH WorkBench application: its [config], and its kinds of windows: the Model windows
 * ([models], the BMM repositories) and the Library windows ([libraries], the archetype libraries,
 * their reference models those of the config); and its single windows, [home] and [knowledge]
 * (the Knowledge Resources: the terminologies and units, in the app's [language]). One
 * [compilerLock] for the BMM and archetype compilers, which share the reference models. Work that
 * outlives the windows starting it is done in [scope]; the application ends by [onExit].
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

    /** The language of the texts shown (e.g. of the terminologies), kept in the config; null for the default (`en`). */
    var language: String? by mutableStateOf(config.language)
        private set

    /** The Home window: the reference models, libraries and knowledge resources to open. */
    val home: SingleWindow<HomeWindow> = SingleWindow(HomeWindow(config.home), config.home)

    /** The Knowledge Resources window: the terminologies and units. */
    val knowledge: SingleWindow<KnowledgeWindow> = SingleWindow(KnowledgeWindow(config.knowledge) { language }, config.knowledge)

    /** True to show the Home window when the application starts (false: "Don't show again" ticked), kept in the config. */
    var showHomeOnStartup: Boolean by mutableStateOf(config.home.showOnStartup)
        private set

    /** True while the About window is open. */
    var isAboutShown: Boolean by mutableStateOf(false)

    val kinds: List<WindowKind>
        get() = listOf(models, libraries)

    private val singleWindows: List<SingleWindow<*>>
        get() = listOf(home, knowledge)

    override val windowCount: Int
        get() = kinds.sumOf { it -> it.windows.size } + singleWindows.count { it -> it.isOpen }

    /** The consoles of the windows, to which the log also goes. */
    val consoles: List<ConsoleLog>
        get() = models.windows.map { it -> it.state.console } + libraries.windows.map { it -> it.state.console }

    // ---- Windows ----

    /**
     * Open the windows open when the application last ended: of each kind, and the Knowledge
     * Resources; and the Home window unless "Don't show again" was ticked (or if there are no
     * others).
     */
    fun openInitialWindows() {
        kinds.forEach { it -> it.openSavedWindows() }
        if (knowledge.settings.isOpen)
            knowledge.show()
        if (showHomeOnStartup || windowCount == 0)
            home.show()
        config.loadError?.let { it -> Logger.error { "Cannot read the config file ${config.file.path}: $it" } }
    }

    /** Close the single window [window]; if it is the last window, end the application. */
    fun close(window: SingleWindow<*>) {
        when {
            windowCount <= 1 -> requestExit()
            else -> window.close()
        }
    }

    /** Show the Knowledge Resources window, with the tree of [kind]. */
    fun showKnowledge(kind: KnowledgeKind) {
        knowledge.window.kind = kind
        knowledge.show()
    }

    /** Show the Home window when the application starts if [show] (the opposite of its "Don't show again"), saved in the config. */
    fun changeShowHomeOnStartup(show: Boolean) {
        showHomeOnStartup = show
        config.reloadIfChanged()
        config.home.showOnStartup = show
        config.save()?.let { it -> Logger.warn { "Cannot save the config: $it" } }
    }

    /** Show texts in [language] (null for the default), saved in the config. */
    fun changeLanguage(language: String?) {
        this.language = language
        config.reloadIfChanged()
        config.language = language
        config.home.showOnStartup = showHomeOnStartup
        config.save()?.let { it -> Logger.warn { "Cannot save the config: $it" } }
    }

    /** The reference model holding [modelId] is that of the BMM repository (registered by its tag) whose models include it. */
    override fun showRmClass(modelId: String, className: String) {
        when (val tag = BmmEnv.bmmRepositories.entries.firstOrNull { (_, repository) -> repository.bmmModels.values.any { it -> it.modelId == modelId } }?.key) {
            null -> Logger.warn { "No reference model of the config holds the model $modelId" }
            else -> models.showClass(tag, modelId, className)
        }
    }

    override fun knowledgeLink(issuer: String, id: String): (() -> Unit)? {
        val resource = knowledge.window.knowledge.resourceOf(issuer, id) ?: return null
        return { ->
            showKnowledge(KnowledgeKind.TERMINOLOGY)
            knowledge.window.knowledge.reveal(resource)
        }
    }

    override fun editConfig() {
        openConfigInEditor(config, scope)
    }

    /** Read the config file again if changed by something else: the app's settings (e.g. the language), then each kind's section. */
    override fun reloadConfig() {
        if (config.reloadIfChanged()) {
            language = config.language
            showHomeOnStartup = config.home.showOnStartup
            config.loadError?.let { it -> Logger.error { "Cannot read the config file ${config.file.path}: $it" } }
        }
        kinds.forEach { it -> it.reloadConfigIfChanged() }
    }

    // ---- Exit ----

    override fun requestExit() {
        models.confirmExit { libraries.confirmExit { shutDown() } }
    }

    /** Keep the windows open (of each kind, and the single windows) in the config, and end the application. */
    private fun shutDown() {
        config.reloadIfChanged()
        singleWindows.forEach { it -> it.keepInSettings() }
        config.language = language
        config.home.showOnStartup = showHomeOnStartup
        config.save()?.let { it -> Logger.warn { "Cannot save the config: $it" } }
        kinds.forEach { it -> it.shutDown() }
        onExit()
    }

    // ---- Menus ----

    override val newWindowItems: @Composable MenuScope.() -> Unit = {
        kinds.forEach { kind -> Item("New ${kind.title} window") { kind.openNewWindow() } }
        Item(KnowledgeWindow.TITLE) { knowledge.show() }
        Item("Home") { home.show() }
    }

    override val commonMenus: @Composable MenuBarScope.() -> Unit = {
        Menu("Window", mnemonic = 'W') {
            Item("Home") { home.show() }
            Item(KnowledgeWindow.TITLE) { knowledge.show() }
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

/**
 * A window of which the application has one ([window], e.g. Home), open or not ([isOpen]), its
 * [settings] kept in the config.
 */
class SingleWindow<W : AppWindow>(window: W, settings: SingleWindowSettings) {

    val window: W = window

    val settings: SingleWindowSettings = settings

    var isOpen: Boolean by mutableStateOf(false)
        private set

    /** Open the window, or bring it to the front. */
    fun show() {
        isOpen = true
        window.toFront()
    }

    /** Close the window, keeping its placement. */
    fun close() {
        settings.placement = window.placement()
        isOpen = false
    }

    /** Keep whether the window is open, and its placement, in the [settings]. */
    fun keepInSettings() {
        settings.isOpen = isOpen
        if (isOpen)
            settings.placement = window.placement()
    }
}

/**
 * The Home window of the application, placed as [settings] say, of their width; its height fitted
 * to its contents (see [fitToContents]), its lists scrolling if they do not fit on the screen.
 */
class HomeWindow(settings: SingleWindowSettings) :
    AppWindow(settings.placement, DpSize(SplashWbConfig.HOME_WIDTH.dp, SplashWbConfig.HOME_HEIGHT.dp)) {

    override val resource: String? = null

    /** The height of all the lists (reference models, libraries, knowledge resources), in dp; 0 until measured. */
    var listsHeight: Float by mutableStateOf(0f)

    /** The height of the area showing the lists (scrolling them), in dp, as last measured. */
    var listsViewportHeight: Float = 0f

    /** The height of the content of the window (below its menu bar), in dp, as last measured. */
    var contentHeight: Float = 0f

    override fun onFramed() {
        fitToContents()
    }

    /**
     * Make the window as high as its contents need ([listsHeight] and the rest of the content),
     * but no higher than the usable area of its screen (without task bars, docks, ...), moved up
     * if it would go below it. Nothing until shown and its contents measured.
     */
    fun fitToContents() {
        val window = awtWindow ?: return
        if (listsHeight <= 0f || contentHeight <= 0f || !window.isShowing)
            return
        val insets = window.insets
        val menuBarHeight = (window as? JFrame)?.jMenuBar?.height ?: 0
        val wanted = contentHeight - listsViewportHeight + listsHeight + insets.top + insets.bottom + menuBarHeight
        val screen = usableScreenArea(window)
        val height = ceil(min(wanted, (screen.height - 2 * SCREEN_MARGIN).toFloat()))
        windowState.size = DpSize(windowState.size.width, height.dp)
        val position = windowState.position as? WindowPosition.Absolute
        val x = position?.x?.value ?: window.x.toFloat()
        val y = position?.y?.value ?: window.y.toFloat()
        val bottom = (screen.y + screen.height - SCREEN_MARGIN).toFloat()
        if (y + height > bottom)
            windowState.position = WindowPosition(x.dp, max(screen.y.toFloat(), bottom - height).dp)
    }

    private companion object {
        /** The space kept between the window and the edges of the usable area of the screen. */
        const val SCREEN_MARGIN: Int = 16

        /** The area of the screen of [window] that windows can use (without task bars, docks, menu bars). */
        fun usableScreenArea(window: Window): Rectangle {
            val configuration = window.graphicsConfiguration
            val bounds = configuration.bounds
            val insets = Toolkit.getDefaultToolkit().getScreenInsets(configuration)
            return Rectangle(bounds.x + insets.left, bounds.y + insets.top, bounds.width - insets.left - insets.right, bounds.height - insets.top - insets.bottom)
        }
    }
}
