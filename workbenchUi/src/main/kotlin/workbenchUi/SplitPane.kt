package org.splashform.workbenchUi

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.awt.Cursor

/**
 * A pane split into [first] (of initial width [initialFirstWidth]) and [second] side by side,
 * with a divider that can be dragged to resize them; [first] is kept at least [minFirstWidth] wide.
 */
@Composable
fun HorizontalSplitPane(
    modifier: Modifier = Modifier,
    initialFirstWidth: Dp = 320.dp,
    minFirstWidth: Dp = 120.dp,
    first: @Composable () -> Unit,
    second: @Composable () -> Unit
) {
    val density = LocalDensity.current
    var firstWidth by remember { mutableStateOf(initialFirstWidth) }
    Row(modifier) {
        Box(Modifier.width(firstWidth).fillMaxHeight()) { first() }
        Box(
            Modifier
                .width(DIVIDER_WIDTH)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.outlineVariant)
                .pointerHoverIcon(PointerIcon(Cursor(Cursor.E_RESIZE_CURSOR)))
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        firstWidth = maxOf(minFirstWidth, firstWidth + with(density) { delta.toDp() })
                    }
                )
        )
        Box(Modifier.weight(1f).fillMaxHeight()) { second() }
    }
}

private val DIVIDER_WIDTH: Dp = 4.dp
