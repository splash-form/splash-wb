@file:JvmName("ArchetypeWorkbenchGui")

package org.splashform.awbGui

import org.splashform.terminologyUi.KnowledgeKind
import org.splashform.terminologyUi.KnowledgePane
import androidx.compose.foundation.background
import java.awt.Desktop
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.io.File
import org.splashform.archetypeLibrary.ArchLibTemplateOverlay
import org.splashform.archetypeLibrary.ArchLibArchetype
import org.splashform.workbenchUi.TreeItem
import androidx.compose.foundation.ContextMenuItem
import javax.swing.JFileChooser
import kotlinx.coroutines.launch
import org.splashform.bmmCompiler.BmmEnv
import org.jetbrains.skia.Image as SkiaImage
import org.splashform.grammarUtils.Logger
import org.splashform.grammarUtils.LoggerConfig
import org.splashform.workbenchUi.ConsoleFrame
import org.splashform.workbenchUi.MiniTabs
import org.splashform.workbenchUi.HorizontalSplitPane
import org.splashform.workbenchUi.IconImage
import org.splashform.workbenchUi.PlacedWindowEffects
import org.splashform.workbenchUi.SearchField
import org.splashform.workbenchUi.ToolButton
import org.splashform.workbenchUi.TreeView
import org.splashform.workbenchUi.teeLoggerTo

/**
 * Archetype workbench: a desktop (Compose Multiplatform) browser of archetype libraries, each in
 * a window of its own. Usage: `ArchetypeWorkbenchGui [--cfg <config file>] [--bmm-cfg <BMM config
 * file>] [<library name or root directory>]`; the config file is [AwbConfig.DEFAULT_FILE] if not
 * given, and the BMM config file (of the reference models) [BmmEnv.DEFAULT_CONFIG_FILE]. The
 * windows open when the workbench last ended are opened again, and one showing the library given,
 * if not shown by one of those; if none, one showing the current library of the config, if any.
 */
fun main(args: Array<String>) {
    val options = mapOf(CFG_OPTION to optionValue(args, CFG_OPTION), BMM_CFG_OPTION to optionValue(args, BMM_CFG_OPTION))
    val config = AwbConfig(options[CFG_OPTION]?.let { it -> File(it) } ?: AwbConfig.DEFAULT_FILE)
    val bmmConfigFile = options[BMM_CFG_OPTION]?.let { it -> File(it) } ?: BmmEnv.DEFAULT_CONFIG_FILE
    LoggerConfig.autoDetect(config.loggingLevel)
    val optionIndexes = listOf(CFG_OPTION, BMM_CFG_OPTION).map { it -> args.indexOf(it) }.filter { it -> it >= 0 }.flatMap { it -> listOf(it, it + 1) }
    val initialLibrary = args.filterIndexed { i, _ -> i !in optionIndexes }.firstOrNull()
    application {
        val appScope = rememberCoroutineScope()
        val app = remember {
            AwbApp(config, bmmConfigFile, appScope, onExit = { exitApplication() }).also { it ->
                // the log also goes to the consoles of the windows, as well as where it is routed above
                teeLoggerTo { it.windows.map { window -> window.state.console } }
                it.openInitialWindows(initialLibrary)
                config.loadError?.let { error -> Logger.error { "Cannot read the config file ${config.file.path}: $error" } }
            }
        }
        val icon = remember { appIcon() }
        app.windows.forEach { it -> key(it) { AwbWindowView(app, it, icon) } }
    }
}

/** The value of the [option] in [args]; null if none. */
private fun optionValue(args: Array<String>, option: String): String? {
    val index = args.indexOf(option)
    return if (index >= 0) args.getOrNull(index + 1) else null
}

