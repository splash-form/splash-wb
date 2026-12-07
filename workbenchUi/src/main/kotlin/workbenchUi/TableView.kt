package org.splashform.workbenchUi

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.ui.unit.DpOffset
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp

/**
 * A column of a [TableView] of rows of type [T]: [title] heads it; [weight] is its share of the
 * width; [text] is the text of its cell in a row; if [onClick] is set, the cells are links
 * calling it with their row; [contextMenu], if set, gives the menu shown on a right click on a
 * cell (if not empty); [icon], if set, gives the icon shown before the text of a cell (if not
 * null); [monospace] shows the cells in a monospace font; [markdown] renders their text as
 * Markdown (see [MarkdownText]); [tooltip], if set, gives a text (Markdown) shown when the
 * cursor rests on a cell for [TOOLTIP_DELAY_MILLIS] (if not empty); [links], if set, gives the
 * text of a cell in parts, some of which may be links (see [linkedText]), instead of [text];
 * [italic], if set, tells if the text of a cell is in italics.
 */
class TableColumn<T>(
    title: String,
    weight: Float,
    monospace: Boolean = false,
    onClick: ((T) -> Unit)? = null,
    contextMenu: ((T) -> List<ContextMenuItem>)? = null,
    icon: (@Composable (T) -> Painter?)? = null,
    markdown: Boolean = false,
    tooltip: ((T) -> String)? = null,
    links: ((T) -> List<TextPart>)? = null,
    italic: ((T) -> Boolean)? = null,
    text: (T) -> String
) {
    val title: String = title

    val weight: Float = weight

    val monospace: Boolean = monospace

    val onClick: ((T) -> Unit)? = onClick

    val contextMenu: ((T) -> List<ContextMenuItem>)? = contextMenu

    val icon: (@Composable (T) -> Painter?)? = icon

    val markdown: Boolean = markdown

    val tooltip: ((T) -> String)? = tooltip

    val links: ((T) -> List<TextPart>)? = links

    val italic: ((T) -> Boolean)? = italic

    val text: (T) -> String = text
}

/**
 * A virtualised table of [rows] in [columns], with a fixed header. The text of the cells can be
 * selected and copied, except in cells with a context menu. [footer], if set, adds items after
 * the rows, scrolled with them (e.g. a section related to the table). [highlighted], if one of
 * the rows, is highlighted and scrolled to (e.g. a row found by a search).
 */
