package org.splashform.awbGui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.rememberWindowState
import java.awt.Desktop
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.splashform.adl14Converter.Adl14RepositoryConversionSummary
import org.splashform.adl14Converter.Adl14RepositoryConverter
import org.splashform.grammarUtils.Logger
import org.splashform.terminology.TerminologyEnv

// ---- State ----

/**
 * The tool converting the ADL 1.4 archetypes and templates (OET, Archetype Designer `.t.json`) of the library of the window
 * [state] (under `adl14/`) to legacy ADL 2 (`adl2/`), with the [Adl14RepositoryConverter], in a
 * window of its own while [isOpen]; only for a library that has an `adl14/` directory
 * ([isAvailable]). Each conversion writes the logs of the library, one per conversion
 * (archetypes, OET templates, .t.json templates: [Adl14RepositoryConverter.ARCHETYPE_LOG_FILE],
 * [Adl14RepositoryConverter.OET_LOG_FILE], [Adl14RepositoryConverter.TJSON_LOG_FILE]), replacing those of the previous
 * one. Once converted, the library is opened again (its new
 * sources shredded) and compiled, if [isReopening].
 */
class Adl14ToolState(state: LibraryState) {

    val state: LibraryState = state

    var isOpen: Boolean by mutableStateOf(false)

    /** Incremented to bring the window to the front. */
    var frontRequests: Int by mutableIntStateOf(0)
        private set

    // ---- Options ----

    /** True to convert the OET templates (`.oet`) as well as the archetypes. */
    var isConvertingTemplates: Boolean by mutableStateOf(true)

    /** True to convert the Archetype Designer templates (`.t.json`) too. */
    var isConvertingAdTemplates: Boolean by mutableStateOf(true)

    /** True to open the library again once converted (shredding its new sources), and compile it. */
    var isReopening: Boolean by mutableStateOf(true)

    // ---- Run ----

    var progress: ToolProgress? by mutableStateOf(null)
        private set

    var result: ToolResult? by mutableStateOf(null)
        private set

    val isRunning: Boolean
        get() = progress != null

    /** The converter of the library shown; null if none. */
    val converter: Adl14RepositoryConverter?
        get() = state.libraryInterface?.let { it -> Adl14RepositoryConverter(File(it.rootPath).absoluteFile, TerminologyEnv.availableAccess) }

    /** True if the library shown has ADL 1.4 sources (an `adl14/` directory, and a `_repo.json`). */
    val isAvailable: Boolean
        get() = converter?.isValid == true

    /** The directory of the logs of the conversions of the library shown; null if none shown. */
    val logsDir: File?
        get() = converter?.let { it -> File(it.repoDir, Adl14RepositoryConverter.LOGS_DIR) }

    fun open() {
        isOpen = true
        frontRequests++
    }

    /** Convert the library with the options set (with the compiler, so not at the same time as a compile), then open it again if [isReopening]. */
    fun run() {
        val converter = converter?.takeIf { it -> it.isValid } ?: return
        val libraryName = state.libraryName ?: return
        if (isRunning)
            return
        val convertTemplates = isConvertingTemplates
        val convertAdTemplates = isConvertingAdTemplates
        val reopen = isReopening
        result = null
        progress = ToolProgress("Waiting for the compiler", 0, 0)
        state.app.scope.launch {
            val outcome = runCatching {
                state.app.useCompiler {
                    withContext(Dispatchers.IO) {
                        TerminologyEnv.repositoryProblems().forEach { it -> Logger.warn { it } }
                        val summary = converter.convert(convertTemplates, convertAdTemplates) { step, done, total -> progress = ToolProgress(step, done, total) }
                        if (reopen) {
                            progress = ToolProgress("Shredding the new sources", 0, 0)
                            state.libraryInterface?.let { it ->
                                it.shred()
                                it.refreshLibrary()
                            }
                        }
                        summary
                    }
                }
            }
            result = outcome.fold(
                // the folder of the logs is opened by the button by Convert, not under the result
                onSuccess = { it -> ToolResult(resultLines(it, converter), null) },
                onFailure = { it ->
                    Logger.error { "ADL 1.4 conversion of $libraryName failed: $it" }
                    ToolResult(listOf("Failed: ${it.message ?: it}"), null, failed = true)
                }
            )
            progress = null
            if (reopen && outcome.isSuccess)
                state.openLibrary(libraryName)
        }
    }

