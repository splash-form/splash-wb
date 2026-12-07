package org.splashform.workbenchUi

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import java.awt.Cursor

// ---- Log ----

/** How a line of a [ConsoleLog] is shown. */
enum class ConsoleLineKind { ERROR, WARNING, INFO }

/** A line (or several, if [text] has line breaks) of a [ConsoleLog], numbered [number] from 1. */
data class ConsoleLine(val number: Long, val kind: ConsoleLineKind, val text: String)

/**
 * The lines written to a console: any thread may [append] to it; only the last [capacity] lines
 * are kept.
 */
class ConsoleLog(capacity: Int = DEFAULT_CAPACITY) {

    val capacity: Int = capacity

    private val _lines: MutableStateFlow<List<ConsoleLine>> = MutableStateFlow(emptyList())

    val lines: StateFlow<List<ConsoleLine>> = _lines

    fun append(kind: ConsoleLineKind, text: String) {
        _lines.update { lines ->
            val line = ConsoleLine((lines.lastOrNull()?.number ?: 0) + 1, kind, text)
            (lines + line).takeLast(capacity)
        }
    }

    fun clear() {
        _lines.value = emptyList()
    }

    companion object {
        const val DEFAULT_CAPACITY: Int = 10_000
    }
}

// ---- Pane ----

/**
 * A console across the bottom of a window, showing the lines of [log]: a title bar, which
 * [onToggle]s it between collapsed (the title bar alone) and [expanded]; when expanded, the
 * lines, whose height can be changed by dragging the top edge. The lines follow the end of the
 * log while scrolled to it.
 */
@Composable
fun ConsolePane(log: ConsoleLog, expanded: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, title: String = "Console") {
    var height by remember { mutableStateOf(INITIAL_HEIGHT) }
    ConsoleBody(log, title, expanded, onToggle, pin = null, height = height, onHeightChange = { it -> height = it }, modifier = modifier)
}

/**
 * The [content] of a window with a console under it (see [ConsolePane]), which can be pinned: if
 * [pinned], the console takes the bottom of the frame and the [content] shrinks to its top
 * edge; if not, the console, when [expanded], lies over the bottom of the [content]. Its title
 * bar has a pin button, which [onPinToggle]s it. Expanded, it first shows about [initialLines]
 * lines.
 */
@Composable
fun ConsoleFrame(
    log: ConsoleLog,
    expanded: Boolean,
    onToggle: () -> Unit,
    pinned: Boolean,
    onPinToggle: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Console",
    initialLines: Int = DEFAULT_VISIBLE_LINES,
    content: @Composable () -> Unit
) {
    val initialHeight = linesHeight(initialLines)
    var height by remember { mutableStateOf<Dp?>(null) }
    val shownHeight = height ?: initialHeight
    val pin = ConsolePin(pinned, onPinToggle)
    val isOver = !pinned && expanded

    // the content stays where it is in the composition when the console is pinned or not, so as to keep its state
    Column(modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            content()
            if (isOver)
                ConsoleBody(log, title, expanded, onToggle, pin, shownHeight, onHeightChange = { it -> height = it },
                    modifier = Modifier.align(Alignment.BottomStart).shadow(OVERLAY_ELEVATION))
        }
        if (!isOver)
            ConsoleBody(log, title, expanded, onToggle, pin, shownHeight, onHeightChange = { it -> height = it }, modifier = Modifier)
    }
}

/** The pin button of a console: [pinned] or not, toggled by [onToggle]. */
private class ConsolePin(pinned: Boolean, onToggle: () -> Unit) {
    val pinned: Boolean = pinned
    val onToggle: () -> Unit = onToggle
}

/** The height of [count] lines of a console. */
@Composable
private fun linesHeight(count: Int): Dp {
    val lineHeight = MaterialTheme.typography.bodySmall.lineHeight.takeIf { it -> it.isSp } ?: DEFAULT_LINE_HEIGHT
    return with(LocalDensity.current) { (lineHeight * count).toDp() }
}

