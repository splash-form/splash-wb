package org.splashform.wb

import org.splashform.appUtils.SettingsItem
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.MenuBar
import org.splashform.appUtils.AppWindow
import org.splashform.appUtils.AppWindowFrame
import org.splashform.appUtils.DROP_DOWN_ARROW
import org.splashform.appUtils.windowTitle
import org.splashform.terminologyUi.KnowledgeKind
import org.splashform.terminologyUi.KnowledgePane
import org.splashform.terminologyUi.KnowledgeResource
import org.splashform.terminologyUi.KnowledgeState
import org.splashform.terminologyUi.knowledgeTab
import org.splashform.terminologyUi.knowledgeTabId
import org.splashform.workbenchUi.CentredText
import org.splashform.workbenchUi.HorizontalSplitPane
import org.splashform.workbenchUi.MiniTabs
import org.splashform.workbenchUi.TabbedPane
import org.splashform.workbenchUi.TabsState

// ---- State ----

/**
 * The Knowledge Resources window of the application (one for the application), placed and sized
 * as [settings] say: the terminology and units repositories ([knowledge]), the tree of a [kind] on
 * the left, the resources opened in [tabs] on the right, their texts in the [language] of the
 * application.
 */
class KnowledgeWindow(settings: SingleWindowSettings, language: () -> String?) :
    AppWindow(settings.placement, DpSize(SplashWbConfig.KNOWLEDGE_WIDTH.dp, SplashWbConfig.KNOWLEDGE_HEIGHT.dp)) {

    private val language: () -> String? = language

    override val resource: String? = null

    /** The resources opened, each in a tab. */
    val tabs: TabsState = TabsState()

    /** The kind of the resources of the tree shown. */
    var kind: KnowledgeKind by mutableStateOf(KnowledgeKind.TERMINOLOGY)

    /** The terminology and units repositories, their trees and search. */
    val knowledge: KnowledgeState = KnowledgeState { it -> open(it) }

    /** Select the tab of [resource], opening one if there is none. */
    private fun open(resource: KnowledgeResource) {
        val id = knowledgeTabId(resource)
        when {
            tabs.tabs.any { it -> it.id == id } -> tabs.select(id)
            else -> tabs.open(knowledgeTab(knowledge, resource) { language() })
        }
    }

    companion object {
        const val TITLE: String = "Knowledge Resources"
    }
}

// ---- Window ----

/** The Knowledge Resources window of [app], while open. */
@Composable
fun KnowledgeWindowView(app: SplashWbApp, icon: Painter) {
    val window = app.knowledge.window
    AppWindowFrame(
        window,
        windowTitle(KnowledgeWindow.TITLE, null),
        icon,
        onCloseRequest = { app.close(app.knowledge) },
        onFocus = { app.reloadConfig() },
        onShown = {},
        menuBar = {
            MenuBar {
                Menu("File", mnemonic = 'F') {
                    app.newWindowItems(this)
                    Separator()
                    SettingsItem(app)
                    Separator()
                    Item("Reload the terminologies and units") { window.knowledge.reload() }
                    Separator()
                    Item("Close window") { app.close(app.knowledge) }
                    Item("Exit") { app.requestExit() }
                }
                Menu("View", mnemonic = 'V') {
                    KnowledgeKind.entries.forEach { kind ->
                        RadioButtonItem(kind.title, selected = window.kind == kind) { window.kind = kind }
                    }
                }
                app.commonMenus(this)
            }
        }
    ) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    LanguageSelector(app.language, window.knowledge.languages) { it -> app.changeLanguage(it) }
                }
                HorizontalDivider()
                HorizontalSplitPane(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    first = {
                        KnowledgePane(window.knowledge, window.kind, app.language, Modifier.fillMaxSize().padding(4.dp)) {
                            MiniTabs(KnowledgeKind.entries.map { it -> it.title }, KnowledgeKind.entries.indexOf(window.kind), { it -> window.kind = KnowledgeKind.entries[it] })
                        }
                    },
                    second = {
                        TabbedPane(window.tabs, Modifier.fillMaxSize()) {
                            CentredText("Click a resource to open it")
                        }
                    }
                )
            }
        }
    }
}

/**
 * The choice of the language of the texts shown: [language] (null for the default, `en`), among
 * [languages]; [onChoose] the one chosen.
 */
@Composable
private fun LanguageSelector(language: String?, languages: List<String>, onChoose: (String) -> Unit) {
    var isExpanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { isExpanded = true }, enabled = languages.isNotEmpty()) {
            Text("Language: ${language ?: KnowledgeState.DEFAULT_LANGUAGE} $DROP_DOWN_ARROW", style = MaterialTheme.typography.bodyMedium)
        }
        DropdownMenu(expanded = isExpanded, onDismissRequest = { isExpanded = false }) {
            languages.forEach { it ->
                DropdownMenuItem(text = { Text(it) }, onClick = {
                    isExpanded = false
                    onChoose(it)
                })
            }
        }
    }
}
