package org.splashform.bmmWorkbench

import org.splashform.appUtils.DROP_DOWN_ARROW
import org.splashform.appUtils.OnWindowFocus
import org.splashform.appUtils.ToolWindow
import org.splashform.appUtils.Platform
import org.splashform.appUtils.ConfirmationDialog
import org.splashform.workbenchUi.CentredText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.MenuBar
import kotlinx.serialization.json.JsonPrimitive
import org.splashform.workbenchUi.ConsoleFrame
import org.splashform.workbenchUi.HorizontalSplitPane
import org.splashform.workbenchUi.ToolButton
import org.splashform.workbenchUi.TreeItem
import org.splashform.workbenchUi.TreeView
import org.splashform.workbenchUi.toolIcons

/**
 * The window of the publishing jobs, while [PublishState.isOpen]: a tree of the jobs by kind;
 * the settings of the job selected, to edit, save, and execute; and a console of the output of
 * the jobs run.
 */
@Composable
fun PublishWindow(state: PublishState, icon: Painter) {
    ToolWindow(
        state,
        PUBLISH_WINDOW_TITLE,
        icon,
        PUBLISH_WINDOW_WIDTH,
        PUBLISH_WINDOW_HEIGHT,
        menuBar = {
            OnWindowFocus { state.app.reloadConfigIfChanged() }
            PublishMenuBar(state)
        }
    ) {
        PublishContent(state)
        state.confirmation?.let { it -> ConfirmationDialog(it, onAnswer = { answer -> state.answerConfirmation(answer) }) }
        state.namingKind?.let { it -> JobNameDialog(state, it) }
    }
}

// ---- Menus ----

@Composable
private fun FrameWindowScope.PublishMenuBar(state: PublishState) {
    MenuBar {
        Menu("File", mnemonic = 'F') {
            Item("Save", shortcut = KeyShortcut(Key.S, ctrl = true), enabled = state.isModified) { state.save() }
            Separator()
            Item("Close", shortcut = KeyShortcut(Key.W, ctrl = true)) { state.close() }
        }
        Menu("Job", mnemonic = 'J') {
            Item("New job...", enabled = state.selectedKind != null) { state.newJob() }
            Item("Delete job", enabled = state.selectedJob != null && state.runningJob == null) { state.deleteJob() }
            Separator()
            Item("Execute", shortcut = KeyShortcut(Key.F5), enabled = state.canExecute) { state.execute() }
        }
    }
}

// ---- Content ----

@Composable
private fun PublishContent(state: PublishState) {
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            PublishToolBar(state)
            HorizontalDivider()
            HorizontalSplitPane(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                initialFirstWidth = 240.dp,
                first = {
                    TreeView(
                        state = state.treeState,
                        modifier = Modifier.fillMaxSize().padding(4.dp),
                        selectedId = state.selectedItem?.id,
                        onSelect = { it -> state.select(it) },
                        icon = { it -> jobTreeIcon(it) }
                    )
                },
                second = {
                    // the output of the jobs, as the consoles of the main windows: pinned under the job, or lying over it
                    ConsoleFrame(
                        state.console,
                        state.isConsoleExpanded,
                        onToggle = { state.isConsoleExpanded = !state.isConsoleExpanded },
                        pinned = state.isConsolePinned,
                        onPinToggle = { state.isConsolePinned = !state.isConsolePinned },
                        modifier = Modifier.fillMaxSize(),
                        title = "Output"
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            when (val job = state.selectedJob) {
                                null -> CentredText(if (state.selectedKind != null) "Job > New job... to add a job" else "Select a job")
                                else -> JobForm(state, job)
                            }
                        }
                    }
                }
            )
        }
    }
}

/** The icon of [item] of the tree of the jobs: a cog for a kind of jobs, a document for a job. */
@Composable
private fun jobTreeIcon(item: TreeItem): Painter? =
    when (item.payload) {
        is PublisherKind -> toolIcons.painter(JOB_KIND_ICON)
        is JobId -> toolIcons.painter(JOB_ICON)
        else -> null
    }

@Composable
private fun PublishToolBar(state: PublishState) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        ToolButton("add", "New job...", enabled = state.selectedKind != null) { state.newJob() }
        ToolButton("delete", "Delete job", enabled = state.selectedJob != null && state.runningJob == null) { state.deleteJob() }
        VerticalDivider(Modifier.height(16.dp).padding(horizontal = 6.dp))
        ToolButton("save", "Save", enabled = state.isModified) { state.save() }
        ToolButton("run", "Execute", enabled = state.canExecute) { state.execute() }
    }
}

/** The settings of [job] (those of the [PublishState.draft]), and the buttons to save and execute it. */
@Composable
private fun JobForm(state: PublishState, job: JobId) {
    // the check boxes need not be as large as on a touch screen
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("${job.kind.title} job ${job.name}", style = MaterialTheme.typography.titleMedium)
            job.kind.parameters.forEach { it -> ParameterControl(state, it) }
            JobButtons(state)
        }
    }
}