@Composable
fun <T> TableView(rows: List<T>, columns: List<TableColumn<T>>, modifier: Modifier = Modifier, footer: (LazyListScope.() -> Unit)? = null,
                  highlighted: T? = null) {
    val listState = rememberLazyListState()
    LaunchedEffect(highlighted, rows) {
        val index = if (highlighted == null) -1 else rows.indexOf(highlighted)
        if (index >= 0)
            listState.scrollToItem(maxOf(0, index - HIGHLIGHT_CONTEXT_ROWS))
    }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(end = SCROLLBAR_SPACE.dp, bottom = 4.dp)) {
            columns.forEach { it ->
                Text(
                    it.title,
                    modifier = Modifier.weight(it.weight).padding(horizontal = CELL_PADDING.dp),
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
        HorizontalDivider()
        Box(Modifier.fillMaxSize()) {
            SelectionContainer {
                LazyColumn(Modifier.fillMaxSize().padding(end = SCROLLBAR_SPACE.dp), state = listState) {
                    itemsIndexed(rows) { _, row ->
                        val background = if (highlighted != null && row == highlighted) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier
                        Row(Modifier.fillMaxWidth().then(background).padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
                            columns.forEach { column -> Cell(row, column, Modifier.weight(column.weight)) }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                    footer?.invoke(this)
                }
            }
            VerticalScrollbar(adapter = rememberScrollbarAdapter(listState), modifier = Modifier.align(Alignment.CenterEnd))
        }
    }
}

// TooltipArea is experimental in Compose Desktop (but long stable in use)
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun <T> Cell(row: T, column: TableColumn<T>, modifier: Modifier) {
    when (val tooltip = column.tooltip?.invoke(row)?.takeIf { it -> it.isNotBlank() }) {
        null -> CellContent(row, column, modifier)
        // the cell's width comes from [modifier], so it goes on the tooltip area
        else -> TooltipArea(
            tooltip = { CellTooltip(tooltip) },
            modifier = modifier,
            delayMillis = TOOLTIP_DELAY_MILLIS,
            tooltipPlacement = TooltipPlacement.CursorPoint(offset = DpOffset(0.dp, 16.dp))
        ) {
            CellContent(row, column, Modifier)
        }
    }
}

@Composable
private fun CellTooltip(text: String) {
    Surface(
        Modifier.widthIn(max = TOOLTIP_MAX_WIDTH.dp),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shadowElevation = 6.dp
    ) {
        MarkdownText(text, Modifier.padding(horizontal = 10.dp, vertical = 8.dp))
    }
}

@Composable
private fun <T> CellContent(row: T, column: TableColumn<T>, modifier: Modifier) {
    val onClick = column.onClick
    val contextMenu = column.contextMenu
    when {
        // a link: not selectable, as selection would take its clicks, and with the arrow cursor
        contextMenu == null && onClick != null -> DisableSelection {
            CellText(row, column, onClick, modifier.pointerHoverIcon(PointerIcon.Default, overrideDescendants = true))
        }
        contextMenu == null -> CellText(row, column, onClick, modifier)
        // the cell's width comes from [modifier], so it goes on a box around the menu area; the
        // text is not selectable, as selection would take the clicks on the menu
        else -> Box(modifier) {
            DisableSelection {
                ContextMenuArea(items = { contextMenu(row) }) {
                    CellText(row, column, onClick, if (onClick != null) Modifier.pointerHoverIcon(PointerIcon.Default, overrideDescendants = true) else Modifier)
                }
            }
        }
    }
}

@Composable
private fun <T> CellText(row: T, column: TableColumn<T>, onClick: ((T) -> Unit)?, modifier: Modifier) {
    when (val painter = column.icon?.invoke(row)) {
        null -> CellLabel(row, column, onClick, modifier)
        else -> Row(modifier, verticalAlignment = Alignment.Top) {
            IconImage(painter, Modifier.padding(start = CELL_PADDING.dp, top = 2.dp))
            CellLabel(row, column, onClick, Modifier.padding(start = 0.dp))
        }
    }
}

@Composable
private fun <T> CellLabel(row: T, column: TableColumn<T>, onClick: ((T) -> Unit)?, modifier: Modifier) {
    val links = column.links
    val fontStyle = if (column.italic?.invoke(row) == true) FontStyle.Italic else null
    when {
        column.markdown -> MarkdownText(column.text(row), modifier.padding(horizontal = CELL_PADDING.dp))
        links != null -> Text(
            linkedText(links(row)),
            modifier = modifier.padding(horizontal = CELL_PADDING.dp),
            color = MaterialTheme.colorScheme.onSurface,
            fontStyle = fontStyle,
            fontFamily = if (column.monospace) FontFamily.Monospace else null,
            style = MaterialTheme.typography.bodyMedium
        )
        else -> Text(
            column.text(row),
            modifier = when (onClick) {
                null -> modifier
                else -> modifier.clickable { onClick(row) }
            }.padding(horizontal = CELL_PADDING.dp),
            color = when (onClick) {
                null -> MaterialTheme.colorScheme.onSurface
                else -> MaterialTheme.colorScheme.primary
            },
            textDecoration = if (onClick != null) TextDecoration.Underline else null,
            fontStyle = fontStyle,
            fontFamily = if (column.monospace) FontFamily.Monospace else null,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

internal const val CELL_PADDING: Int = 6
private const val TOOLTIP_MAX_WIDTH: Int = 480

/** Time the cursor must rest on a cell for its tooltip to show. */
const val TOOLTIP_DELAY_MILLIS: Int = 2000
internal const val SCROLLBAR_SPACE: Int = 12

/** The rows shown above a highlighted row scrolled to (see [TableView]). */
private const val HIGHLIGHT_CONTEXT_ROWS: Int = 3
