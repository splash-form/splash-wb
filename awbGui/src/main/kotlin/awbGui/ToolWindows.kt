package org.splashform.awbGui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import java.awt.Desktop
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.splashform.archetypeCompiler.ArchetypeExportSummary
import org.splashform.archetypeCompiler.ExportOutput
import org.splashform.swt.SwtRmAttributes
import org.splashform.archetypeGraph.KgSourceForm
import org.splashform.archetypeIkm.IkmCatalogue
import org.splashform.archetypeIkm.IkmLibraryExporter
import org.splashform.archetypeLibrary.ArchetypeLibraryInterface
import org.splashform.archetypeLibrary.BuildTracker
import org.splashform.archetypeReporting.ArchetypeReportSummary
import org.splashform.archetypeReporting.ReportOutput
import org.splashform.grammarUtils.Logger

/**
 * The tools of a library, each in a window of its own (see [LibraryToolState]), writing their
 * outputs under [dirName] in the library root.
 */
enum class LibraryTool(val title: String, val action: String, val dirName: String) {
    EXPORT("Export", "Export", ArchetypeLibraryInterface.GENERATED_FILES_DIR),
    REPORTS("Reports", "Write the reports", ArchetypeLibraryInterface.REPORTS_DIR),
    KNOWLEDGE_GRAPH("Knowledge graph", "Generate", ArchetypeLibraryInterface.KG_DIR)
}

/** The progress of a run of a tool: [step] (e.g. "Exporting"), [done] archetypes of [total] (0 if not known yet). */
data class ToolProgress(val step: String, val done: Int, val total: Int)

/**
 * The result of a run of a tool: its [lines] of summary, the [directory] written (to open it), and
 * whether it [failed].
 */
data class ToolResult(val lines: List<String>, val directory: File?, val failed: Boolean = false)

/**
 * The state of the window of the [tool] of the library of the window [state]: open or not, and
 * its run (in the application's scope, so that closing the window does not stop it; with the
 * compiler, so not at the same time as a compile). Its settings are the [OutputSettings] of the
 * config, the same for all libraries ([settings]), saved in the config file on each run.
 */
class LibraryToolState(state: LibraryState, tool: LibraryTool) {

    val state: LibraryState = state

    val tool: LibraryTool = tool

    var isOpen: Boolean by mutableStateOf(false)

    // ---- Settings ----

    /** The settings of the outputs of the tools. */
    val settings: OutputSettings
        get() = state.app.config.outputs

    /** Change the [settings] to the result of [change] on them (kept in the config, saved on the next run, or on exit). */
    fun update(change: (OutputSettings) -> OutputSettings) {
        state.app.config.outputs = change(settings)
    }

    /** True if some output of the tool is chosen. */
    val hasOutputs: Boolean
        get() = when (tool) {
            LibraryTool.EXPORT -> settings.exports.isNotEmpty()
            LibraryTool.REPORTS -> settings.reports.isNotEmpty()
            LibraryTool.KNOWLEDGE_GRAPH -> settings.isSimpleKg || settings.isIkm
        }

    // ---- Run ----

    var progress: ToolProgress? by mutableStateOf(null)
        private set

    var result: ToolResult? by mutableStateOf(null)
        private set

    val isRunning: Boolean
        get() = progress != null

    @Volatile
    private var isCancelled: Boolean = false

    fun open() {
        isOpen = true
    }

    /** Stop the run under way (once the archetype being processed is done). */
    fun cancel() {
        isCancelled = true
    }

    /** Run the tool with its [settings], first saved in the config file. */
    fun run() {
        val libraryInterface = state.libraryInterface ?: return
        if (isRunning || !hasOutputs)
            return
        val runSettings = settings
        state.app.saveOutputs(runSettings)
        isCancelled = false
        result = null
        progress = ToolProgress("Waiting for the compiler", 0, 0)
        state.app.scope.launch {
            val lines = runCatching {
                state.app.useCompiler {
                    withContext(Dispatchers.IO) {
                        when (tool) {
                            LibraryTool.EXPORT -> export(libraryInterface, runSettings)
                            LibraryTool.REPORTS -> report(libraryInterface, runSettings)
                            LibraryTool.KNOWLEDGE_GRAPH -> knowledgeGraph(libraryInterface, runSettings)
                        }
                    }
                }
            }
            result = lines.fold(
                onSuccess = { it -> it },
                onFailure = { it ->
                    Logger.error { "${tool.title} of ${state.libraryName} failed: $it" }
                    ToolResult(listOf("Failed: ${it.message ?: it}"), null, failed = true)
                }
            )
            progress = null
        }
    }

