@file:JvmName("BmmWorkbench")

package org.splashform.bmmWorkbench

import androidx.compose.foundation.layout.Spacer
import org.splashform.workbenchUi.MiniTabs
import org.splashform.terminologyUi.KnowledgeState
import org.splashform.terminologyUi.KnowledgePane
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import java.awt.Desktop
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.io.File
import javax.swing.JFileChooser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.skia.Image as SkiaImage
import org.splashform.bmmModel.metaModel.metaClass.BmmClass
import org.splashform.bmmModel.metaModel.model.BmmPackageContainer
import org.splashform.bmmUi.BmmIcons
import org.splashform.grammarUtils.Logger
import org.splashform.grammarUtils.LoggerConfig
import org.splashform.workbenchUi.ConsolePane
import org.splashform.workbenchUi.PlacedWindowEffects
import org.splashform.workbenchUi.teeLoggerTo
import org.splashform.workbenchUi.HorizontalSplitPane
import org.splashform.workbenchUi.SearchField
import org.splashform.workbenchUi.TabbedPane
import org.splashform.workbenchUi.TreeView
import org.splashform.workbenchUi.badged

/**
 * BMM workbench: a desktop (Compose Multiplatform) browser of BMM repositories, each in a window
 * of its own. Usage: `BmmWorkbench [--cfg <config file>] [<BMM repository root>]`; the config
 * file is [WorkbenchConfig.DEFAULT_FILE] if not given. The windows open when the workbench last
 * ended are opened again, and only those; if there were none, one showing the repository given,
 * else the current reference model of the config, if there is one.
 */
fun main(args: Array<String>) {
    val cfgIndex = args.indexOf(CFG_OPTION)
    val cfgPath = args.getOrNull(cfgIndex + 1)?.takeIf { it -> cfgIndex >= 0 }
    val config = WorkbenchConfig(cfgPath?.let { it -> File(it) } ?: WorkbenchConfig.DEFAULT_FILE)
    LoggerConfig.autoDetect(config.loggingLevel)
    val initialPath = args.filterIndexed { i, _ -> cfgIndex < 0 || (i != cfgIndex && i != cfgIndex + 1) }.firstOrNull()
    application {
        val appScope = rememberCoroutineScope()
        val app = remember {
            WorkbenchApp(config, appScope, onExit = { exitApplication() }).also { it ->
                // the log also goes to the consoles of the windows, as well as where it is routed above
                teeLoggerTo { it.windows.map { window -> window.state.console } }
                it.openInitialWindows(initialPath)
                config.loadError?.let { error -> Logger.error { "Cannot read the config file ${config.file.path}: $error" } }
            }
        }
        val icon = remember { appIcon() }
        app.windows.forEach { it -> key(it) { WorkbenchWindowView(app, it, icon) } }
        PublishWindow(app.publishState, icon)
    }
}

/** The window [workbenchWindow] of [app]. */
@Composable
private fun WorkbenchWindowView(app: WorkbenchApp, workbenchWindow: WorkbenchWindow, icon: Painter) {
    val state = workbenchWindow.state
    Window(
        onCloseRequest = { closeWindow(app, workbenchWindow) },
        title = state.referenceModelTag?.let { it -> "$WINDOW_TITLE - $it" } ?: WINDOW_TITLE,
        icon = icon,
        state = workbenchWindow.windowState
    ) {
        val scope = rememberCoroutineScope()
        PlacedWindowEffects(workbenchWindow)
        ReloadConfigOnFocus(app, onFocus = { app.focusedWindow = workbenchWindow })
        LaunchedEffect(Unit) {
            if (app.config.loadError != null)
                state.isConsoleExpanded = true
            workbenchWindow.initialPath?.let { it -> state.loadRepository(it) }
        }
        WorkbenchMenuBar(app, workbenchWindow, scope)
        WorkbenchTheme {
            WorkbenchContent(state, scope)
            state.movingClass?.let { it -> MoveClassDialog(state, it) }
            state.confirmation?.let { it -> ConfirmationDialog(it, onAnswer = { answer -> state.answerConfirmation(answer) }, onAlternative = { state.answerAlternative() }) }
        }
    }
    TodoWindow(state, icon)
}

/**
 * Close [workbenchWindow], once the user has confirmed if its edits are not saved; if it is the
 * last one, end the application.
 */
private fun closeWindow(app: WorkbenchApp, workbenchWindow: WorkbenchWindow) {
    when {
        app.windows.size <= 1 -> app.requestExit(workbenchWindow)
        else -> workbenchWindow.state.confirmDiscardingEdits("Close the window") { app.closeWindow(workbenchWindow) }
    }
}

