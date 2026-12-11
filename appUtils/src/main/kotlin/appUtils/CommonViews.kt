package org.splashform.appUtils

import androidx.compose.foundation.LocalScrollbarStyle
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

// ---- Theme ----

/**
 * The theme of the windows: Material 3, light or dark as the system is; the scroll bars in its
 * colours (see [workbenchScrollbarStyle]).
 */
@Composable
fun WorkbenchTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        CompositionLocalProvider(LocalScrollbarStyle provides workbenchScrollbarStyle(), content = content)
    }
}

/**
 * The style of the scroll bars: in the colour of the text of the theme, so seen on light and dark
 * backgrounds alike (Compose's default, nearly black, is not seen on dark ones), stronger when
 * the cursor is on them.
 */
@Composable
private fun workbenchScrollbarStyle(): ScrollbarStyle {
    val colour = MaterialTheme.colorScheme.onSurface
    return ScrollbarStyle(
        minimalHeight = SCROLLBAR_MIN_LENGTH.dp,
        thickness = SCROLLBAR_THICKNESS.dp,
        shape = RoundedCornerShape((SCROLLBAR_THICKNESS / 2).dp),
        hoverDurationMillis = SCROLLBAR_HOVER_MILLIS,
        unhoverColor = colour.copy(alpha = SCROLLBAR_ALPHA),
        hoverColor = colour.copy(alpha = SCROLLBAR_HOVER_ALPHA)
    )
}

private const val SCROLLBAR_MIN_LENGTH: Int = 24
private const val SCROLLBAR_THICKNESS: Int = 8
private const val SCROLLBAR_HOVER_MILLIS: Int = 300
private const val SCROLLBAR_ALPHA: Float = 0.3f
private const val SCROLLBAR_HOVER_ALPHA: Float = 0.6f

// ---- Status bar ----

/** The status bar of a window: [status], after a progress indicator while [isLoading]. */
@Composable
fun StatusBar(status: String, isLoading: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (isLoading)
            CircularProgressIndicator(Modifier.size(14.dp).padding(end = 4.dp), strokeWidth = 2.dp)
        Text(status, style = MaterialTheme.typography.bodySmall)
    }
}

// ---- Dialogs ----

/**
 * A question to the user: [message], to which [confirmLabel] does [action]; or, if there is one,
 * [alternativeLabel], which does [alternativeAction]; or cancel (or closing the dialog), which
 * does nothing.
 */
class Confirmation(message: String, confirmLabel: String, action: () -> Unit, alternativeLabel: String? = null, alternativeAction: () -> Unit = {}) {

    val message: String = message

    val confirmLabel: String = confirmLabel

    val action: () -> Unit = action

    val alternativeLabel: String? = alternativeLabel

    val alternativeAction: () -> Unit = alternativeAction
}

/**
 * [confirmation] asked in a dialog: [onAnswer] is called with true if confirmed, false if cancelled
 * (or closed); [onAlternative], if its alternative (if it has one) is chosen.
 */
@Composable
fun ConfirmationDialog(confirmation: Confirmation, onAnswer: (Boolean) -> Unit, onAlternative: () -> Unit = {}) {
    AlertDialog(
        onDismissRequest = { onAnswer(false) },
        confirmButton = { TextButton(onClick = { onAnswer(true) }) { Text(confirmation.confirmLabel) } },
        dismissButton = {
            Row {
                TextButton(onClick = { onAnswer(false) }) { Text("Cancel") }
                confirmation.alternativeLabel?.let { it -> TextButton(onClick = onAlternative) { Text(it) } }
            }
        },
        text = { Text(confirmation.message) }
    )
}

/** A message [text] titled [title] in a dialog, with an OK button; [onDismiss] once dismissed. */
@Composable
fun MessageDialog(title: String, text: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        title = { Text(title) },
        text = { Text(text) }
    )
}

/** The name of the application, in window titles, the About dialog, etc. */
const val PRODUCT_NAME: String = "SPLASH WorkBench"

/** The text of the About dialog, with the SPLASH logo of [ABOUT_LOGO_SIZE] dp. */
internal const val ABOUT_TEXT: String = "A modelling tool for working with archetypes, templates, and terminology.\n\n(c) 2025- Ars Semantica, UK"
internal const val ABOUT_LOGO_SIZE: Int = 96

/** The credit of the packaging, asked for by Conveyor's licence for open-source apps. */
internal const val ABOUT_PACKAGING: String = "Packaged with Conveyor: hydraulic.dev"

/** The version of the application: given by its package (Conveyor's `app.version`), else (run from Gradle or the IDE) none. */
val APP_VERSION: String?
    get() = System.getProperty("app.version")?.takeIf { it -> it.isNotBlank() }
