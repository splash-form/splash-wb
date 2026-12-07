package org.splashform.workbenchUi

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * A node of a tree shown by [TreeView]: [id] is unique in the tree; [kind] is a short
 * category shown before the label (e.g. "pkg", "class"), standing in for an icon for now;
 * [payload] is the model object the node stands for.
 */
data class TreeItem(
    val id: String,
    val label: String,
    val kind: String = "",
    val hasChildren: Boolean = false,
    val payload: Any? = null
)

/**
 * Source of the nodes of a tree, fetched lazily: the children of a node are only asked for when
 * it is first expanded, so that large trees (e.g. flattened archetypes) stay cheap.
 */
interface TreeSource {

    fun roots(): List<TreeItem>

    fun children(item: TreeItem): List<TreeItem>
}

/**
 * The state of a [TreeView] of [source]: the nodes expanded (with their children fetched), and
 * the scroll position. Held outside the view so that its owner can expand and reveal nodes.
 * If [previous] (the state of an earlier tree of nodes with the same ids, e.g. before a reload),
 * the nodes expanded in it that are still there are expanded, and the scroll position is kept.
 */
class TreeState(source: TreeSource, previous: TreeState? = null) {

    val source: TreeSource = source

    val roots: List<TreeItem> by lazy { source.roots() }

    /** Children fetched so far, keyed by parent id; a node is expanded if its id is a key. */
    val expanded: MutableMap<String, List<TreeItem>> = mutableStateMapOf()

    val listState: LazyListState = LazyListState(
        previous?.listState?.firstVisibleItemIndex ?: 0,
        previous?.listState?.firstVisibleItemScrollOffset ?: 0
    )

    /** Id of a node to scroll into view, once it is visible; null if none. */
    var scrollRequestId: String? by mutableStateOf(null)

    init {
        previous?.let { it -> expandIds(it.expanded.keys.toSet()) }
    }

    fun isExpanded(item: TreeItem): Boolean = expanded.containsKey(item.id)

    fun toggle(item: TreeItem) {
        when {
            !item.hasChildren -> {}
            isExpanded(item) -> expanded.remove(item.id)
            else -> expanded[item.id] = source.children(item)
        }
    }

    fun expand(item: TreeItem) {
        if (item.hasChildren && !isExpanded(item))
            expanded[item.id] = source.children(item)
    }

    /**
     * Expand the nodes shown that are collapsed, i.e. open the tree by one more level; stop
     * once there are more than [maxRows] rows shown. True if any node was expanded.
     */
    fun expandLevel(maxRows: Int = Int.MAX_VALUE): Boolean {
        val rows = visibleRows()
        var rowCount = rows.size
        var hasExpanded = false
        rows.map { it -> it.item }.filter { it -> it.hasChildren && !isExpanded(it) }.forEach { it ->
            if (rowCount <= maxRows) {
                expand(it)
                rowCount += expanded.getValue(it.id).size
                hasExpanded = true
            }
        }
        return hasExpanded
    }

    /**
     * Collapse the nodes shown that are expanded at the deepest level of those expanded, i.e.
     * close the tree by one level: the reverse of [expandLevel].
     */
    fun collapseLevel() {
        val expandedRows = visibleRows().filter { it -> isExpanded(it.item) }
        val deepest = expandedRows.maxOfOrNull { it -> it.depth } ?: return
        expandedRows.filter { it -> it.depth == deepest }.forEach { it -> expanded.remove(it.item.id) }
    }

    /**
     * Expand all the nodes, level by level, fetching the whole tree; stop once there are more
     * than [maxRows] rows shown (some trees, e.g. of closures, can be very large).
     */
    fun expandAll(maxRows: Int = MAX_EXPANDED_ROWS) {
        while (expandLevel(maxRows)) {
            // expand the next level
        }
    }

