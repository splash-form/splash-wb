package org.splashform.workbenchUi

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

/**
 * A small button of a tool bar: the tool icon [iconName] (see [toolIcons]), which calls [onClick];
 * [tooltip] is shown when the cursor rests on it. If not [enabled], it is dimmed, and does nothing.
 */
// TooltipArea is experimental in Compose Desktop (but long stable in use)
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ToolButton(iconName: String, tooltip: String, enabled: Boolean = true, onClick: () -> Unit) {
    ToolButton(toolIcons.painter(iconName), tooltip, enabled, onClick)
}

/** A small button of a tool bar, as the one above, showing [icon] (none if null). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ToolButton(icon: Painter?, tooltip: String, enabled: Boolean = true, onClick: () -> Unit) {
    TooltipBox(tooltip) {
        Box(Modifier.clip(RoundedCornerShape(4.dp)).clickable(enabled = enabled) { onClick() }.padding(4.dp)) {
            icon?.let { it -> IconImage(it, Modifier.alpha(if (enabled) 1f else DISABLED_ALPHA)) }
        }
    }
}

/** [content], with [tooltip] shown when the cursor rests on it, as on the tool buttons. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TooltipBox(tooltip: String, content: @Composable () -> Unit) {
    TooltipArea(
        tooltip = { ToolTip(tooltip) },
        delayMillis = TOOL_TOOLTIP_DELAY_MILLIS,
        tooltipPlacement = TooltipPlacement.CursorPoint(offset = DpOffset(0.dp, 16.dp))
    ) {
        content()
    }
}

@Composable
private fun ToolTip(text: String) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shadowElevation = 4.dp
    ) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall)
    }
}

/** Time the cursor must rest on a tool button for its tooltip to show. */
private const val TOOL_TOOLTIP_DELAY_MILLIS: Int = 500

/** Opacity of the icon of a tool button not enabled. */
private const val DISABLED_ALPHA: Float = 0.38f
