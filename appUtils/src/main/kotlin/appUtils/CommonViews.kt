package org.splashform.appUtils

import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

// ---- Theme ----

/** The theme of the windows: Material 3, light or dark as the system is. */
@Composable
fun WorkbenchTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme(), content = content)
}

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

/** The About dialog of the SPLASH WorkBench, with the SPLASH logo; [onDismiss] once dismissed. */
@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    val logo = remember { Platform.appIcon() }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        icon = { Image(logo, contentDescription = "SPLASH logo", modifier = Modifier.size(ABOUT_LOGO_SIZE.dp)) },
        title = { Text(PRODUCT_NAME) },
        text = { Text(ABOUT_TEXT) }
    )
}

/** The name of the application, in window titles, the About dialog, etc. */
const val PRODUCT_NAME: String = "SPLASH WorkBench"

/** The text of the About dialog, with the SPLASH logo of [ABOUT_LOGO_SIZE] dp. */
private const val ABOUT_TEXT: String = "A modelling tool for working with archetypes, templates, and terminology.\n\n(c) 2025- Ars Semantica, UK"
private const val ABOUT_LOGO_SIZE: Int = 96
