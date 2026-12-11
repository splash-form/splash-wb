@file:JvmName("SplashWorkBench")

package org.splashform.wb

import org.splashform.appUtils.SettingsItem
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.application
import java.io.File
import org.splashform.appUtils.AboutWindow
import org.splashform.appUtils.AppWindowFrame
import org.splashform.appUtils.Confirmation
import org.splashform.appUtils.ConfirmationDialog
import org.splashform.appUtils.MessageDialog
import org.splashform.appUtils.PRODUCT_NAME
import org.splashform.appUtils.Platform
import org.splashform.awbGui.LibraryWindows
import org.splashform.bmmWorkbench.ModelWindows
import org.splashform.grammarUtils.LoggerConfig
import org.splashform.grammarUtils.config.SplashConfig
import org.splashform.terminology.TerminologyEnv
import org.splashform.terminologyUi.KnowledgeKind
import org.splashform.workbenchUi.TooltipBox
import org.splashform.workbenchUi.teeLoggerTo

/**
 * The SPLASH WorkBench: the desktop application of the SPLASH tools. Usage:
 * `SplashWorkBench [--cfg <config file>]`, the config file being that of the SPLASH tools,
 * `~/.config/splash/splash-wb.cfg.json` ([SplashConfig]), if not given. The windows
 * open when the application last ended are opened again; if there were none, the Home window.
 */
fun main(args: Array<String>) {
    val configFile = optionValue(args, CFG_OPTION)?.let { it -> File(it) } ?: SplashWbConfig.DEFAULT_FILE
    val config = SplashWbConfig(configFile)
    LoggerConfig.autoDetect(config.loggingLevel)
    application {
        val appScope = rememberCoroutineScope()
        val app = remember {
            SplashWbApp(config, appScope, onExit = { exitApplication() }).also { it ->
                // the log also goes to the consoles of the windows, as well as where it is routed above
                teeLoggerTo { it.consoles }
                it.openInitialWindows()
            }
        }
        val icon = remember { Platform.appIcon() }
        ModelWindows(app.models, icon)
        LibraryWindows(app.libraries, icon)
        if (app.home.isOpen)
            HomeWindowView(app, icon)
        if (app.knowledge.isOpen)
            KnowledgeWindowView(app, icon)
        if (app.isAboutShown)
            AboutWindow { app.isAboutShown = false }
    }
}

/** The value of the [option] in [args]; null if none. */
private fun optionValue(args: Array<String>, option: String): String? {
    val index = args.indexOf(option)
    return if (index >= 0) args.getOrNull(index + 1) else null
}

// ---- Home ----

/**
 * The Home window of [app]: the reference models, the archetype libraries and the knowledge
 * resources, to open in windows, each with a button to open its directory in the file manager; the
 * reference models and libraries can be forgotten (removed from the config, their files not
 * changed), once confirmed. The window is as high as its
 * contents, within the screen (see [HomeWindow.fitToContents]), the lists scrolling together if
 * they do not fit; fitted again when they change.
 */