/** The window [awbWindow] of [app]. */
@Composable
private fun AwbWindowView(app: AwbApp, awbWindow: AwbWindow, icon: Painter) {
    val state = awbWindow.state
    Window(
        onCloseRequest = { app.closeWindow(awbWindow) },
        title = awbWindow.libraryName?.let { it -> "$WINDOW_TITLE - $it" } ?: WINDOW_TITLE,
        icon = icon,
        state = awbWindow.windowState
    ) {
        PlacedWindowEffects(awbWindow)
        ReloadConfigOnFocus(app)
        LaunchedEffect(Unit) {
            if (app.config.loadError != null)
                state.isConsoleExpanded = true
            awbWindow.initialLibrary?.let { it -> state.openLibrary(it) }
        }
        AwbMenuBar(app, awbWindow)
        AwbTheme {
            WindowContent(app, state)
        }
    }
    LibraryToolWindows(state, icon)
}

/** The icon of the application (the SPLASH logo), shown by the window manager. */
private fun appIcon(): Painter =
    BitmapPainter(SkiaImage.makeFromEncoded(AwbApp::class.java.getResourceAsStream(APP_ICON)!!.use { it -> it.readBytes() }).toComposeImageBitmap())

// ---- Menus ----

@Composable
private fun FrameWindowScope.AwbMenuBar(app: AwbApp, awbWindow: AwbWindow) {
    val state = awbWindow.state
    MenuBar {
        Menu("File", mnemonic = 'F') {
            Item("New window") { app.openWindow(null) }
            Separator()
            Menu("Open library") {
                app.config.libraries.keys.forEach { name ->
                    Item(name, enabled = !state.isLoading) { openLibrary(app, state, name) }
                }
            }
            Item("Add library...", enabled = !state.isLoading) { addLibrary(app, state) }
            Separator()
            Item("Config...") { editConfig(app, state) }
            Separator()
            Item("Close window") { app.closeWindow(awbWindow) }
            Item("Exit") { app.exit() }
        }
        Menu("View", mnemonic = 'V') {
            LibraryArtefactKind.entries.forEach { kind ->
                RadioButtonItem(kind.title, selected = state.treeKind == kind, enabled = state.library != null) { state.showTree(state.treeMode, kind) }
            }
            Separator()
            LibraryTreeMode.entries.forEach { mode ->
                RadioButtonItem(mode.title, selected = state.treeMode == mode, enabled = state.library != null) { state.showTree(mode) }
            }
            Separator()
            CheckboxItem("Console", checked = state.isConsoleExpanded) { it -> state.isConsoleExpanded = it }
            CheckboxItem("Pin console", checked = state.isConsolePinned) { it -> state.isConsolePinned = it }
        }
        Menu("Library", mnemonic = 'L') {
            Item("Compile", enabled = state.library != null && state.compileProgress == null) { state.compileLibrary(fromScratch = false) }
            Item("Compile from scratch", enabled = state.library != null && state.compileProgress == null) { state.compileLibrary(fromScratch = true) }
            Item("Stop compiling", enabled = state.compileProgress != null) { state.cancelCompile() }
        }
        Menu("Tools", mnemonic = 'T') {
            Item("Export...", enabled = state.library != null) { state.exportTool.open() }
            Item("Reports...", enabled = state.library != null) { state.reportsTool.open() }
            Item("Knowledge graph...", enabled = state.library != null) { state.knowledgeGraphTool.open() }
            // only for a library with ADL 1.4 sources
            if (state.adl14Tool.isAvailable)
                Item("ADL 1.4 conversion...", enabled = !state.isLoading) { state.adl14Tool.open() }
            Separator()
            Item("TODO/FIXME...", enabled = state.library != null) { state.todoTool.open() }
            Item("ADL 1.4 codes...", enabled = state.library != null) { state.adl14CodesTool.open() }
        }
        Menu("Help", mnemonic = 'H') {
            Item("About") { state.isAboutShown = true }
        }
    }
}

/**
 * Show the library [name] in the window of [state], unless shown in another, which is then
 * brought to the front. It is opened in the scope of the application, not of what asked for it,
 * which may be gone meanwhile (e.g. the list of the libraries, once one is opening).
 */
