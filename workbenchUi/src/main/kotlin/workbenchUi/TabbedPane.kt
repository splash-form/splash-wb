package org.splashform.workbenchUi

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

/**
 * A tab of a [TabbedPane]: [id] is unique among the tabs; [icon], if set, gives the icon shown
 * before the [title]; [tooltip], if set, is shown when the cursor rests on the tab; [content]
 * draws its page; [payload] is any state of its owner's to keep with it.
 */
class Tab(
    id: String,
    title: String,
    payload: Any? = null,
    icon: (@Composable () -> Painter?)? = null,
    tooltip: String? = null,
    content: @Composable () -> Unit
) {

    val id: String = id

    val title: String = title

    val payload: Any? = payload

    val icon: (@Composable () -> Painter?)? = icon

    val tooltip: String? = tooltip

    val content: @Composable () -> Unit = content
}

/** The tabs of a [TabbedPane], and which one is selected. */
class TabsState {

    val tabs: MutableList<Tab> = mutableStateListOf()

    var selectedId: String? by mutableStateOf(null)
        private set

    val selected: Tab?
        get() = tabs.firstOrNull { it -> it.id == selectedId }

    /** Open [tab], or the tab with the same id if there is one already, and select it. */
    fun open(tab: Tab) {
        if (tabs.none { it -> it.id == tab.id })
            tabs.add(tab)
        selectedId = tab.id
    }

    /**
     * Replace the tab with [id] by [tab], in the same place, and select it; any other tab with
     * the id of [tab] is closed. If there is no tab with [id], just [open] [tab].
     */
    fun replace(id: String, tab: Tab) {
        val index = tabs.indexOfFirst { it -> it.id == id }
        when {
            index < 0 -> open(tab)
            else -> {
                tabs[index] = tab
                tabs.removeAll { it -> it.id == tab.id && it !== tab }
                selectedId = tab.id
            }
        }
    }

    fun select(id: String) {
        selectedId = id
    }

    /** Close the tab with [id]; if it was selected, select its neighbour. */
    fun close(id: String) {
        val index = tabs.indexOfFirst { it -> it.id == id }
        if (index >= 0) {
            tabs.removeAt(index)
            if (selectedId == id)
                selectedId = tabs.getOrNull(minOf(index, tabs.size - 1))?.id
        }
    }

    fun closeAll() {
        tabs.clear()
        selectedId = null
    }
}

/**
 * A strip of tabs over the page of the selected one, each with a close button if [closable];
 * [placeholder] is drawn if there are no tabs. A click on a tab selects it, then calls
 * [onTabClick] with it (even if it was selected already). The page of a tab is composed afresh each time it
 * is shown: whatever is to be kept while another tab is shown is to be kept in the tab's
 * [Tab.payload] or [Tab.content].
 */
@Composable
fun TabbedPane(
    state: TabsState,
    modifier: Modifier = Modifier,
    closable: Boolean = true,
    onTabClick: (Tab) -> Unit = { _ -> },
    placeholder: @Composable () -> Unit = {}
) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            state.tabs.forEach { tab ->
                val isSelected = tab.id == state.selectedId
                val textColour = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                WithTooltip(tab.tooltip) {
                    Column(
                        Modifier
                            .width(IntrinsicSize.Max)
                            .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                            .clickable {
                                state.select(tab.id)
                                onTabClick(tab)
                            }
                    ) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            tab.icon?.invoke()?.let { it -> IconImage(it, Modifier.padding(end = 6.dp)) }
                            Text(
                                tab.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = textColour,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                style = MaterialTheme.typography.labelLarge
                            )
                            if (closable)
                                Text(
                                    CLOSE_SYMBOL,
                                    modifier = Modifier.padding(start = 8.dp).clickable { state.close(tab.id) },
                                    color = textColour,
                                    style = MaterialTheme.typography.labelLarge
                                )
                        }
                        // indicator under the selected tab
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(SELECTED_INDICATOR_HEIGHT.dp)
                                .background(if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                        )
                    }
                }
                Box(Modifier.width(1.dp).height(1.dp))
            }
        }
        HorizontalDivider()
        Box(Modifier.fillMaxSize()) {
            when (val selected = state.selected) {
                null -> placeholder()
                // each tab's page is composed afresh, so that what it remembers is its own, not
                // that of the page shown before
                else -> key(selected.id) { selected.content() }
            }
        }
    }
}

/** [content], with [tooltip] shown when the cursor rests on it, if not null. */
// TooltipArea is experimental in Compose Desktop (but long stable in use)
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WithTooltip(tooltip: String?, content: @Composable () -> Unit) {
    when (tooltip) {
        null -> content()
        else -> TooltipArea(
            tooltip = {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shadowElevation = 4.dp
                ) {
                    Text(tooltip, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall)
                }
            },
            delayMillis = TAB_TOOLTIP_DELAY_MILLIS,
            tooltipPlacement = TooltipPlacement.CursorPoint(offset = DpOffset(0.dp, 16.dp))
        ) {
            content()
        }
    }
}

private const val TAB_TOOLTIP_DELAY_MILLIS: Int = 600
private const val CLOSE_SYMBOL: String = "✕"
private const val SELECTED_INDICATOR_HEIGHT: Int = 3

// ---- Mini tabs ----

/**
 * A strip of small tabs, of [titles], with the one at [selectedIndex] marked as selected; a click
 * on a tab calls [onSelect] with its index. For a choice between a few views of the same pane
 * (e.g. the trees of a [TreeView], in its header), unlike [TabbedPane], which has the pages of its tabs.
 */
@Composable
fun MiniTabs(titles: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.Bottom) {
            titles.forEachIndexed { index, title ->
                val isSelected = index == selectedIndex
                Column(Modifier.width(IntrinsicSize.Max).clickable { onSelect(index) }) {
                    Text(
                        title,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        maxLines = 1,
                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        style = MaterialTheme.typography.labelMedium
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(MINI_TAB_INDICATOR_HEIGHT.dp)
                            .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    }
}

private const val MINI_TAB_INDICATOR_HEIGHT: Int = 2

// ---- Sub-tabs ----

/**
 * The state of sub-tabs, with ids and titles [idsAndTitles], whose pages are drawn by the page of
 * the tab holding them (see [SubTabbedPane]); the first selected.
 */
fun subTabs(idsAndTitles: List<Pair<String, String>>): TabsState =
    TabsState().also { tabs ->
        idsAndTitles.forEach { (id, title) -> tabs.open(Tab(id, title) {}) }
        idsAndTitles.firstOrNull()?.let { (id, _) -> tabs.select(id) }
    }

/** The strip of sub-tabs [tabs] (as [ToggleChip]s), over the [page] of the one selected (by its id). */
@Composable
fun SubTabbedPane(tabs: TabsState, page: @Composable (String) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            tabs.tabs.forEach { tab ->
                ToggleChip(tab.title, tab.id == tabs.selectedId) { tabs.select(tab.id) }
            }
        }
        HorizontalDivider()
        tabs.selectedId?.let { it -> Box(Modifier.fillMaxSize()) { page(it) } }
    }
}
