package org.splashform.appUtils

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * A resource offered by a [ResourceSelector] (e.g. an archetype library, a reference model): its
 * [name] and [path], whether it is the one shown in the window ([isShown]), or in another window
 * ([isShownElsewhere]).
 */
class ResourceChoice(name: String, path: String, isShown: Boolean, isShownElsewhere: Boolean) {

    val name: String = name

    val path: String = path

    val isShown: Boolean = isShown

    val isShownElsewhere: Boolean = isShownElsewhere
}

/**
 * A drop down of the resources [choices] of a window (e.g. the libraries of the config), the
 * button showing the one shown, else [placeholder]; each by its name and path, the one shown
 * ticked, those shown in other windows marked; [onChoose] the one chosen (e.g. to show it, or to
 * bring the window showing it to the front).
 */
@Composable
fun ResourceSelector(choices: List<ResourceChoice>, placeholder: String, enabled: Boolean, onChoose: (ResourceChoice) -> Unit) {
    var isExpanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { isExpanded = true },
            enabled = enabled && choices.isNotEmpty(),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
            modifier = Modifier.height(SELECTOR_HEIGHT.dp).widthIn(max = SELECTOR_MAX_WIDTH.dp)
        ) {
            Text(
                "${choices.firstOrNull { it -> it.isShown }?.name ?: placeholder} $DROP_DOWN_ARROW",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        DropdownMenu(
            expanded = isExpanded,
            onDismissRequest = { isExpanded = false },
            modifier = Modifier.widthIn(min = SELECTOR_MENU_MIN_WIDTH.dp, max = SELECTOR_MENU_MAX_WIDTH.dp)
        ) {
            choices.forEach { choice ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(if (choice.isShownElsewhere) "${choice.name} (shown in another window)" else choice.name, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                choice.path,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    leadingIcon = {
                        Text(
                            when {
                                choice.isShown -> CHECK_MARK
                                choice.isShownElsewhere -> OTHER_WINDOW_MARK
                                else -> ""
                            },
                            Modifier.width(12.dp)
                        )
                    },
                    onClick = {
                        isExpanded = false
                        onChoose(choice)
                    }
                )
            }
        }
    }
}

/** The arrow of a drop down button. */
const val DROP_DOWN_ARROW: String = "▾"

private const val CHECK_MARK: String = "✓"
private const val OTHER_WINDOW_MARK: String = "↗"
private const val SELECTOR_HEIGHT: Int = 30
private const val SELECTOR_MAX_WIDTH: Int = 360
private const val SELECTOR_MENU_MIN_WIDTH: Int = 480
private const val SELECTOR_MENU_MAX_WIDTH: Int = 640
