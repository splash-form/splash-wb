package org.splashform.workbenchUi

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

/**
 * A search entry field, with a magnifying glass. If [icon] is set, it gives the icon of each suggestion. Once [minChars] characters are typed, a drop
 * down shows the [suggestions] for the text, updated as it changes: each with its [label], and
 * its [detail] (dimmed) if not empty. Choosing one (click, or arrow keys and Enter) calls
 * [onChoose]. Enter with no suggestion highlighted calls [onSubmit] with the text, which returns
 * true if it was accepted. Either way, the field is then cleared (closing the drop down); text
 * not accepted is left, to be corrected. Escape closes the drop down.
 */
@Composable
fun <T> SearchField(
    suggestions: (String) -> List<T>,
    label: (T) -> String,
    onChoose: (T) -> Unit,
    onSubmit: (String) -> Boolean,
    modifier: Modifier = Modifier,
    detail: (T) -> String = { _ -> "" },
    placeholder: String = "Search",
    minChars: Int = 2,
    icon: (@Composable (T) -> Painter?)? = null
) {
    var text by remember { mutableStateOf("") }
    var dismissed by remember { mutableStateOf(false) }
    var highlighted by remember { mutableStateOf(-1) }
    var fieldSize by remember { mutableStateOf(IntSize.Zero) }
    val listState = rememberLazyListState()

    val query = text.trim()
    val items = if (query.length >= minChars) suggestions(query) else emptyList()
    val expanded = items.isNotEmpty() && !dismissed

    // the field is cleared once a search succeeds, ready for the next one
    fun clear() {
        text = ""
        dismissed = false
        highlighted = -1
    }

    fun choose(item: T) {
        clear()
        onChoose(item)
    }

    LaunchedEffect(highlighted) {
        if (highlighted >= 0 && listState.layoutInfo.visibleItemsInfo.none { it -> it.index == highlighted && it.offset >= 0 })
            listState.scrollToItem(highlighted)
    }

    Box(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(FIELD_HEIGHT.dp)
                .onSizeChanged { it -> fieldSize = it }
                .background(MaterialTheme.colorScheme.surfaceVariant, FIELD_SHAPE)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, FIELD_SHAPE)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            toolIcons.painter(SEARCH_ICON)?.let { it -> IconImage(it) }
            Box(Modifier.padding(start = 8.dp).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty())
                    Text(placeholder, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f), style = MaterialTheme.typography.bodyMedium)
                BasicTextField(
                    value = text,
                    onValueChange = { it ->
                        text = it
                        dismissed = false
                        highlighted = -1
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth().onPreviewKeyEvent { event ->
                        when {
                            event.type != KeyEventType.KeyDown -> false
                            event.key == Key.DirectionDown && expanded -> {
                                highlighted = minOf(highlighted + 1, items.lastIndex)
                                true
                            }
                            event.key == Key.DirectionUp && expanded -> {
                                highlighted = maxOf(highlighted - 1, 0)
                                true
                            }
                            event.key == Key.Enter || event.key == Key.NumPadEnter -> {
                                val item = items.getOrNull(highlighted)
                                when {
                                    expanded && item != null -> choose(item)
                                    onSubmit(query) -> clear()
                                }
                                true
                            }
                            event.key == Key.Escape && expanded -> {
                                dismissed = true
                                true
                            }
                            else -> false
                        }
                    }
                )
            }
        }

        if (expanded) {
            val width = with(LocalDensity.current) { fieldSize.width.toDp() }
            Popup(
                offset = IntOffset(0, fieldSize.height + 2),
                onDismissRequest = { dismissed = true },
                // not focusable, so that the field keeps the keyboard
                properties = PopupProperties(focusable = false)
            ) {
                Surface(
                    Modifier.width(maxOf(width, MIN_DROP_DOWN_WIDTH.dp)).heightIn(max = MAX_DROP_DOWN_HEIGHT.dp),
                    shape = FIELD_SHAPE,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shadowElevation = 6.dp,
                    tonalElevation = 3.dp
                ) {
                    LazyColumn(state = listState) {
                        itemsIndexed(items) { index, item ->
                            SuggestionRow(label(item), detail(item), icon?.invoke(item), index == highlighted) { choose(item) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SuggestionRow(label: String, detail: String, icon: Painter?, isHighlighted: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (isHighlighted) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon?.let { it -> IconImage(it, Modifier.padding(end = 6.dp)) }
        Text(
            label,
            color = if (isHighlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyMedium
        )
        if (detail.isNotEmpty())
            Text(
                detail,
                modifier = Modifier.padding(start = 10.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
    }
}

private val FIELD_SHAPE: RoundedCornerShape = RoundedCornerShape(6.dp)
private const val SEARCH_ICON: String = "search"
private const val FIELD_HEIGHT: Int = 30
private const val MIN_DROP_DOWN_WIDTH: Int = 320
private const val MAX_DROP_DOWN_HEIGHT: Int = 360