private fun openLibrary(app: AwbApp, state: LibraryState, name: String) {
    when (val other = app.windowShowing(name, except = state)) {
        null -> app.scope.launch { state.openLibrary(name) }
        else -> other.toFront()
    }
}

/**
 * Add the archetype library whose root directory the user chooses to the config of [app] (see
 * [AwbApp.addLibrary]), and open it in the window of [state]; if it is not one that can be
 * added, say why, in a dialog and in the console.
 */
private fun addLibrary(app: AwbApp, state: LibraryState) {
    val start = state.libraryInterface?.rootPath?.let { it -> File(it).parent } ?: System.getProperty("user.home")
    val path = chooseDirectory(start, "Add archetype library") ?: return
    when (val result = app.addLibrary(path)) {
        is LibraryAddition.Added -> openLibrary(app, state, result.name)
        is LibraryAddition.Rejected -> {
            Logger.error { "Cannot add the archetype library: ${result.reason}" }
            state.libraryAdditionError = result.reason
        }
    }
}

/**
 * Open the config file of [app] in the editor of the platform (creating it first if there is
 * none yet), as the BMM workbench does; if it cannot be, say why in the status of [state] and the
 * log. The edits saved there are read again when a window of the workbench is next focused (see
 * [AwbApp.reloadConfigIfChanged]).
 */
private fun editConfig(app: AwbApp, state: LibraryState) {
    val file = app.config.file
    if (!file.isFile)
        app.saveConfig()
    Thread {
        openInEditor(file)?.let { it ->
            state.status = "Cannot open ${file.path}: $it"
            Logger.warn { "Cannot open ${file.path}: $it" }
        }
    }.apply { isDaemon = true }.start()
}

/**
 * Open [file] in the editor of the platform (or failing that, the application it is opened with,
 * or `xdg-open`, e.g. on Linux desktops not supported by AWT). Returns why it could not be; null
 * if it was.
 */
