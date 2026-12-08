package org.splashform.appUtils

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.MenuScope
import org.splashform.workbenchUi.ConsoleFrame
import org.splashform.workbenchUi.ConsoleLog

// ---- State ----

/**
 * The state common to the main windows of the application (e.g. a Model or a Library window),
 * whatever they show: the [console] of the window (expanded or not, pinned under the panes or
 * lying over them), its [status] message, whether it is [isLoading] something, and the
 * [confirmation] asked of the user, if any.
 */
abstract class MainWindowState {

    /** The output of the window: the messages of what is done in it, and the process-wide log. */
    val console: ConsoleLog = ConsoleLog()

    var isConsoleExpanded: Boolean by mutableStateOf(false)

    /** True if the console is pinned under the panes, false if it lies over them when expanded. */
    var isConsolePinned: Boolean by mutableStateOf(true)

    /** The message of the status bar. */
    var status: String by mutableStateOf("")

    /** True while the window is loading what it shows (e.g. compiling it). */
    var isLoading: Boolean by mutableStateOf(false)
        protected set

    /** A question to the user, to be answered before going on; null if none. */
    var confirmation: Confirmation? by mutableStateOf(null)
        private set

    /** Ask [confirmation] of the user, in this window. */
    fun ask(confirmation: Confirmation) {
        this.confirmation = confirmation
    }

    /** Close the [confirmation], having confirmed it if [confirmed]. */
    fun answerConfirmation(confirmed: Boolean) {
        val current = confirmation
        confirmation = null
        if (confirmed)
            current?.action?.invoke()
    }

    /** Close the [confirmation], having chosen its alternative. */
    fun answerAlternative() {
        val current = confirmation
        confirmation = null
        current?.alternativeAction?.invoke()
    }
}

// ---- Views ----

/**
 * The layout of a main window of [state]: its [toolBar], if any, across the top; its [content]
 * over the console of the window ([ConsoleFrame]: pinned under it, or lying over it); the status
 * bar; and the confirmation asked, if any.
 */
@Composable
fun MainWindowLayout(state: MainWindowState, toolBar: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            toolBar?.let { it ->
                it()
                HorizontalDivider()
            }
            WindowConsole(state, Modifier.weight(1f), content)
            HorizontalDivider()
            StatusBar(state.status, state.isLoading)
        }
        state.confirmation?.let { it ->
            ConfirmationDialog(it, onAnswer = { answer -> state.answerConfirmation(answer) }, onAlternative = { state.answerAlternative() })
        }
    }
}

/** The [content] of the window of [state] over its console. */
@Composable
private fun WindowConsole(state: MainWindowState, modifier: Modifier, content: @Composable () -> Unit) {
    ConsoleFrame(
        state.console,
        state.isConsoleExpanded,
        onToggle = { state.isConsoleExpanded = !state.isConsoleExpanded },
        pinned = state.isConsolePinned,
        onPinToggle = { state.isConsolePinned = !state.isConsolePinned },
        modifier = modifier,
        content = content
    )
}

/** The items of the View menu of a main window of [state] for its console: shown, and pinned. */
@Composable
fun MenuScope.ConsoleMenuItems(state: MainWindowState) {
    CheckboxItem("Console", checked = state.isConsoleExpanded) { it -> state.isConsoleExpanded = it }
    CheckboxItem("Pin console", checked = state.isConsolePinned) { it -> state.isConsolePinned = it }
}