    private fun export(libraryInterface: ArchetypeLibraryInterface, settings: OutputSettings): ToolResult {
        val summary = libraryInterface.export(settings.exports, settings.exportCoding.idCoding, tracker("Exporting"), settings.swtRmAttributes)
        val dirs = ExportOutput.entries.filter { it -> it in settings.exports }.joinToString(", ") { it -> it.dirName }
        return ToolResult(exportLines(summary, dirs), outputDir(libraryInterface))
    }

    private fun report(libraryInterface: ArchetypeLibraryInterface, settings: OutputSettings): ToolResult {
        val summary = libraryInterface.report(settings.reports, tracker("Writing the reports"))
        return ToolResult(reportLines("Reports", tool.dirName, summary) + stoppedLines(), outputDir(libraryInterface))
    }

    private fun knowledgeGraph(libraryInterface: ArchetypeLibraryInterface, settings: OutputSettings): ToolResult {
        val lines = mutableListOf<String>()
        if (settings.isSimpleKg) {
            val graph = libraryInterface.exportKnowledgeGraph(settings.kgForm, tracker = tracker("Writing the knowledge graph"))
            lines += reportLines("Knowledge graph (${settings.kgForm.name.lowercase()})", tool.dirName, graph)
        }
        if (settings.isIkm && !isCancelled) {
            progress = ToolProgress("Writing the IKM ontologies", 0, 0)
            val languages = IkmLibraryExporter.parseLanguages(settings.ikmLanguages)
            val ikm = libraryInterface.exportIkm(settings.kgForm, optDefinitions = settings.isIkmOptDefinitions, languages = languages)
            lines += reportLines("IKM ontologies (${languages.ifEmpty { listOf("original language") }.joinToString(", ")})", tool.dirName, ikm) +
                "with ${IkmCatalogue.FILE_NAME}, for a directory with the RM and IKM ontologies"
        }
        return ToolResult(lines + stoppedLines(), outputDir(libraryInterface))
    }

    private fun outputDir(libraryInterface: ArchetypeLibraryInterface): File = File(libraryInterface.rootPath, tool.dirName)

    private fun stoppedLines(): List<String> = listOfNotNull("Stopped".takeIf { _ -> isCancelled })

    private fun exportLines(summary: ArchetypeExportSummary, dirs: String): List<String> =
        listOfNotNull(
            "${if (isCancelled) "Stopped: exported" else "Exported"} ${summary.filesWritten} files, to $dirs",
            "${summary.invalidSkipped} archetypes not valid, so not exported".takeIf { _ -> summary.invalidSkipped > 0 },
            "${summary.failed} archetypes failed (see the console)".takeIf { _ -> summary.failed > 0 },
            "ADL 1.4 codes restored".takeIf { _ -> summary.adl14CodesRestored },
            "${summary.unrestoredCodes.values.sumOf { it -> it.size }} codes in ${summary.unrestoredCodes.size} archetypes could not be restored to ADL 1.4"
                .takeIf { _ -> summary.unrestoredCodes.isNotEmpty() }
        )

    private fun reportLines(what: String, dir: String, summary: ArchetypeReportSummary): List<String> =
        listOfNotNull(
            "$what in $dir: ${summary.filesWritten} files, of ${summary.archetypesProcessed} archetypes",
            "${summary.failed} failed (see the console)".takeIf { _ -> summary.failed > 0 }
        )

    /** A tracker of the build of [step], updating [progress], and stopping it once cancelled. */
    private fun tracker(step: String): BuildTracker {
        var total = 0
        return BuildTracker(
            onStart = { it ->
                total = it
                progress = ToolProgress(step, 0, it)
            },
            onProgress = { it -> if (it > 0) progress = ToolProgress(step, it, total) },
            isCancelled = { isCancelled }
        )
    }
}

// ---- Output tables ----