/** The console of [ConsolePane] and [ConsoleFrame], with the [pin] button if not null, its lines [height] high. */
@Composable
private fun ConsoleBody(
    log: ConsoleLog,
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    pin: ConsolePin?,
    height: Dp,
    onHeightChange: (Dp) -> Unit,
    modifier: Modifier
) {
    val lines by log.lines.collectAsState()
    val density = LocalDensity.current
    val currentHeight by rememberUpdatedState(height)

    Column(modifier.fillMaxWidth()) {
        if (expanded)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(DIVIDER_HEIGHT)
                    .background(MaterialTheme.colorScheme.outlineVariant)
                    .pointerHoverIcon(PointerIcon(Cursor(Cursor.N_RESIZE_CURSOR)))
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { delta ->
                            onHeightChange(maxOf(MIN_HEIGHT, currentHeight - with(density) { delta.toDp() }))
                        }
                    )
            )
        ConsoleTitleBar(title, lines, expanded, onToggle, onClear = { log.clear() }, pin = pin)
        if (expanded)
            ConsoleLines(lines, Modifier.fillMaxWidth().height(height))
    }
}

@Composable
private fun ConsoleTitleBar(title: String, lines: List<ConsoleLine>, expanded: Boolean, onToggle: () -> Unit, onClear: () -> Unit, pin: ConsolePin?) {
    val errors = lines.count { it -> it.kind == ConsoleLineKind.ERROR }
    val warnings = lines.count { it -> it.kind == ConsoleLineKind.WARNING }
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onToggle)
            .padding(horizontal = 8.dp, vertical = if (pin == null) 3.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(if (expanded) EXPANDED_MARK else COLLAPSED_MARK, modifier = Modifier.padding(end = 6.dp), style = MaterialTheme.typography.bodySmall)
        Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
        Text(
            when {
                lines.isEmpty() -> ""
                else -> "  ${lines.size} lines, $errors errors, $warnings warnings"
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.weight(1f))
        if (expanded && lines.isNotEmpty())
            Text(
                "Clear",
                modifier = Modifier.clickable(onClick = onClear).padding(horizontal = 6.dp),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodySmall
            )
        pin?.let { it ->
            when (it.pinned) {
                true -> ToolButton(PINNED_ICON, "Pinned: the panes above end at the console (click to let it lie over them)", onClick = it.onToggle)
                false -> ToolButton(UNPINNED_ICON, "Not pinned: the console lies over the panes above (click to pin it under them)", onClick = it.onToggle)
            }
        }
    }
}

@Composable
private fun ConsoleLines(lines: List<ConsoleLine>, modifier: Modifier) {
    val listState = rememberLazyListState()

    // follow the end of the log, unless scrolled back from it
    var following by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        // each time a scroll ends (not at first), follow if it ended at the end
        snapshotFlow { listState.isScrollInProgress }.drop(1).filter { it -> !it }.collect { _ ->
            following = !listState.canScrollForward
        }
    }
    LaunchedEffect(lines.lastOrNull()?.number) {
        if (following && lines.isNotEmpty())
            listState.scrollToItem(lines.lastIndex)
    }

    Box(modifier.background(MaterialTheme.colorScheme.surface)) {
        SelectionContainer {
            LazyColumn(Modifier.fillMaxSize().padding(start = 8.dp, end = 12.dp), state = listState) {
                items(lines, key = { it -> it.number }) { line ->
                    Text(
                        line.text,
                        color = lineColour(line.kind),
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(listState), Modifier.align(Alignment.CenterEnd))
    }
}

@Composable
private fun lineColour(kind: ConsoleLineKind): Color =
    when (kind) {
        ConsoleLineKind.ERROR -> MaterialTheme.colorScheme.error
        ConsoleLineKind.WARNING -> MaterialTheme.colorScheme.tertiary
        ConsoleLineKind.INFO -> MaterialTheme.colorScheme.onSurface
    }

private val INITIAL_HEIGHT: Dp = 200.dp
private val DEFAULT_LINE_HEIGHT: TextUnit = 16.sp
private val OVERLAY_ELEVATION: Dp = 8.dp
private const val PINNED_ICON: String = "pinned"
private const val UNPINNED_ICON: String = "unpinned"

/** The number of lines a [ConsoleFrame] first shows. */
const val DEFAULT_VISIBLE_LINES: Int = 10
private val MIN_HEIGHT: Dp = 60.dp
private val DIVIDER_HEIGHT: Dp = 4.dp
private const val EXPANDED_MARK: String = "▾"
private const val COLLAPSED_MARK: String = "▸"