@Composable
private fun JobButtons(state: PublishState) {
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { state.save() }, enabled = state.isModified) { Text("Save") }
        Button(onClick = { state.execute() }, enabled = state.canExecute) { Text("Execute") }
        when {
            state.runningJob != null -> {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Text("Running ${state.runningJob?.name} ...", style = MaterialTheme.typography.bodyMedium)
            }
            state.message != null -> Text(state.message ?: "", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** The control of [parameter] of the job selected, editing the [PublishState.draft]. */
@Composable
private fun ParameterControl(state: PublishState, parameter: JobParameter) {
    when (parameter.type) {
        JobParameterType.REPOSITORY -> {
            val referenceModels = state.app.config.referenceModels
            val value = parameter.stringIn(state.draft)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceControl(parameter, value, referenceModels.keys.toList(), isError = value !in referenceModels) { it -> state.edit(parameter, JsonPrimitive(it)) }
                Text(
                    referenceModels[value] ?: "not a reference model of the config",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (value in referenceModels) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                )
            }
        }
        JobParameterType.DIRECTORY -> {
            val value = parameter.stringIn(state.draft)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = value,
                    onValueChange = { it -> state.edit(parameter, JsonPrimitive(it)) },
                    label = { Text(parameter.label) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { Platform.chooseDirectory(value, parameter.label)?.let { it -> state.edit(parameter, JsonPrimitive(it)) } }) {
                    Text("Browse...")
                }
            }
        }
        JobParameterType.BOOLEAN -> {
            val checked = parameter.booleanIn(state.draft)
            Row(
                Modifier.clickable { state.edit(parameter, JsonPrimitive(!checked)) }.padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Checkbox(checked = checked, onCheckedChange = { it -> state.edit(parameter, JsonPrimitive(it)) })
                Text(parameter.label, style = MaterialTheme.typography.bodyMedium)
            }
        }
        JobParameterType.CHOICE ->
            ChoiceControl(parameter, parameter.stringIn(state.draft), parameter.choices, isError = false) { it -> state.edit(parameter, JsonPrimitive(it)) }
    }
}

/** The label of [parameter], and a drop down button of its [value], to choose one of [choices]. */
@Composable
private fun ChoiceControl(parameter: JobParameter, value: String, choices: List<String>, isError: Boolean, onChoose: (String) -> Unit) {
    var isExpanded by remember(parameter) { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(parameter.label, Modifier.width(CHOICE_LABEL_WIDTH.dp), style = MaterialTheme.typography.bodyMedium)
        Box {
            OutlinedButton(onClick = { isExpanded = true }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp), modifier = Modifier.height(32.dp)) {
                Text("${value.ifEmpty { NO_VALUE }} $DROP_DOWN_ARROW", color = if (isError) MaterialTheme.colorScheme.error else Color.Unspecified)
            }
            DropdownMenu(expanded = isExpanded, onDismissRequest = { isExpanded = false }) {
                choices.forEach { it ->
                    DropdownMenuItem(text = { Text(it) }, onClick = {
                        onChoose(it)
                        isExpanded = false
                    })
                }
            }
        }
    }
}

/** Asks for the name of a new job of [kind] (see [PublishState.namingKind]). */
@Composable
private fun JobNameDialog(state: PublishState, kind: PublisherKind) {
    var name by remember { mutableStateOf("") }
    val error = state.nameError(name)
    val focusRequester = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = { state.answerName(null) },
        title = { Text("New ${kind.title} job") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { it -> name = it },
                label = { Text("Name") },
                singleLine = true,
                isError = error != null && name.isNotEmpty(),
                supportingText = { if (name.isNotEmpty()) error?.let { it -> Text(it) } },
                modifier = Modifier.focusRequester(focusRequester).onPreviewKeyEvent { it ->
                    when {
                        it.type == KeyEventType.KeyDown && it.key == Key.Enter && error == null -> {
                            state.answerName(name)
                            true
                        }
                        else -> false
                    }
                }
            )
        },
        confirmButton = { TextButton(onClick = { state.answerName(name) }, enabled = error == null) { Text("Add") } },
        dismissButton = { TextButton(onClick = { state.answerName(null) }) { Text("Cancel") } }
    )
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
}

private const val PUBLISH_WINDOW_TITLE: String = "BMM Workbench - Publish"
private const val CHOICE_LABEL_WIDTH: Int = 200
private const val NO_VALUE: String = "(none)"
private const val JOB_KIND_ICON: String = "settings"
private const val JOB_ICON: String = "document"
private const val PUBLISH_WINDOW_WIDTH: Int = 1000
private const val PUBLISH_WINDOW_HEIGHT: Int = 700