/** The icon of the application (the SPLASH logo), shown by the window manager. */
internal fun appIcon(): Painter =
    BitmapPainter(SkiaImage.makeFromEncoded(WorkbenchState::class.java.getResourceAsStream(APP_ICON)!!.use { it -> it.readBytes() }).toComposeImageBitmap())

// ---- Menus ----

@Composable
private fun FrameWindowScope.WorkbenchMenuBar(app: WorkbenchApp, workbenchWindow: WorkbenchWindow, scope: CoroutineScope) {
    val state = workbenchWindow.state
    MenuBar {
        Menu("File", mnemonic = 'F') {
            Item("New window", shortcut = KeyShortcut(Key.N, ctrl = true)) { app.openWindow(null) }
            Separator()
            Item("Open BMM repository...", shortcut = KeyShortcut(Key.O, ctrl = true), enabled = !state.isBusy) {
                state.confirmDiscardingEdits("Open another repository") {
                    chooseDirectory(state.repositoryPath, "Open BMM repository")?.let { it -> scope.launch { state.loadRepository(it) } }
                }
            }
            // edits not saved are kept, as are the tabs open
            Item("Reload", shortcut = KeyShortcut(Key.F5), enabled = state.repositoryPath != null && !state.isBusy) {
                scope.launch { state.reloadRepository() }
            }
            Separator()
            Item("Close all tabs", enabled = state.tabs.tabs.isNotEmpty()) { state.tabs.closeAll() }
            Separator()
            Item("Config...") { state.editConfig() }
            Separator()
            Item("Close window") { closeWindow(app, workbenchWindow) }
            Item("Exit") { app.requestExit(workbenchWindow) }
        }
        Menu("View", mnemonic = 'V') {
            CheckboxItem("Console", checked = state.isConsoleExpanded) { it -> state.isConsoleExpanded = it }
        }
        Menu("Tools", mnemonic = 'T') {
            Item("Publish...") { app.publishState.open() }
            Item("TODO/FIXME...", enabled = state.repository != null) { state.openTodos() }
        }
    }
}

/**
 * Read the config file of [app] again whenever the window is focused, if it was changed meanwhile
 * (e.g. edited after File > Config...); and do [onFocus] first.
 */
@Composable
internal fun FrameWindowScope.ReloadConfigOnFocus(app: WorkbenchApp, onFocus: () -> Unit = {}) {
    DisposableEffect(window) {
        val listener = object : WindowAdapter() {
            override fun windowGainedFocus(e: WindowEvent?) {
                onFocus()
                app.reloadConfigIfChanged()
            }
        }
        window.addWindowFocusListener(listener)
        onDispose { window.removeWindowFocusListener(listener) }
    }
}

/**
 * Open [file] in the editor of the platform (or failing that, the application it is opened with).
 * Returns why it could not be; null if it was.
 */
internal fun openInEditor(file: File): String? {
    val desktop = if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null
    val attempts: List<() -> Unit> = listOfNotNull(
        desktop?.takeIf { it -> it.isSupported(Desktop.Action.EDIT) }?.let { it -> { it.edit(file) } },
        desktop?.takeIf { it -> it.isSupported(Desktop.Action.OPEN) }?.let { it -> { it.open(file) } },
        // e.g. on Linux desktops not supported by AWT
        { ProcessBuilder(XDG_OPEN, file.absolutePath).start().let { _ -> } }
    )
    var error: String? = null
    for (attempt in attempts) {
        error = try {
            attempt()
            return null
        } catch (e: Exception) {
            e.message ?: e.toString()
        }
    }
    return error
}

/**
 * Show [file] in the file manager of the platform: a directory opened, a file selected in its
 * directory (by the platform, else by a file manager of the freedesktop.org `FileManager1` D-Bus
 * interface, e.g. Nautilus or Dolphin), or failing that its directory opened. Returns why it
 * could not be; null if it was.
 */
internal fun showInFileManager(file: File): String? {
    val desktop = if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null
    val directory = if (file.isDirectory) file else file.absoluteFile.parentFile
    val attempts: List<() -> Unit> = listOfNotNull(
        desktop?.takeIf { it -> !file.isDirectory && it.isSupported(Desktop.Action.BROWSE_FILE_DIR) }?.let { it -> { it.browseFileDirectory(file) } },
        { -> showItemByDbus(file) }.takeIf { _ -> !file.isDirectory },
        desktop?.takeIf { it -> it.isSupported(Desktop.Action.OPEN) }?.let { it -> { it.open(directory) } },
        { ProcessBuilder(XDG_OPEN, directory.absolutePath).start().let { _ -> } }
    )
    var error: String? = null
    for (attempt in attempts) {
        error = try {
            attempt()
            return null
        } catch (e: Exception) {
            e.message ?: e.toString()
        }
    }
    return error
}