    /**
     * Expand [item] and all the nodes below it, level by level; stop once there are more than
     * [maxRows] rows shown.
     */
    fun expandSubtree(item: TreeItem, maxRows: Int = MAX_EXPANDED_ROWS) {
        var rowCount = visibleRows().size
        var level = listOf(item)
        while (level.isNotEmpty() && rowCount <= maxRows) {
            val next = mutableListOf<TreeItem>()
            level.filter { it -> it.hasChildren }.forEach { it ->
                if (rowCount <= maxRows) {
                    if (!isExpanded(it)) {
                        expand(it)
                        rowCount += expanded.getValue(it.id).size
                    }
                    next.addAll(expanded.getValue(it.id))
                }
            }
            level = next
        }
    }

    /** Collapse [item] and all the nodes below it, so that expanding it again shows its children only. */
    fun collapseSubtree(item: TreeItem) {
        fun collapse(id: String) {
            expanded.remove(id)?.forEach { it -> collapse(it.id) }
        }
        collapse(item.id)
    }

    /** Collapse all the nodes, leaving only the roots shown. */
    fun collapseAll() {
        expanded.clear()
    }

    /**
     * The nodes from a root down to the first node (depth first, roots in the order of
     * [rootOrder]) satisfying [matches]; null if none does. Fetches the children of the nodes
     * searched, without expanding them.
     */
    fun findPath(rootOrder: (List<TreeItem>) -> List<TreeItem> = { it -> it }, matches: (TreeItem) -> Boolean): List<TreeItem>? {
        fun search(item: TreeItem): List<TreeItem>? =
            when {
                matches(item) -> listOf(item)
                !item.hasChildren -> null
                else -> (expanded[item.id] ?: source.children(item))
                    .firstNotNullOfOrNull { it -> search(it) }
                    ?.let { it -> listOf(item) + it }
            }
        return rootOrder(roots).firstNotNullOfOrNull { it -> search(it) }
    }

    /** Expand the nodes of [path] (from a root) above its last one, and, if [scroll], scroll that one into view. */
    fun reveal(path: List<TreeItem>, scroll: Boolean = true) {
        path.dropLast(1).forEach { it -> expand(it) }
        if (scroll)
            scrollRequestId = path.lastOrNull()?.id
    }

    /** Expand the nodes whose ids are in [ids], below expanded nodes (or roots) only. */
    private fun expandIds(ids: Set<String>) {
        fun expandSubtrees(items: List<TreeItem>) {
            items.filter { it -> it.id in ids }.forEach { it ->
                expand(it)
                expanded[it.id]?.let { children -> expandSubtrees(children) }
            }
        }
        expandSubtrees(roots)
    }

    /** The rows visible: the roots, and recursively the children of the expanded nodes. */
    internal fun visibleRows(): List<TreeRow> {
        val result = mutableListOf<TreeRow>()
        fun addRows(items: List<TreeItem>, depth: Int) {
            items.forEach { it ->
                result.add(TreeRow(it, depth))
                expanded[it.id]?.let { children -> addRows(children, depth + 1) }
            }
        }
        addRows(roots, 0)
        return result
    }
}

/** A visible row of a [TreeView]: [item], at [depth] below a root. */
internal data class TreeRow(val item: TreeItem, val depth: Int)

/**
 * A lazily expanded, virtualised tree of the nodes of [state]. A click on a node's arrow
 * expands or collapses it; a click on the node selects it ([onSelect]); a double click selects
 * and opens it ([onOpen], which returns true if it opened something), or else expands or collapses it;
 * a right click shows the [contextMenu] of the node, followed by items to expand all of it or
 * collapse it (see [treeContextMenu]), if any. A node is shown with its
 * [icon] if it has one, else with its kind (as text); its label is shown in the parts given by
 * [labelParts], some of which may be links (see [linkedText]), if not null. A tool bar over the
 * tree has buttons to expand or collapse it by a level, or entirely, and [toolBarEnd] at its right;
 * [header] is shown under it, over the nodes (e.g. [MiniTabs] choosing the tree shown).
 * If there are [columns], the tree is the first column of a table (a tree-table), headed by
 * [treeColumnTitle], with [treeColumnWeight] as its share of the width, and the cells of each
 * node in the [columns] follow it on its row.
 * If [dragAndDrop], its nodes can be dragged (with the primary button) onto others: the node under
 * the pointer is highlighted, as one the node can be dropped on or not, and a label by the pointer
 * says what the drop does, or why it cannot be done; near the top or bottom of the tree, it
 * scrolls; over a collapsed node for a while, it is expanded.
 */
