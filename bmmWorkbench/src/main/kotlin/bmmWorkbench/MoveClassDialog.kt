package org.splashform.bmmWorkbench

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import org.splashform.bmmModel.metaModel.metaClass.BmmClass
import java.io.File

/**
 * The dialog choosing the package to move [bmmClass] to (see [WorkbenchState.moveClass]): the
 * packages of the repository but its own, filtered by the text typed (ignoring case); Move moves
 * the class to the package selected (or to the only one shown), as does Enter.
 */
@Composable
internal fun MoveClassDialog(state: WorkbenchState, bmmClass: BmmClass) {
    val current = remember(bmmClass) { File(bmmClass.sourceDescriptor.filePath).canonicalFile.parentFile }
    val targets = remember(bmmClass) { state.moveTargets().filter { (dir, _) -> dir.canonicalFile != current } }
    var filter by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<File?>(null) }
    val shown = targets.filter { (_, label) -> label.contains(filter.trim(), ignoreCase = true) }
    val choice = selected?.takeIf { it -> shown.any { (dir, _) -> dir == it } } ?: shown.singleOrNull()?.first
    val focusRequester = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = { state.cancelMove() },
        title = { Text("Move ${bmmClass.name} to package") },
        text = {
            Column(Modifier.width(DIALOG_WIDTH.dp)) {
                OutlinedTextField(
                    value = filter,
                    onValueChange = { it -> filter = it },
                    label = { Text("Package") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).onPreviewKeyEvent { it ->
                        when {
                            it.type == KeyEventType.KeyDown && it.key == Key.Enter && choice != null -> {
                                state.moveClass(bmmClass, choice)
                                true
                            }
                            else -> false
                        }
                    }
                )
                LazyColumn(Modifier.fillMaxWidth().height(LIST_HEIGHT.dp).padding(top = 8.dp)) {
                    items(shown, key = { it -> it.second }) { (dir, label) ->
                        Text(
                            label,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth()
                                .background(if (dir == choice) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                                .clickable { selected = dir }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { choice?.let { it -> state.moveClass(bmmClass, it) } }, enabled = choice != null) { Text("Move") } },
        dismissButton = { TextButton(onClick = { state.cancelMove() }) { Text("Cancel") } }
    )
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
}

private const val DIALOG_WIDTH: Int = 520
private const val LIST_HEIGHT: Int = 360