/** Select [file] in a file manager, by the freedesktop.org `FileManager1` D-Bus interface; throws if there is none. */
private fun showItemByDbus(file: File) {
    val process = ProcessBuilder(
        "dbus-send", "--session", "--print-reply", "--dest=org.freedesktop.FileManager1", "--type=method_call",
        "/org/freedesktop/FileManager1", "org.freedesktop.FileManager1.ShowItems",
        "array:string:${file.absoluteFile.toURI()}", "string:"
    ).redirectErrorStream(true).start()
    val output = process.inputStream.bufferedReader().use { it -> it.readText() }
    check(process.waitFor() == 0) { output.trim() }
}

/** Directory chosen by the user in a dialog titled [title], starting in [startPath]; null if cancelled. */
internal fun chooseDirectory(startPath: String?, title: String): String? {
    val chooser = JFileChooser(startPath?.takeIf { it -> it.isNotBlank() }).apply {
        dialogTitle = title
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
    }
    return when (chooser.showOpenDialog(null)) {
        JFileChooser.APPROVE_OPTION -> chooser.selectedFile.absolutePath
        else -> null
    }
}

// ---- Content ----

@Composable
private fun WorkbenchContent(state: WorkbenchState, scope: CoroutineScope) {
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ToolBar(state, scope)
            HorizontalDivider()
            HorizontalSplitPane(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                first = { LeftPanel(state) },
                second = {
                    TabbedPane(state.tabs, Modifier.fillMaxSize(), onTabClick = { it -> state.revealTab(it) }) {
                        CentredText("Click a class to open it")
                    }
                }
            )
            ConsolePane(state.console, state.isConsoleExpanded, onToggle = { state.isConsoleExpanded = !state.isConsoleExpanded })
            HorizontalDivider()
            StatusBar(state)
        }
    }
}

/**
 * The left panel: tabs for the models (their tree) and the knowledge resources (the trees of the
 * terminologies and the units, see [KnowledgePane]).
 */
@Composable
private fun LeftPanel(state: WorkbenchState) {
    val tabsHeader: @Composable () -> Unit = {
        MiniTabs(LeftPanelTab.entries.map { it -> it.title }, LeftPanelTab.entries.indexOf(state.leftTab), { it -> state.leftTab = LeftPanelTab.entries[it] })
    }
    val kind = state.leftTab.knowledgeKind
    when {
        kind != null -> KnowledgePane(state.knowledge, kind, state.language, Modifier.fillMaxSize().padding(4.dp), header = tabsHeader)
        else -> when (val treeState = state.treeState) {
            null -> Column(Modifier.fillMaxSize().padding(4.dp)) {
                tabsHeader()
                CentredText(if (state.isLoading) "" else "File > Open BMM repository...")
            }
            else -> TreeView(
                state = treeState,
                modifier = Modifier.fillMaxSize().padding(4.dp),
                selectedId = state.selectedItem?.id,
                onSelect = { it ->
                    state.selectedItem = it
                    state.openItem(it)
                },
                contextMenu = { it -> state.treeContextMenu(it.payload) },
                icon = { it -> it.payload?.let { element -> treeIcon(element, state) } },
                header = tabsHeader,
                dragAndDrop = state.treeDragAndDrop
            )
        }
    }
}

/** The choice of the language of the texts shown (e.g. of the terminologies): the default (`en`), or a language of the terminologies. */
@Composable
private fun LanguageSelector(state: WorkbenchState) {
    var isExpanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { isExpanded = true }) {
            Text("Language: ${state.language ?: KnowledgeState.DEFAULT_LANGUAGE} $DROP_DOWN_ARROW", style = MaterialTheme.typography.bodyMedium)
        }
        DropdownMenu(expanded = isExpanded, onDismissRequest = { isExpanded = false }) {
            state.knowledgeLanguages.forEach { language ->
                DropdownMenuItem(text = { Text(language) }, onClick = {
                    isExpanded = false
                    state.setLanguage(language)
                })
            }
        }
    }
}

/** The icon of [element] in the tree of the models: that of a class is marked if it has errors or warnings. */
@Composable
private fun treeIcon(element: Any, state: WorkbenchState): Painter? {
    val painter = BmmIcons.painter(element) ?: return null
    return when (element) {
        is BmmClass -> badged(painter, state.classBadges[element.classPath])
        is BmmPackageContainer -> badged(painter, state.containerBadges[element])
        else -> painter
    }
}