@Composable
fun TreeView(
    state: TreeState,
    modifier: Modifier = Modifier,
    selectedId: String? = null,
    onSelect: (TreeItem) -> Unit = { _ -> },
    onOpen: (TreeItem) -> Boolean = { _ -> false },
    contextMenu: (TreeItem) -> List<ContextMenuItem> = { _ -> emptyList() },
    icon: @Composable (TreeItem) -> Painter? = { _ -> null },
    labelParts: (TreeItem) -> List<TextPart>? = { _ -> null },
    toolBarEnd: @Composable () -> Unit = {},
    header: @Composable () -> Unit = {},
    columns: List<TableColumn<TreeItem>> = emptyList(),
    treeColumnTitle: String = "",
    treeColumnWeight: Float = 1f,
    dragAndDrop: TreeDragAndDrop? = null
) {
    val rows = state.visibleRows()
    val drag = remember(dragAndDrop) { dragAndDrop?.let { it -> TreeDrag(it) } }

    LaunchedEffect(state.scrollRequestId) {
        val index = rows.indexOfFirst { it -> it.item.id == state.scrollRequestId }
        val visible = state.listState.layoutInfo.visibleItemsInfo
        if (index >= 0 && (visible.none { it -> it.index == index } || visible.last().index == index))
            state.listState.scrollToItem(maxOf(0, index - SCROLL_CONTEXT_ROWS))
        state.scrollRequestId = null
    }

    Column(modifier) {
        TreeToolBar(state, toolBarEnd)
        header()
        TreeRows(state, rows, selectedId, onSelect, onOpen, contextMenu, icon, labelParts, TreeColumns(columns, treeColumnTitle, treeColumnWeight), drag)
    }
}

/** The buttons expanding and collapsing the tree of [state], and [end] at the right. */
@Composable
private fun TreeToolBar(state: TreeState, end: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        ToolButton("expand_level", "Expand 1") { state.expandLevel(MAX_EXPANDED_ROWS) }
        ToolButton("collapse_level", "Collapse 1") { state.collapseLevel() }
        ToolButton("expand_all", "Expand all") { state.expandAll() }
        ToolButton("collapse_all", "Collapse all") { state.collapseAll() }
        Spacer(Modifier.weight(1f))
        end()
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
}