/** A column of an output grid: its [title], and its [width] in dp (null for the rest of the width). */
data class GridColumn(val title: String, val width: Int?)

/**
 * A row of an output grid: its [cells] (one per column), and whether it [isChosen]; [onToggle]
 * changes that. A row with [isChosen] null continues the output of the row before (e.g. with
 * another of its files), and has no tick box.
 */
data class GridRow(val cells: List<String>, val isChosen: Boolean?, val onToggle: () -> Unit = {}) {
    companion object {
        /** A row continuing that of an output, with [cells]. */
        fun continuation(cells: List<String>): GridRow = GridRow(cells, null)
    }
}

/** The columns of the exports grid. */
private val EXPORT_COLUMNS: List<GridColumn> = listOf(
    GridColumn("Export", 110), GridColumn("Form", 50), GridColumn("Format", 60), GridColumn("Location", 140), GridColumn("Purpose", null)
)

/** The columns of the reports and knowledge graph grids. */
private val REPORT_COLUMNS: List<GridColumn> = listOf(
    GridColumn("Report", 170), GridColumn("Format", 85), GridColumn("Filename", 340), GridColumn("Purpose", null)
)

/** The title and purpose of [output]. */
private fun exportCells(output: ExportOutput): List<String> {
    val (title, purpose) = when (output) {
        ExportOutput.ADL2_DIFF -> "ADL2 diff" to "Round-trip tool testing"
        ExportOutput.ADL2_FLAT -> "ADL2 flat" to ""
        ExportOutput.ADL2_OPT -> "ADL2 opt2" to "Review, code-gen"
        ExportOutput.ADL2_OPT_RM -> "ADL2 opt2+rm" to "Review, code-gen, opt diff"
        ExportOutput.JSON_DIFF -> "JSON diff" to "Compiler cache (always ADL 2-coded)"
        ExportOutput.JSON_FLAT -> "JSON flat" to "Operational use"
        ExportOutput.JSON_OPT -> "JSON opt2" to "Operational use, code-gen"
        ExportOutput.JSON_OPT_RM -> "JSON opt2+rm" to "Operational use, code-gen"
        ExportOutput.SWT_FLAT -> "SWT flat" to "Example data, form building"
        ExportOutput.SWT_STRUCTURED -> "SWT structured" to "Example data, form building"
    }
    val format = if (output.syntax.isSwt) "json" else output.syntax.name.lowercase()
    return listOf(title, output.kind.dirName, format, output.dirName, purpose)
}

/** The title, format and purpose of [output], and its file name. */
private fun reportCells(output: ReportOutput): List<String> {
    val (title, format, purpose) = when (output) {
        ReportOutput.STATS_JSON -> Triple("Library stats (json)", "json", "Full statistical content & compilation report")
        ReportOutput.STATS_MARKDOWN -> Triple("Library stats (md)", "markdown", "Human readable statistical report")
        ReportOutput.LIBRARY_ELEMENTS -> Triple("Library elements", "csv", "Every archetype node, path, description")
        ReportOutput.SPECIALISATION_GRAPH -> Triple("Specialisation graph", "csv", "Archetype -> parent map (inheritance graph)")
        ReportOutput.ARCHETYPE_TEMPLATE_MAP -> Triple("Archetype/template map", "csv", "Where archetypes are used in templates")
        ReportOutput.VALUE_SETS -> Triple("Value sets report", "json", "All internal value sets of library")
        ReportOutput.TERMINOLOGY_BINDINGS -> Triple("Terminology bindings", "csv", "Map for each terminology to archetype nodes")
        ReportOutput.TEMPLATE_MISSING_CODES -> Triple("Template missing codes", "json", "Missing bindings for id-codes in all artefacts")
    }
    return listOf(title, format, output.fileName, purpose)
}

// ---- Windows ----

/** The windows of the tools of the library of the window [state] that are open. */
@Composable
fun LibraryToolWindows(state: LibraryState, icon: Painter) {
    listOf(state.exportTool, state.reportsTool, state.knowledgeGraphTool).filter { it -> it.isOpen }.forEach { it -> LibraryToolWindow(it, icon) }
    TodoToolWindow(state.todoTool, icon)
    Adl14CodesToolWindow(state.adl14CodesTool, icon)
    Adl14ToolWindow(state.adl14Tool, icon)
}

