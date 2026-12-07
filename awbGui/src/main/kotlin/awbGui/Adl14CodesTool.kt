package org.splashform.awbGui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.rememberWindowState

// ---- State ----

/**
 * The tool showing the ADL 1.4 codes of the artefact selected in the window [state] (its ADL 2
 * codes, with the ADL 1.4 code each had: see [Adl14CodesView]), in a window of its own while
 * [isOpen], following the selection.
 */
class Adl14CodesToolState(state: LibraryState) {

    val state: LibraryState = state

    var isOpen: Boolean by mutableStateOf(false)

    /** Incremented to bring the window to the front. */
    var frontRequests: Int by mutableIntStateOf(0)
        private set

    fun open() {
        isOpen = true
        frontRequests++
    }
}

// ---- Window ----

/** The window of the ADL 1.4 codes of the artefact selected, while open. */
@Composable
fun Adl14CodesToolWindow(tool: Adl14CodesToolState, icon: Painter) {
    if (!tool.isOpen)
        return
    val archetype = tool.state.selected
    Window(
        onCloseRequest = { tool.isOpen = false },
        title = "ADL 1.4 codes - ${archetype?.id?.physicalId ?: tool.state.libraryName ?: ""}",
        icon = icon,
        state = rememberWindowState(width = 600.dp, height = 700.dp),
        alwaysOnTop = true
    ) {
        LaunchedEffect(tool.frontRequests) { window.toFront() }
        AwbTheme {
            Surface(Modifier.fillMaxSize()) {
                when (archetype) {
                    null -> CentredText("No artefact selected")
                    else -> Adl14CodesView(archetype)
                }
            }
        }
    }
}
