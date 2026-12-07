package org.splashform.appUtils

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.rememberWindowState
import java.io.File

// ---- State ----

/**
 * The state of a tool window (e.g. the TODOs of a library, the publishing jobs): open or not
 * ([isOpen]), and the requests to bring it to the front ([frontRequests]), made each time it is
 * opened again.
 */
open class ToolWindowState {

    var isOpen: Boolean by mutableStateOf(false)
        private set

    /** Incremented to bring the window to the front. */
    var frontRequests: Int by mutableIntStateOf(0)
        private set

    /** Open the window, or bring it to the front. */
    open fun open() {
        isOpen = true
        frontRequests++
    }

    /** Close the window (a subclass may ask the user first, then call [closeNow]). */
    open fun close() {
        closeNow()
    }

    /** Close the window, without asking. */
    protected fun closeNow() {
        isOpen = false
    }
}

/** The progress of a run of a tool: [step] (e.g. "Exporting"), [done] items of [total] (0 if not known yet). */
data class ToolProgress(val step: String, val done: Int, val total: Int)

/**
 * The result of a run of a tool: its [lines] of summary, the [directory] written (to open it), and
 * whether it [failed].
 */
data class ToolResult(val lines: List<String>, val directory: File?, val failed: Boolean = false)

/**
 * The state of the window of a tool that is run (e.g. an export, a conversion): its [progress]
 * while running ([isRunning]), and the [result] of its last run.
 */
abstract class RunnableToolState : ToolWindowState() {

    var progress: ToolProgress? by mutableStateOf(null)
        protected set

    var result: ToolResult? by mutableStateOf(null)
        protected set

    val isRunning: Boolean
        get() = progress != null
}

// ---- Window ----

/**
 * The window of [tool], while it is open, titled [title], of [width] by [height] (dp) at first,
 * above the other windows if [alwaysOnTop], brought to the front when the tool is opened again;
 * closing it does [onClose] (by default, closing the tool). Its [menuBar], if any, and its
 * [content], in the theme of the windows, on a surface.
 */
@Composable
fun ToolWindow(
    tool: ToolWindowState,
    title: String,
    icon: Painter,
    width: Int,
    height: Int,
    alwaysOnTop: Boolean = false,
    onClose: () -> Unit = { tool.close() },
    menuBar: @Composable FrameWindowScope.() -> Unit = {},
    content: @Composable FrameWindowScope.() -> Unit
) {
    if (!tool.isOpen)
        return
    Window(
        onCloseRequest = onClose,
        title = title,
        icon = icon,
        state = rememberWindowState(width = width.dp, height = height.dp),
        alwaysOnTop = alwaysOnTop
    ) {
        LaunchedEffect(tool.frontRequests) { window.toFront() }
        menuBar()
        WorkbenchTheme {
            Surface(Modifier.fillMaxSize()) {
                content()
            }
        }
    }
}

// ---- Parts ----

/** A setting of a tool: its [label], then its [content] (e.g. choices). */
@Composable
fun SettingRow(label: String, content: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, Modifier.width(SETTING_LABEL_WIDTH.dp), style = MaterialTheme.typography.bodyMedium)
        content()
    }
}

/** A note, in small and subdued text. */
@Composable
fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The [progress] of a run: its step, and a bar (indeterminate while its total is not known). */
@Composable
fun ProgressLine(progress: ToolProgress) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            if (progress.total > 0) "${progress.step}: ${progress.done} / ${progress.total}" else "${progress.step}...",
            style = MaterialTheme.typography.bodySmall
        )
        when {
            progress.total > 0 -> LinearProgressIndicator(progress = { progress.done.toFloat() / progress.total }, modifier = Modifier.fillMaxWidth())
            else -> LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

/** The [result] of a run: its lines (selectable), and a button to open the directory written, if any. */
@Composable
fun ResultLines(result: ToolResult) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SelectionContainer {
            Column {
                result.lines.forEach { it ->
                    Text(it, color = if (result.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                }
            }
        }
        result.directory?.takeIf { it -> it.isDirectory }?.let { directory ->
            Spacer(Modifier.height(4.dp))
            OutlinedButton(onClick = { Platform.showInFileManager(directory) }) { Text("Open folder") }
        }
    }
}

private const val SETTING_LABEL_WIDTH: Int = 120