/** The [rows] of the tree of [state] (see [TreeView]). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TreeRows(
    state: TreeState,
    rows: List<TreeRow>,
    selectedId: String?,
    onSelect: (TreeItem) -> Unit,
    onOpen: (TreeItem) -> Boolean,
    contextMenu: (TreeItem) -> List<ContextMenuItem>,
    icon: @Composable (TreeItem) -> Painter?,
    labelParts: (TreeItem) -> List<TextPart>?,
    table: TreeColumns,
    drag: TreeDrag?
) {
    if (table.isTable)
        TreeColumnsHeader(table)
    // read when the pointer moves, of the rows and the state shown then: the state changes when
    // the tree is made again (e.g. once its model is reloaded) while this view stays
    val currentRows by rememberUpdatedState(rows)
    val currentState by rememberUpdatedState(state)
    // the node of the row at [y] (in the coordinates of the rows), if any
    val itemAt = { y: Float ->
        currentState.listState.layoutInfo.visibleItemsInfo
            .firstOrNull { it -> y >= it.offset && y < it.offset + it.size }
            ?.let { info -> currentRows.firstOrNull { it -> it.item.id == info.key }?.item }
    }
    if (drag != null)
        DragFollowing(state, drag, itemAt)
    Box(Modifier.fillMaxSize().then(if (drag == null) Modifier else Modifier.treeDragGesture(drag, state, itemAt))) {
        LazyColumn(Modifier.fillMaxSize().padding(end = SCROLLBAR_SPACE.dp), state = state.listState) {
            items(rows, key = { it -> it.item.id }) { row ->
                val item = row.item
                val isSelected = item.id == selectedId
                val isTarget = drag != null && drag.isDragging && drag.target?.id == item.id
                ContextMenuArea(items = { contextMenu(item) + treeContextMenu(state, item) }) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(
                                when {
                                    isTarget && drag!!.canDrop -> MaterialTheme.colorScheme.secondaryContainer
                                    isTarget -> MaterialTheme.colorScheme.errorContainer
                                    isSelected -> MaterialTheme.colorScheme.primaryContainer
                                    else -> MaterialTheme.colorScheme.surface
                                }
                            )
                            .combinedClickable(
                                onClick = { onSelect(item) },
                                onDoubleClick = {
                                    onSelect(item)
                                    if (!onOpen(item))
                                        state.toggle(item)
                                }
                            )
                            .padding(top = 2.dp, bottom = 2.dp),
                        verticalAlignment = if (table.isTable) Alignment.Top else Alignment.CenterVertically
                    ) {
                        TreeCell(state, row, isSelected, icon, labelParts, Modifier.weight(table.treeWeight))
                        table.columns.forEach { column -> Cell(item, column, Modifier.weight(column.weight)) }
                    }
                }
                if (table.isTable)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }
        VerticalScrollbar(
            adapter = rememberScrollbarAdapter(state.listState),
            modifier = Modifier.align(Alignment.CenterEnd)
        )
        drag?.label?.let { it -> DragLabel(drag, it) }
    }
}

/**
 * The gesture dragging a node of the tree of [state], by [drag] (started again if either
 * changes): a press of the primary button on a node that
 * can be dragged (not on the scroll bar), then a move beyond the touch slop, starts it; the
 * release drops the node (if it can be dropped where it is). The events are seen before the rows
 * (so that a drag neither clicks a row nor scrolls the list), and consumed only while dragging.
 */
private fun Modifier.treeDragGesture(drag: TreeDrag, state: TreeState, itemAt: (Float) -> TreeItem?): Modifier =
    pointerInput(drag, state) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!currentEvent.buttons.isPrimaryPressed || down.position.x > size.width - SCROLLBAR_SPACE.dp.toPx())
                return@awaitEachGesture
            val item = itemAt(down.position.y) ?: return@awaitEachGesture
            var isDragging = false
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it -> it.id == down.id } ?: break
                if (!change.pressed) {
                    if (isDragging) {
                        change.consume()
                        drag.drop()
                    }
                    return@awaitEachGesture
                }
                if (!isDragging && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                    isDragging = drag.start(item, change.position)
                    if (!isDragging)
                        return@awaitEachGesture
                }
                if (isDragging) {
                    change.consume()
                    drag.moveTo(change.position, itemAt(change.position.y), System.currentTimeMillis())
                }
            }
            drag.cancel()
        }
    }

/**
 * While [drag] drags a node of the tree of [state]: scroll the tree when the pointer is near its
 * top or bottom, and expand a collapsed node under the pointer for a while (see
 * [TreeDrag.shouldExpand]); the node under the pointer, found by [itemAt], is updated as the tree
 * moves under it.
 */
@Composable
private fun DragFollowing(state: TreeState, drag: TreeDrag, itemAt: (Float) -> TreeItem?) {
    LaunchedEffect(drag, state, drag.isDragging) {
        while (drag.isDragging) {
            delay(DRAG_FOLLOW_INTERVAL_MS)
            val y = drag.position.y
            val height = state.listState.layoutInfo.viewportSize.height.toFloat()
            val edge = DRAG_SCROLL_EDGE_PX
            val scroll = when {
                y < edge -> -(edge - y) / 2
                y > height - edge -> (y - (height - edge)) / 2
                else -> 0f
            }
            if (scroll != 0f)
                state.listState.scrollBy(scroll)
            val now = System.currentTimeMillis()
            drag.moveTo(drag.position, itemAt(y), now)
            if (drag.shouldExpand(state, now))
                drag.target?.let { it -> state.expand(it) }
        }
    }
}