/** The tool bar: the reference model to load, and a search of the classes by name. */
@Composable
private fun ToolBar(state: WorkbenchState, scope: CoroutineScope) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ReferenceModelSelector(state, scope)
        SearchField(
            suggestions = { it -> state.searchClasses(it) },
            label = { it -> it.name },
            detail = { it -> it.packagePath },
            onChoose = { it -> state.selectFound(it) },
            onSubmit = { it -> state.selectClassNamed(it) },
            modifier = Modifier.width(SEARCH_FIELD_WIDTH.dp),
            placeholder = "Find class",
            icon = { it -> BmmIcons.painter(it) }
        )
        Spacer(Modifier.weight(1f))
        LanguageSelector(state)
    }
}

/**
 * A drop down of the reference models of the config, by tag, showing the one shown in the window
 * ([state]); choosing one loads it, or if another window shows it, brings that one to the front.
 */
@Composable
private fun ReferenceModelSelector(state: WorkbenchState, scope: CoroutineScope) {
    var isExpanded by remember { mutableStateOf(false) }
    val models = state.config.referenceModels
    Box {
        OutlinedButton(
            onClick = { isExpanded = true },
            enabled = models.isNotEmpty() && !state.isBusy,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            modifier = Modifier.height(SELECTOR_HEIGHT.dp)
        ) {
            Text("${state.referenceModelTag ?: "Reference model"} $DROP_DOWN_ARROW", style = MaterialTheme.typography.bodyMedium)
        }
        DropdownMenu(expanded = isExpanded, onDismissRequest = { isExpanded = false }, modifier = Modifier.widthIn(min = SELECTOR_MENU_MIN_WIDTH.dp, max = SELECTOR_MENU_MAX_WIDTH.dp)) {
            models.forEach { (tag, path) ->
                val other = state.app.windows.firstOrNull { it -> it.state !== state && it.state.referenceModelTag == tag }
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(if (other != null) "$tag (shown in another window)" else tag, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                path,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    leadingIcon = {
                        Text(
                            when {
                                tag == state.referenceModelTag -> CHECK_MARK
                                other != null -> OTHER_WINDOW_MARK
                                else -> ""
                            },
                            Modifier.width(12.dp)
                        )
                    },
                    onClick = {
                        isExpanded = false
                        when {
                            other != null -> other.toFront()
                            tag != state.referenceModelTag -> state.confirmDiscardingEdits("Open another repository") { scope.launch { state.loadReferenceModel(tag) } }
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun StatusBar(state: WorkbenchState) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (state.isLoading)
            CircularProgressIndicator(Modifier.size(14.dp).padding(end = 4.dp), strokeWidth = 2.dp)
        Text(state.status, style = MaterialTheme.typography.bodySmall)
    }
}

/**
 * [confirmation] asked in a dialog: [onAnswer] is called with true if confirmed, false if cancelled
 * (or closed); [onAlternative], if its alternative (if it has one) is chosen.
 */
@Composable
internal fun ConfirmationDialog(confirmation: Confirmation, onAnswer: (Boolean) -> Unit, onAlternative: () -> Unit = {}) {
    AlertDialog(
        onDismissRequest = { onAnswer(false) },
        confirmButton = { TextButton(onClick = { onAnswer(true) }) { Text(confirmation.confirmLabel) } },
        dismissButton = {
            Row {
                TextButton(onClick = { onAnswer(false) }) { Text("Cancel") }
                confirmation.alternativeLabel?.let { it -> TextButton(onClick = onAlternative) { Text(it) } }
            }
        },
        text = { Text(confirmation.message) }
    )
}

@Composable
internal fun CentredText(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun WorkbenchTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme(), content = content)
}

private const val WINDOW_TITLE: String = "BMM Workbench"
private const val CFG_OPTION: String = "--cfg"
private const val XDG_OPEN: String = "xdg-open"
private const val APP_ICON: String = "/icons/app/splash-logo.png"
private const val SEARCH_FIELD_WIDTH: Int = 320
private const val SELECTOR_HEIGHT: Int = 32
private const val SELECTOR_MENU_MIN_WIDTH: Int = 420
private const val SELECTOR_MENU_MAX_WIDTH: Int = 640
private const val CHECK_MARK: String = "\u2713"
private const val OTHER_WINDOW_MARK: String = "\u2197"
internal const val DROP_DOWN_ARROW: String = "\u25BE"