private fun openInEditor(file: File): String? {
    val desktop = if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null
    val attempts: List<() -> Unit> = listOfNotNull(
        desktop?.takeIf { it -> it.isSupported(Desktop.Action.EDIT) }?.let { it -> { it.edit(file) } },
        desktop?.takeIf { it -> it.isSupported(Desktop.Action.OPEN) }?.let { it -> { it.open(file) } },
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

private const val XDG_OPEN: String = "xdg-open"

/**
 * The context menu of the node [item] of the tree of the library of [state]: of an archetype or
 * a template (not a template overlay, which is in its template's file), those of these that it
 * has: Open in file system (its folder in the shredded area, in the file manager), Open ADL2 file
 * (its file in `adl2/`), and Open ADL1.4 (or OET, .t.json) file (the file in `adl14/` it was
 * converted from, in the last conversion of the repository); files in the editor of the platform.
 */
private fun libraryTreeContextMenu(state: LibraryState, item: TreeItem): List<ContextMenuItem> {
    val archetype = item.payload as? ArchLibArchetype ?: return emptyList()
    if (archetype is ArchLibTemplateOverlay) return emptyList()
    // its folder in the shredded area, its adl2/ file, and the file it was converted from (adl14/)
    val shreddedDir = File(archetype.sourcePath).takeIf { it -> it.isDirectory }
    val adl2File = state.libraryInterface?.legacySourceFile(File(archetype.sourcePath), archetype.id)?.takeIf { it -> it.isFile }
    val originalFile = artefactConversion(archetype)?.source
        ?.let { it -> File(File(archetype.library.libraryAccess.rootPath), it) }?.takeIf { it -> it.isFile }
    return listOfNotNull(
        shreddedDir?.let { dir ->
            ContextMenuItem("Open in file system") {
                state.status = openFolder(dir)?.let { it -> "${dir.path} not opened: $it" } ?: "Opened ${dir.path}"
            }
        },
        adl2File?.let { file -> ContextMenuItem("Open ADL2 file") { state.status = openFile(file) } },
        originalFile?.let { file -> ContextMenuItem("Open ${originalFileKind(file)} file") { state.status = openFile(file) } }
    )
}

/** The kind of the original source [file] of an artefact, by its extension: ADL 1.4, OET, .t.json. */
private fun originalFileKind(file: File): String =
    when {
        file.name.endsWith(".t.json") -> ".t.json"
        file.extension == "oet" -> "OET"
        else -> "ADL1.4"
    }

/** Open [file] in the editor of the platform; the status to show. */
private fun openFile(file: File): String = openInEditor(file)?.let { it -> "${file.path} not opened: $it" } ?: "Opened ${file.path}"

/** Open the folder [dir] in the file manager of the platform (or failing that, by `xdg-open`). Returns why it could not be; null if it was. */
private fun openFolder(dir: File): String? {
    val desktop = if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null
    val attempts: List<() -> Unit> = listOfNotNull(
        desktop?.takeIf { it -> it.isSupported(Desktop.Action.OPEN) }?.let { it -> { it.open(dir.absoluteFile) } },
        { ProcessBuilder(XDG_OPEN, dir.absolutePath).start().let { _ -> } }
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


/** Directory chosen by the user in a dialog titled [title], starting in [startPath]; null if cancelled. */
private fun chooseDirectory(startPath: String?, title: String): String? {
    val chooser = JFileChooser(startPath?.takeIf { it -> it.isNotBlank() }).apply {
        dialogTitle = title
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
    }
    return when (chooser.showOpenDialog(null)) {
        JFileChooser.APPROVE_OPTION -> chooser.selectedFile.absolutePath
        else -> null
    }
}

/** Why the library chosen could not be added (see [addLibrary]), if any, until dismissed. */
@Composable
private fun LibraryAdditionErrorDialog(state: LibraryState) {
    val error = state.libraryAdditionError ?: return
    AlertDialog(
        onDismissRequest = { state.libraryAdditionError = null },
        confirmButton = { TextButton(onClick = { state.libraryAdditionError = null }) { Text("OK") } },
        title = { Text("Cannot add the library") },
        text = { Text(error) }
    )
}

/** The About dialog (Help > About), while shown. */
@Composable
private fun AboutDialog(state: LibraryState) {
    if (!state.isAboutShown) return
    val logo = remember { appIcon() }
    AlertDialog(
        onDismissRequest = { state.isAboutShown = false },
        confirmButton = { TextButton(onClick = { state.isAboutShown = false }) { Text("OK") } },
        icon = { Image(logo, contentDescription = "SPLASH logo", modifier = Modifier.size(ABOUT_LOGO_SIZE.dp)) },
        title = { Text(ABOUT_TITLE) },
        text = { Text(ABOUT_TEXT) }
    )
}

/** Read the config file of [app] again whenever the window is focused, if it was changed meanwhile. */
@Composable
private fun FrameWindowScope.ReloadConfigOnFocus(app: AwbApp) {
    DisposableEffect(window) {
        val listener = object : WindowAdapter() {
            override fun windowGainedFocus(e: WindowEvent?) {
                app.reloadConfigIfChanged()
            }
        }
        window.addWindowFocusListener(listener)
        onDispose { window.removeWindowFocusListener(listener) }
    }
}

// ---- Content ----

@Composable
private fun WindowContent(app: AwbApp, state: LibraryState) {
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ConsoleFrame(
                state.console,
                state.isConsoleExpanded,
                onToggle = { state.isConsoleExpanded = !state.isConsoleExpanded },
                pinned = state.isConsolePinned,
                onPinToggle = { state.isConsolePinned = !state.isConsolePinned },
                modifier = Modifier.weight(1f)
            ) {
                HorizontalSplitPane(
                    modifier = Modifier.fillMaxSize(),
                    initialFirstWidth = TREE_WIDTH.dp,
                    first = { LibraryPanel(app, state) },
                    second = {
                        Column(Modifier.fillMaxSize()) {
                            ArchetypesToolBar(state) {
                                state.treeSearch?.let { it -> TreeSearch(state, it, Modifier.width(SEARCH_WIDTH.dp)) }
                            }
                            HorizontalDivider()
                            ArchetypeTabsPane(state, Modifier.fillMaxSize())
                        }
                    }
                )
            }
            HorizontalDivider()
            StatusBar(state)
        }
        LibraryAdditionErrorDialog(state)
        AboutDialog(state)
    }
}

/**
 * The tree of the library of [state], with the choice of the library over it, and the
 * progress of its compile under it; if no library is shown, the libraries that can be opened.
 */
@Composable
private fun LibraryPanel(app: AwbApp, state: LibraryState) {
    val treeState = state.treeState
    Column(Modifier.fillMaxSize().padding(4.dp)) {
        when {
            treeState != null -> {
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    LibrarySelector(app, state)
                }
                when (val kind = state.knowledgeKind) {
                    // the trees of the knowledge resources (terminologies, units)
                    null -> TreeView(
                        state = treeState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        selectedId = state.selectedId,
                        onSelect = { it -> state.select(it) },
                        contextMenu = { it -> libraryTreeContextMenu(state, it) },
                        icon = { it ->
                            // shown afresh as the library is compiled
                            state.compileRevision
                            libraryTreeIcon(it)
                        },
                        toolBarEnd = { TreeModeToggle(state) },
                        header = { TreeKindTabs(state) }
                    )
                    else -> KnowledgePane(state.knowledge, kind, state.language, Modifier.weight(1f).fillMaxWidth(), header = { TreeKindTabs(state) })
                }
                state.compileProgress?.let { it -> CompileProgressBar(it) }
            }
            state.isLoading -> CentredText("")
            else -> LibraryChoice(app, state, Modifier.weight(1f))
        }
    }
}

/**
 * The search of the nodes of the tree of the library of [state] (see [LibraryTreeSearch]): the
 * node chosen among those matching is selected and scrolled to; Enter selects the first one.
 */
@Composable
private fun TreeSearch(state: LibraryState, search: LibraryTreeSearch, modifier: Modifier = Modifier) {
    SearchField(
        suggestions = { it -> search.matches(it) },
        label = { it -> LibraryTreeSearch.searchText(it.last()) },
        onChoose = { it -> state.reveal(it) },
        onSubmit = { it ->
            val path = search.matches(it, limit = 1).firstOrNull()
            path?.let { found -> state.reveal(found) }
            path != null
        },
        modifier = modifier,
        placeholder = "Find (text or regex)",
        minChars = 1,
        icon = { it -> libraryTreeIcon(it.last()) }
    )
}

/**
 * A drop down of the archetype libraries of the config, by name, showing the one shown in the
 * window of [state]; choosing one opens it in the window, or if another window shows it, brings
 * that one to the front.
 */
@Composable
private fun LibrarySelector(app: AwbApp, state: LibraryState) {
    var isExpanded by remember { mutableStateOf(false) }
    val libraries = app.config.libraries
    Box {
        OutlinedButton(
            onClick = { isExpanded = true },
            enabled = libraries.isNotEmpty() && !state.isLoading,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
            modifier = Modifier.height(SELECTOR_HEIGHT.dp).widthIn(max = SELECTOR_MAX_WIDTH.dp)
        ) {
            Text(
                "${state.libraryName ?: "Library"} $DROP_DOWN_ARROW",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        DropdownMenu(
            expanded = isExpanded,
            onDismissRequest = { isExpanded = false },
            modifier = Modifier.widthIn(min = SELECTOR_MENU_MIN_WIDTH.dp, max = SELECTOR_MENU_MAX_WIDTH.dp)
        ) {
            libraries.forEach { (name, path) ->
                val other = app.windowShowing(name, except = state)
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(if (other != null) "$name (shown in another window)" else name, style = MaterialTheme.typography.bodyMedium)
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
                                name == state.libraryName -> CHECK_MARK
                                other != null -> OTHER_WINDOW_MARK
                                else -> ""
                            },
                            Modifier.width(12.dp)
                        )
                    },
                    onClick = {
                        isExpanded = false
                        if (name != state.libraryName)
                            openLibrary(app, state, name)
                    }
                )
            }
        }
    }
}