/** The [label] of [drag], by the pointer: what the drop does, or why it cannot be done. */
@Composable
private fun DragLabel(drag: TreeDrag, label: String) {
    Surface(
        Modifier.offset { IntOffset((drag.position.x + DRAG_LABEL_OFFSET_PX).toInt(), (drag.position.y + DRAG_LABEL_OFFSET_PX).toInt()) },
        shape = MaterialTheme.shapes.small,
        color = if (drag.target != null && !drag.canDrop) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        shadowElevation = 4.dp
    ) {
        Text(label, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall)
    }
}

/** The node of [row] of the tree of [state]: its arrow (if it has children), its icon (or kind), and its label. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TreeCell(
    state: TreeState,
    row: TreeRow,
    isSelected: Boolean,
    icon: @Composable (TreeItem) -> Painter?,
    labelParts: (TreeItem) -> List<TextPart>?,
    modifier: Modifier
) {
    val item = row.item
    Row(modifier.padding(start = (row.depth * INDENT_DP).dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = when {
                !item.hasChildren -> ""
                state.isExpanded(item) -> EXPANDED_ARROW
                else -> COLLAPSED_ARROW
            },
            modifier = Modifier.width(18.dp).combinedClickable(onClick = { state.toggle(item) }),
            style = MaterialTheme.typography.bodyMedium
        )
        val painter = icon(item)
        when {
            painter != null -> IconImage(painter, Modifier.padding(end = 6.dp))
            item.kind.isNotEmpty() -> Text(
                text = item.kind,
                modifier = Modifier.padding(end = 6.dp),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelSmall
            )
        }
        Text(
            labelParts(item)?.let { it -> linkedText(it) } ?: AnnotatedString(item.label),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

/** The [columns] of a tree-table (see [TreeView]); not a table if none. */
private data class TreeColumns(val columns: List<TableColumn<TreeItem>>, val treeTitle: String, val treeWeight: Float) {
    val isTable: Boolean
        get() = columns.isNotEmpty()
}

/** The header of the columns of a tree-table. */
@Composable
private fun TreeColumnsHeader(table: TreeColumns) {
    Row(Modifier.fillMaxWidth().padding(end = SCROLLBAR_SPACE.dp, top = 2.dp, bottom = 4.dp)) {
        Text(
            table.treeTitle,
            modifier = Modifier.weight(table.treeWeight).padding(start = 18.dp),
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.labelLarge
        )
        table.columns.forEach { it ->
            Text(
                it.title,
                modifier = Modifier.weight(it.weight).padding(horizontal = CELL_PADDING.dp),
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
    HorizontalDivider()
}

/**
 * The items of the context menu of [item] of the tree of [state] that any tree has: to expand it
 * and all the nodes below it, if it has children; to collapse it, if expanded.
 */
private fun treeContextMenu(state: TreeState, item: TreeItem): List<ContextMenuItem> =
    listOfNotNull(
        ContextMenuItem("Expand all") { state.expandSubtree(item) }.takeIf { _ -> item.hasChildren },
        ContextMenuItem("Collapse") { state.collapseSubtree(item) }.takeIf { _ -> state.isExpanded(item) }
    )

private const val INDENT_DP: Int = 16

/** How often the scroll and the node under the pointer are updated while dragging a node. */
private const val DRAG_FOLLOW_INTERVAL_MS: Long = 30
/** The height of the bands at the top and bottom of a tree in which dragging a node scrolls it. */
private const val DRAG_SCROLL_EDGE_PX: Float = 32f
/** The offset of the label of a drag from the pointer, right and down. */
private const val DRAG_LABEL_OFFSET_PX: Float = 16f

/** The most rows shown after expanding a tree by [TreeState.expandAll] or [TreeState.expandLevel] from the tool bar. */
private const val MAX_EXPANDED_ROWS: Int = 5000
private const val SCROLL_CONTEXT_ROWS: Int = 5
private const val COLLAPSED_ARROW: String = "▸"
private const val EXPANDED_ARROW: String = "▾"