/** The window of [tool]: its settings, a button to run it (or stop it), its progress, and its result. */
@Composable
private fun LibraryToolWindow(tool: LibraryToolState, icon: Painter) {
    val windowState = rememberWindowState(position = WindowPosition.PlatformDefault, size = DpSize(TOOL_WINDOW_WIDTH.dp, TOOL_WINDOW_HEIGHT.dp))
    Window(
        onCloseRequest = { tool.isOpen = false },
        title = "${tool.tool.title} - ${tool.state.libraryName ?: ""}",
        icon = icon,
        state = windowState
    ) {
        AwbTheme {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LibraryLine(tool.state)
                    HorizontalDivider()
                    Text("${tool.tool.title} (${tool.tool.dirName}/)", fontWeight = FontWeight.SemiBold)
                    when (tool.tool) {
                        LibraryTool.EXPORT -> ExportSettings(tool)
                        LibraryTool.REPORTS -> ReportSettings(tool)
                        LibraryTool.KNOWLEDGE_GRAPH -> KnowledgeGraphSettings(tool)
                    }
                    Note("Under the library root; the files of the outputs ticked are written afresh, the other files are kept")
                    HorizontalDivider()
                    RunControls(tool)
                    tool.progress?.let { it -> ProgressLine(it) }
                    tool.result?.let { it -> ResultLines(it) }
                }
            }
        }
    }
}