/** The tabs choosing the kind of the artefacts of the tree of the library of [state], each with their number. */
@Composable
private fun TreeKindTabs(state: LibraryState) {
    val library = state.library ?: return
    val kinds = LibraryArtefactKind.entries
    // then the knowledge resources
    val knowledgeKinds = KnowledgeKind.entries
    MiniTabs(
        titles = kinds.map { it -> "${it.title}(${it.count(library)})" } + knowledgeKinds.map { it -> it.title },
        selectedIndex = state.knowledgeKind?.let { it -> kinds.size + knowledgeKinds.indexOf(it) } ?: kinds.indexOf(state.treeKind),
        onSelect = { it ->
            when {
                it < kinds.size -> {
                    state.knowledgeKind = null
                    state.showTree(state.treeMode, kinds[it])
                }
                else -> state.knowledgeKind = knowledgeKinds[it - kinds.size]
            }
        }
    )
}

/** The button switching between the trees of the library of [state], showing the icon of the one shown. */
@Composable
private fun TreeModeToggle(state: LibraryState) {
    val isSemantic = state.treeMode == LibraryTreeMode.SEMANTIC
    ToolButton(
        AwbIcons.tool(if (isSemantic) "archetype_catalog" else "file_system"),
        "${state.treeMode.title} (click to show ${if (isSemantic) "by file" else "by RM class"})"
    ) { state.toggleTreeMode() }
}

