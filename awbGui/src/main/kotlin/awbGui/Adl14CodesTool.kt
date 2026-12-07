package org.splashform.awbGui

import org.splashform.appUtils.ToolWindow
import org.splashform.appUtils.ToolWindowState
import org.splashform.workbenchUi.CentredText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.window.Window

// ---- State ----

/**
 * The tool showing the ADL 1.4 codes of the artefact selected in the window [state] (its ADL 2
 * codes, with the ADL 1.4 code each had: see [Adl14CodesView]), in a window of its own while
 * [isOpen], following the selection.
 */
class Adl14CodesToolState(state: LibraryState) : ToolWindowState() {

    val state: LibraryState = state
}

// ---- Window ----

/** The window of the ADL 1.4 codes of the artefact selected, while open. */
@Composable
fun Adl14CodesToolWindow(tool: Adl14CodesToolState, icon: Painter) {
    val archetype = tool.state.selected
    ToolWindow(
        tool,
        "ADL 1.4 codes - ${archetype?.id?.physicalId ?: tool.state.libraryName ?: ""}",
        icon,
        600,
        700,
        alwaysOnTop = true
    ) {
        when (archetype) {
            null -> CentredText("No artefact selected")
            else -> Adl14CodesView(archetype)
        }
    }
}