@Composable
internal fun LibraryLine(state: LibraryState) {
    Column {
        Text(state.libraryName ?: "No library", fontWeight = FontWeight.SemiBold)
        state.libraryInterface?.let { it ->
            Text(it.rootPath, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ExportSettings(tool: LibraryToolState) {
    val exports = tool.settings.exports
    OutputGrid(EXPORT_COLUMNS, ExportOutput.entries.map { output ->
        GridRow(exportCells(output), output in exports) {
            tool.update { it -> it.copy(exports = if (output in it.exports) it.exports - output else it.exports + output) }
        }
    })
    Choices("Coding", ExportCoding.entries, tool.settings.exportCoding, { it -> it.title }) { coding -> tool.update { it -> it.copy(exportCoding = coding) } }
    Choices("SWT RM attributes", SwtRmAttributes.entries, tool.settings.swtRmAttributes, { it -> it.title }) { choice ->
        tool.update { it -> it.copy(swtRmAttributes = choice) }
    }
}

@Composable
private fun ReportSettings(tool: LibraryToolState) {
    val reports = tool.settings.reports
    OutputGrid(REPORT_COLUMNS, ReportOutput.entries.map { output ->
        GridRow(reportCells(output), output in reports) {
            tool.update { it -> it.copy(reports = if (output in it.reports) it.reports - output else it.reports + output) }
        }
    })
}

@Composable
private fun KnowledgeGraphSettings(tool: LibraryToolState) {
    val settings = tool.settings
    val libraryInterface = tool.state.libraryInterface
    val library = tool.state.library
    val ikmFiles = remember(libraryInterface, library) {
        when {
            libraryInterface != null && library != null -> libraryInterface.ikmFileNames(library)
            else -> emptyList()
        }
    }
    val ontologyFiles = ikmFiles.ifEmpty { listOf("ikm-<RM>-<library>.owl") }
    OutputGrid(REPORT_COLUMNS, listOf(
        GridRow(listOf("Simple KG", "csv", "description.csv", "All archetype nodes: archetype ID, path, description"), settings.isSimpleKg) {
            tool.update { it -> it.copy(isSimpleKg = !it.isSimpleKg) }
        },
        GridRow.continuation(listOf("", "csv", "relation.csv", "All archetype specialises and uses relations")),
        GridRow(listOf("IKM ontology", "owl-rdf", ontologyFiles.first(), "Representation of entire library as IKM ontology"), settings.isIkm) {
            tool.update { it -> it.copy(isIkm = !it.isIkm) }
        }
    ) + ontologyFiles.drop(1).map { it -> GridRow.continuation(listOf("", "owl-rdf", it, "")) } +
        GridRow.continuation(listOf("", "xml", IkmCatalogue.FILE_NAME, "Catalogue of the ontologies, for Protégé")))
    Choices("Graph from", KgSourceForm.entries, settings.kgForm, { it -> it.name.lowercase().replaceFirstChar { c -> c.uppercase() } }) { form ->
        tool.update { it -> it.copy(kgForm = form) }
    }
    if (settings.isIkm) {
        SettingRow("IKM languages") {
            OutlinedTextField(
                value = settings.ikmLanguages,
                onValueChange = { text -> tool.update { it -> it.copy(ikmLanguages = text) } },
                modifier = Modifier.width(LANGUAGES_FIELD_WIDTH.dp),
                singleLine = true,
                placeholder = { Text("e.g. en, sv", fontFamily = FontFamily.Monospace) },
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
            )
            Note("blank: the original language of each archetype")
        }
        SettingRow("IKM OPTs") {
            ToggleChip("With their definitions", settings.isIkmOptDefinitions) { tool.update { it -> it.copy(isIkmOptDefinitions = !it.isIkmOptDefinitions) } }
        }
    }
}

/** A grid of outputs, with [columns] after a column of tick boxes, and [rows], whose text wraps. */
@Composable
private fun OutputGrid(columns: List<GridColumn>, rows: List<GridRow>) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(GRID_SPACING.dp)) {
            Spacer(Modifier.width(CHECKBOX_SIZE.dp))
            columns.forEach { column ->
                GridCell(column) { Text(column.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold) }
            }
        }
        HorizontalDivider()
        rows.forEach { row ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(GRID_SPACING.dp)) {
                when (val isChosen = row.isChosen) {
                    null -> Spacer(Modifier.width(CHECKBOX_SIZE.dp))
                    else -> Checkbox(checked = isChosen, onCheckedChange = { _ -> row.onToggle() }, modifier = Modifier.size(CHECKBOX_SIZE.dp))
                }
                columns.zip(row.cells).forEach { (column, cell) ->
                    GridCell(column) { Text(cell, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
    }
}

/** A cell of [column] of a grid row, of its width, or of the rest of the row. */
@Composable
private fun RowScope.GridCell(column: GridColumn, content: @Composable () -> Unit) {
    val modifier = when (val width = column.width) {
        null -> Modifier.weight(1f)
        else -> Modifier.width(width.dp)
    }
    Column(modifier) { content() }
}

@Composable
internal fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The button to run [tool] (or stop it, while running), if some output is chosen. */
@Composable
private fun RunControls(tool: LibraryToolState) {
    val canRun = tool.state.libraryInterface != null && tool.hasOutputs
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        when {
            tool.isRunning -> OutlinedButton(onClick = { tool.cancel() }) { Text("Stop") }
            else -> {
                Button(onClick = { tool.run() }, enabled = canRun) { Text(tool.tool.action) }
                if (!tool.hasOutputs)
                    Note("Nothing ticked")
            }
        }
    }
}

@Composable
internal fun ProgressLine(progress: ToolProgress) {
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

@Composable
internal fun ResultLines(result: ToolResult) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SelectionContainer {
            Column {
                result.lines.forEach { it ->
                    Text(it, color = if (result.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                }
            }
        }
        result.directory?.takeIf { it -> it.isDirectory && Desktop.isDesktopSupported() }?.let { directory ->
            Spacer(Modifier.height(4.dp))
            OutlinedButton(onClick = { runCatching { Desktop.getDesktop().open(directory) } }) { Text("Open folder") }
        }
    }
}

/** A setting of [label] whose value is one of [values], each shown by [title], [selected] highlighted. */
@Composable
private fun <T> Choices(label: String, values: List<T>, selected: T, title: (T) -> String, onChoose: (T) -> Unit) {
    SettingRow(label) {
        values.forEach { it -> ToggleChip(title(it), it == selected) { onChoose(it) } }
    }
}

@Composable
internal fun SettingRow(label: String, content: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, Modifier.width(SETTING_LABEL_WIDTH.dp), style = MaterialTheme.typography.bodyMedium)
        content()
    }
}

private const val TOOL_WINDOW_WIDTH: Int = 1040
private const val TOOL_WINDOW_HEIGHT: Int = 640
private const val SETTING_LABEL_WIDTH: Int = 120
private const val LANGUAGES_FIELD_WIDTH: Int = 360
private const val CHECKBOX_SIZE: Int = 28
private const val GRID_SPACING: Int = 12