/** The progress of the compile of a library. */
@Composable
private fun CompileProgressBar(progress: CompileProgress) {
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        HorizontalDivider()
        Text(
            "Compiling ${progress.done} / ${progress.total}",
            Modifier.padding(vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall
        )
        LinearProgressIndicator(
            progress = { if (progress.total > 0) progress.done.toFloat() / progress.total else 0f },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** The libraries of the config, to open one in the window of [state], or to add one. */
@Composable
private fun LibraryChoice(app: AwbApp, state: LibraryState, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(8.dp)) {
        Text("Open a library:", Modifier.padding(bottom = 4.dp), fontWeight = FontWeight.SemiBold)
        app.config.libraries.forEach { (name, path) ->
            TextButton(onClick = { openLibrary(app, state, name) }) {
                Column {
                    Text(name)
                    Text(path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        OutlinedButton(onClick = { addLibrary(app, state) }, Modifier.padding(top = 8.dp)) {
            Text("Add library...")
        }
    }
}

@Composable
private fun StatusBar(state: LibraryState) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (state.isLoading)
            CircularProgressIndicator(Modifier.size(14.dp).padding(end = 4.dp), strokeWidth = 2.dp)
        Text(state.status, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun AwbTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme(), content = content)
}

private const val WINDOW_TITLE: String = "Archetype Workbench"

/** The title and text of the About dialog, with the SPLASH logo of [ABOUT_LOGO_SIZE] dp. */
private const val ABOUT_TITLE: String = "SPLASH Workbench"
private const val ABOUT_TEXT: String = "A modelling tool for working with archetypes, templates, and terminology.\n\n(c) 2025- Ars Semantica, UK"
private const val ABOUT_LOGO_SIZE: Int = 96
private const val SELECTOR_HEIGHT: Int = 30
private const val SEARCH_WIDTH: Int = 360
private const val SELECTOR_MAX_WIDTH: Int = 360
private const val SELECTOR_MENU_MIN_WIDTH: Int = 480
private const val SELECTOR_MENU_MAX_WIDTH: Int = 640
private const val DROP_DOWN_ARROW: String = "\u25BE"
private const val CHECK_MARK: String = "\u2713"
private const val OTHER_WINDOW_MARK: String = "\u2197"
private const val APP_ICON: String = "/icons/app/splash-logo.png"
private const val CFG_OPTION: String = "--cfg"
private const val BMM_CFG_OPTION: String = "--bmm-cfg"
private const val TREE_WIDTH: Int = 380
