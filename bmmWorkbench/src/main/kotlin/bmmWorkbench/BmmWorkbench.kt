@file:JvmName("BmmWorkbench")

package org.splashform.bmmWorkbench

import org.splashform.appUtils.DROP_DOWN_ARROW
import org.splashform.appUtils.ResourceSelector
import org.splashform.appUtils.ResourceChoice
import org.splashform.appUtils.AppWindowFrame
import org.splashform.appUtils.windowTitle
import org.splashform.appUtils.StatusBar
import org.splashform.appUtils.Platform
import org.splashform.appUtils.ConfirmationDialog
import org.splashform.workbenchUi.CentredText
import androidx.compose.foundation.layout.Spacer
import org.splashform.workbenchUi.MiniTabs
import org.splashform.terminologyUi.KnowledgeState
import org.splashform.terminologyUi.KnowledgePane
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.application
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.splashform.bmmModel.metaModel.metaClass.BmmClass
import org.splashform.bmmModel.metaModel.model.BmmPackageContainer
import org.splashform.bmmUi.BmmIcons
import org.splashform.grammarUtils.Logger
import org.splashform.grammarUtils.LoggerConfig
import org.splashform.workbenchUi.ConsolePane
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
        val icon = remember { Platform.appIcon() }
        app.windows.forEach { it -> key(it) { WorkbenchWindowView(app, it, icon) } }
        PublishWindow(app.publishState, icon)
    }
}

/** The window [workbenchWindow] of [app]. */
@Composable
private fun WorkbenchWindowView(app: WorkbenchApp, workbenchWindow: WorkbenchWindow, icon: Painter) {
    val state = workbenchWindow.state
    val scope = rememberCoroutineScope()
    AppWindowFrame(
        workbenchWindow,
        windowTitle(WINDOW_TITLE, state.referenceModelTag),
        icon,
        onCloseRequest = { closeWindow(app, workbenchWindow) },
        onFocus = {
            app.focusedWindow = workbenchWindow
            app.reloadConfigIfChanged()
        },
        onShown = {
            if (app.config.loadError != null)
                state.isConsoleExpanded = true
            workbenchWindow.initialPath?.let { it -> state.loadRepository(it) }
        },
        menuBar = { WorkbenchMenuBar(app, workbenchWindow, scope) }
    ) {
        WorkbenchContent(state, scope)
        state.movingClass?.let { it -> MoveClassDialog(state, it) }
        state.confirmation?.let { it -> ConfirmationDialog(it, onAnswer = { answer -> state.answerConfirmation(answer) }, onAlternative = { state.answerAlternative() }) }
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
                    Platform.chooseDirectory(state.repositoryPath, "Open BMM repository")?.let { it -> scope.launch { state.loadRepository(it) } }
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
            StatusBar(state.status, state.isLoading)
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
    val choices = state.config.referenceModels.map { (tag, path) ->
        ResourceChoice(tag, path, tag == state.referenceModelTag, state.app.windows.any { it -> it.state !== state && it.state.referenceModelTag == tag })
    }
    ResourceSelector(choices, "Reference model", enabled = !state.isBusy) { choice ->
        val other = state.app.windows.firstOrNull { it -> it.state !== state && it.state.referenceModelTag == choice.name }
        when {
            other != null -> other.toFront()
            !choice.isShown -> state.confirmDiscardingEdits("Open another repository") { scope.launch { state.loadReferenceModel(choice.name) } }
        }
    }
}

private const val WINDOW_TITLE: String = "BMM Workbench"
private const val CFG_OPTION: String = "--cfg"
private const val SEARCH_FIELD_WIDTH: Int = 320