@Composable
private fun HomeWindowView(app: SplashWbApp, icon: Painter) {
    // the forgetting to confirm; and the message (title and text) to show, e.g. why something could not be done
    var forgetting: Confirmation? by remember { mutableStateOf(null) }
    var message: Pair<String, String>? by remember { mutableStateOf(null) }
    fun confirmForget(what: String, name: String, path: String, forget: (String) -> String?) {
        forgetting = Confirmation(
            "Forget the $what $name?\n\nIt is removed from the $PRODUCT_NAME (its config file). Its files, at $path, are not changed.",
            "Forget",
            { forget(name)?.let { it -> message = "Cannot forget" to it } }
        )
    }
    fun openInFileSystem(path: String) {
        val directory = File(path)
        val problem = if (directory.isDirectory) Platform.showInFileManager(directory) else "$path is not a directory."
        problem?.let { it -> message = "Cannot open in the file system" to it }
    }
    AppWindowFrame(
        app.home.window,
        PRODUCT_NAME,
        icon,
        onCloseRequest = { app.close(app.home) },
        onFocus = { app.reloadConfig() },
        onShown = {},
        menuBar = {
            MenuBar {
                Menu("File", mnemonic = 'F') {
                    app.newWindowItems(this)
                    Separator()
                    SettingsItem(app)
                    Separator()
                    Item("Close window") { app.close(app.home) }
                    Item("Exit") { app.requestExit() }
                }
                app.commonMenus(this)
            }
        }
    ) {
        val home = app.home.window
        val density = LocalDensity.current
        LaunchedEffect(home.listsHeight) { home.fitToContents() }
        Surface(Modifier.fillMaxSize().onSizeChanged { it -> home.contentHeight = it.height / density.density }) {
            Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    val logo = remember { Platform.appIcon() }
                    Image(logo, contentDescription = "SPLASH logo", modifier = Modifier.size(LOGO_SIZE.dp))
                    Text(PRODUCT_NAME, style = MaterialTheme.typography.headlineMedium)
                }
                HorizontalDivider()
                val listsScroll = rememberScrollState()
                Box(Modifier.weight(1f).fillMaxWidth().onSizeChanged { it -> home.listsViewportHeight = it.height / density.density }) {
                    Row(
                        Modifier.fillMaxWidth().verticalScroll(listsScroll).padding(end = SCROLLBAR_SPACE.dp)
                            .onSizeChanged { it -> home.listsHeight = it.height / density.density },
                        horizontalArrangement = Arrangement.spacedBy(24.dp)
                    ) {
                        HomeList(
                            "Reference Models",
                            app.models.config.referenceModels.toList(),
                            "No reference models in ${app.models.config.file.path}",
                            Modifier.weight(1f),
                            onOpenInFileSystem = { it -> openInFileSystem(it) },
                            onForget = { name, path -> confirmForget("reference model", name, path) { it -> app.models.forgetReferenceModel(it) } }
                        ) { it -> app.models.showReferenceModel(it) }
                        HomeList(
                            "Archetype Libraries",
                            app.libraries.config.libraries.toList(),
                            "No archetype libraries in ${app.libraries.config.file.path}",
                            Modifier.weight(1f),
                            onOpenInFileSystem = { it -> openInFileSystem(it) },
                            onForget = { name, path -> confirmForget("archetype library", name, path) { it -> app.libraries.forgetLibrary(it) } }
                        ) { it -> app.libraries.openWindow(it) }
                        HomeList(
                            KnowledgeWindow.TITLE,
                            listOf(
                                KnowledgeKind.TERMINOLOGY.title to TerminologyEnv.terminologyDir.path,
                                KnowledgeKind.UNITS.title to TerminologyEnv.unitsDir.path
                            ),
                            "",
                            Modifier.weight(1f),
                            onOpenInFileSystem = { it -> openInFileSystem(it) }
                        ) { it -> app.showKnowledge(KnowledgeKind.entries.first { kind -> kind.title == it }) }
                    }
                    VerticalScrollbar(rememberScrollbarAdapter(listsScroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight(), style = homeScrollbarStyle())
                }
                HorizontalDivider()
                // shown on every startup unless ticked; Window > Home shows it at any time
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = !app.showHomeOnStartup, onCheckedChange = { it -> app.changeShowHomeOnStartup(!it) })
                    Text(
                        "Don't show again",
                        Modifier.clickable { app.changeShowHomeOnStartup(!app.showHomeOnStartup) },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            forgetting?.let { it ->
                ConfirmationDialog(it, onAnswer = { confirmed ->
                    forgetting = null
                    if (confirmed)
                        it.action()
                })
            }
            message?.let { (title, text) -> MessageDialog(title, text) { message = null } }
        }
    }
}

/**
 * A list titled [title] of [items] (name and path), each opened by [onOpen] on a click, and with
 * buttons: Open in file system, calling [onOpenInFileSystem] with its path (shown as its
 * tooltip), and Forget, calling [onForget] with its name and path, if not null; [emptyText] if none.
 */
@Composable
private fun HomeList(
    title: String,
    items: List<Pair<String, String>>,
    emptyText: String,
    modifier: Modifier,
    onOpenInFileSystem: (String) -> Unit,
    onForget: ((String, String) -> Unit)? = null,
    onOpen: (String) -> Unit
) {
    // each item a group (name, path, buttons), the groups further apart
    Column(modifier, verticalArrangement = Arrangement.spacedBy(ITEM_SPACING.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (items.isEmpty())
            Text(emptyText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        items.forEach { (name, path) ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Column(Modifier.fillMaxWidth().clickable { onOpen(name) }.padding(vertical = 4.dp)) {
                    Text(name, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
                    Text(path, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TooltipBox(File(path).absolutePath) {
                        HomeItemButton("Open in file system") { onOpenInFileSystem(path) }
                    }
                    onForget?.let { it -> HomeItemButton("Forget") { it(name, path) } }
                }
            }
        }
    }
}

/** The style of the scroll bar of the lists of the Home window: in the colours of the theme, so seen on dark backgrounds too. */
@Composable
private fun homeScrollbarStyle(): ScrollbarStyle {
    val colour = MaterialTheme.colorScheme.onSurface
    return ScrollbarStyle(
        minimalHeight = 24.dp,
        thickness = 8.dp,
        shape = RoundedCornerShape(4.dp),
        hoverDurationMillis = 300,
        unhoverColor = colour.copy(alpha = 0.3f),
        hoverColor = colour.copy(alpha = 0.6f)
    )
}

/** A small button of an item of a list of the Home window, labelled [label]. */
@Composable
private fun HomeItemButton(label: String, onClick: () -> Unit) {
    OutlinedButton(onClick, Modifier.height(ITEM_BUTTON_HEIGHT.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

private const val CFG_OPTION: String = "--cfg"
private const val LOGO_SIZE: Int = 56
private const val ITEM_BUTTON_HEIGHT: Int = 26

/** The space between the items of the lists of the Home window. */
private const val ITEM_SPACING: Int = 16

/** The space at the right of the lists of the Home window, for their scroll bar. */
private const val SCROLLBAR_SPACE: Int = 12