    /**
     * The lines of the result of a conversion ([summary]): its statistics, the sources not
     * converted, those converted with errors (each with its errors), and where the log is.
     */
    private fun resultLines(summary: Adl14RepositoryConversionSummary, converter: Adl14RepositoryConverter): List<String> {
        val withErrors = summary.withErrors
        return listOf("${summary.statistics}, to ${Adl14RepositoryConverter.TARGET_DIR}/") +
            summary.failures.keys.take(MAX_FAILURES_SHOWN).map { it -> "    not converted: $it" } +
            listOfNotNull("    ... and ${summary.failures.size - MAX_FAILURES_SHOWN} more".takeIf { _ -> summary.failures.size > MAX_FAILURES_SHOWN }) +
            withErrors.entries.take(MAX_FAILURES_SHOWN).flatMap { (file, errors) ->
                listOf("    converted with errors: $file") + errors.map { it -> "        ${it.text}" }
            } +
            listOfNotNull(
                "    ... and ${withErrors.size - MAX_FAILURES_SHOWN} more converted with errors".takeIf { _ -> withErrors.size > MAX_FAILURES_SHOWN },
                "${summary.warnings.size - withErrors.size} sources converted with warnings only".takeIf { _ -> summary.warnings.size > withErrors.size },
                "The logs (of the last conversion) are " + summary.reports.joinToString(", ") { it -> File(converter.repoDir, it.logFile).path },
                "The library is opened again, and compiled".takeIf { _ -> isReopening }
            )
    }

    private companion object {
        const val MAX_FAILURES_SHOWN: Int = 20
    }
}

// ---- Window ----

/**
 * The window of the ADL 1.4 converter [tool], while it is open: the sources there are, the
 * options, a button to convert, its progress, and its result.
 */
@Composable
fun Adl14ToolWindow(tool: Adl14ToolState, icon: Painter) {
    if (!tool.isOpen)
        return
    Window(
        onCloseRequest = { tool.isOpen = false },
        title = "ADL 1.4 conversion - ${tool.state.libraryName ?: ""}",
        icon = icon,
        state = rememberWindowState(width = 900.dp, height = 600.dp)
    ) {
        LaunchedEffect(tool.frontRequests) { window.toFront() }
        AwbTheme {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LibraryLine(tool.state)
                    HorizontalDivider()
                    Text("ADL 1.4 conversion (${Adl14RepositoryConverter.SOURCE_DIR}/ to ${Adl14RepositoryConverter.TARGET_DIR}/)", fontWeight = FontWeight.SemiBold)
                    SourceCounts(tool)
                    SettingRow("Templates") {
                        ToggleChip("Convert the .oet templates", tool.isConvertingTemplates) { tool.isConvertingTemplates = !tool.isConvertingTemplates }
                        ToggleChip("Convert the .t.json templates", tool.isConvertingAdTemplates) { tool.isConvertingAdTemplates = !tool.isConvertingAdTemplates }
                    }
                    SettingRow("Afterwards") {
                        ToggleChip("Open the library again, and compile it", tool.isReopening) { tool.isReopening = !tool.isReopening }
                    }
                    Note("The .${Adl14RepositoryConverter.TARGET_EXTENSION} files in ${Adl14RepositoryConverter.TARGET_DIR}/ are replaced by those converted")
                    tool.logsDir?.let { it -> Note("The logs of the conversion (archetypes, .oet templates, .t.json templates) replace those of the last one, in ${it.path}") }
                    HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { tool.run() }, enabled = tool.isAvailable && !tool.isRunning) { Text("Convert") }
                        // shown afresh after a run, which may make the folder
                        tool.result.let { _ -> tool.logsDir }?.takeIf { it -> it.isDirectory && Desktop.isDesktopSupported() }?.let { dir ->
                            OutlinedButton(onClick = { runCatching { Desktop.getDesktop().open(dir) } }) { Text("Open log folder") }
                        }
                        if (!tool.isAvailable)
                            Note("No ${Adl14RepositoryConverter.SOURCE_DIR}/ directory in the library")
                    }
                    tool.progress?.let { it -> ProgressLine(it) }
                    tool.result?.let { it -> ResultLines(it) }
                }
            }
        }
    }
}

/** How many archetypes and templates (OET, .t.json) there are to convert. */
@Composable
private fun SourceCounts(tool: Adl14ToolState) {
    val converter = tool.converter
    val counts by produceState<Triple<Int, Int, Int>?>(null, converter?.repoDir, tool.result) {
        value = withContext(Dispatchers.IO) {
            converter?.takeIf { it -> it.isValid }?.let { it -> Triple(it.sourceFiles().size, it.templateFiles().size, it.adJsonTemplateFiles().size) }
        }
    }
    counts?.let { (archetypes, templates, adTemplates) ->
        Note("$archetypes archetypes (.${Adl14RepositoryConverter.SOURCE_EXTENSION}), $templates templates (.${Adl14RepositoryConverter.TEMPLATE_EXTENSION}), " +
            "$adTemplates templates (.${Adl14RepositoryConverter.AD_TEMPLATE_EXTENSION})")
    }
}
