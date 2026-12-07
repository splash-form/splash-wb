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
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.splashform.amm2Materializer.ArchetypeSection
import org.splashform.amm2Materializer.ArchetypeTodo
import org.splashform.amm2Materializer.DEFINITION_LOCATION
import org.splashform.amm2Materializer.ShreddedTodoFinder
import org.splashform.aom2.model.constraint.CObject
import org.splashform.archetypeLibrary.ArchLibArchetype
import org.splashform.archetypeLibrary.ArchLibTemplate
import org.splashform.archetypeLibrary.ArchetypeLibrary
import org.splashform.workbenchUi.TodoMark
import org.splashform.workbenchUi.TodoRow
import org.splashform.workbenchUi.TodoTable

// ---- The TODOs of an artefact ----

/** Where a `TODO` or `FIXME` is: [todo], in the shredded form of [archetype]. */
data class AwbTodoTarget(val archetype: ArchLibArchetype, val todo: ArchetypeTodo)

/**
 * The rows of the TODOs and FIXMEs of the shredded form of [archetype] (see [ShreddedTodoFinder]),
 * located by its id and the location of each, e.g. `<id>.description.details[en].purpose`; one
 * in the definition by the path of its node in the differential form of [archetype], if compiled
 * (else the node id), e.g. `<id>/data[id2]`.
 */
fun archetypeTodoRows(archetype: ArchLibArchetype): List<TodoRow<AwbTodoTarget>> =
    ShreddedTodoFinder.todos(File(archetype.sourcePath)).map { it ->
        TodoRow(TodoMark(it.tag, it.text, it.line), todoLocation(archetype, it), AwbTodoTarget(archetype, it))
    }

/** The location of [todo] in [archetype]. */
fun todoLocation(archetype: ArchLibArchetype, todo: ArchetypeTodo): String {
    val id = archetype.id.physicalId
    val nodeId = todo.nodeId
    return when {
        todo.section != ArchetypeSection.DEFINITION -> "$id.${todo.location}"
        nodeId == null -> "$id.$DEFINITION_LOCATION"
        else -> {
            val path = archetype.differentialArchetype?.pathMapFiltered { it -> it is CObject && it.nodeId == nodeId }?.keys?.minByOrNull { it -> it.length }
            "$id${path ?: "[$nodeId]"}"
        }
    }
}

/** The artefacts of [library], each once, with the overlays of its templates, in order of id. */
fun libraryArtefacts(library: ArchetypeLibrary?): List<ArchLibArchetype> {
    if (library == null)
        return emptyList()
    val result = linkedMapOf<String, ArchLibArchetype>()
    library.doAllArchetypes { it ->
        result[it.qualifiedName] = it
        if (it is ArchLibTemplate)
            it.overlays.forEach { overlay -> result[overlay.qualifiedName] = overlay }
    }
    return result.values.sortedBy { it -> it.id.physicalId }
}

// ---- State ----

/**
 * The tool of the `TODO`s and `FIXME`s of the artefacts of the library of the window [state] (in
 * their shredded forms: the texts that can be translated, and the comments of the definitions),
 * in a window of its own while [isOpen]: an artefact is scanned again whenever its files change
 * (checked every [POLL_MILLIS] while the window is open, e.g. once compiled after its source was
 * edited), or the library is compiled.
 */
class TodoToolState(state: LibraryState) {

    val state: LibraryState = state

    var isOpen: Boolean by mutableStateOf(false)

    /** Incremented to bring the window to the front. */
    var frontRequests: Int by mutableIntStateOf(0)
        private set

    var rows: List<TodoRow<AwbTodoTarget>> by mutableStateOf(emptyList())
        private set

    /** True once the artefacts have been scanned (for the library shown). */
    var isScanned: Boolean by mutableStateOf(false)
        private set

    /** The rows of each artefact scanned, by its qualified name, with the times its files were last changed when scanned. */
    private val scanned: MutableMap<String, Pair<Map<String, Long>, List<TodoRow<AwbTodoTarget>>>> = mutableMapOf()

    fun open() {
        isOpen = true
        frontRequests++
    }

    /**
     * Scan the artefacts of the library again while the window is open, those whose files have
     * changed since last scanned; the artefacts themselves are found again when the library or
     * its compile change.
     */
    suspend fun keepScanning() {
        var artefacts: List<ArchLibArchetype> = emptyList()
        var artefactsKey: Any? = null
        while (isOpen) {
            val library = state.library
            val key = listOf(library, state.compileRevision)
            if (key != artefactsKey) {
                artefacts = withContext(Dispatchers.IO) { libraryArtefacts(library) }
                artefactsKey = key
                // the paths of the nodes may have changed with the compile
                scanned.clear()
            }
            val newRows = withContext(Dispatchers.IO) { scan(artefacts) }
            if (newRows != null)
                rows = newRows
            isScanned = true
            delay(POLL_MILLIS)
        }
    }

    /** The rows of all [artefacts], those changed since last scanned scanned again; null if none changed. */
    private fun scan(artefacts: List<ArchLibArchetype>): List<TodoRow<AwbTodoTarget>>? {
        var changed = scanned.keys.retainAll(artefacts.map { it -> it.qualifiedName }.toSet())
        artefacts.forEach { it ->
            val stamps = ShreddedTodoFinder.stamps(File(it.sourcePath))
            if (scanned[it.qualifiedName]?.first != stamps) {
                scanned[it.qualifiedName] = stamps to archetypeTodoRows(it)
                changed = true
            }
        }
        return if (changed || !isScanned) artefacts.flatMap { it -> scanned[it.qualifiedName]?.second ?: emptyList() } else null
    }

    /**
     * Open the artefact of [row] at the page of its TODO: for one in the definition, its source,
     * at its line; else its description, terminology or annotations. The window of the library is
     * brought to the front.
     */
    fun openRow(row: TodoRow<AwbTodoTarget>) {
        val archetype = row.target.archetype
        val todo = row.target.todo
        val tabs = state.archetypeTabs
        when (todo.section) {
            ArchetypeSection.DEFINITION -> {
                tabs.show(archetype, ArchetypeTab.DEFINITION, DefinitionTab.SOURCE)
                state.definitionGoTo = SourceGoTo(archetype.qualifiedName, todo.line)
            }
            ArchetypeSection.TERMINOLOGY -> tabs.show(archetype, ArchetypeTab.TERMINOLOGY)
            ArchetypeSection.ANNOTATIONS -> tabs.show(archetype, ArchetypeTab.ANNOTATIONS)
            ArchetypeSection.LANGUAGE, ArchetypeSection.DESCRIPTION -> tabs.show(archetype, ArchetypeTab.DESCRIPTION)
        }
        state.app.windows.firstOrNull { it -> it.state === state }?.toFront()
    }

    companion object {
        const val POLL_MILLIS: Long = 2000
    }
}

/** The [line] (1-based) of a source of the artefact [qualifiedName] to go to. */
data class SourceGoTo(val qualifiedName: String, val line: Int)

// ---- Window ----

/** The window of the TODOs and FIXMEs of [tool], while it is open, on top of the other windows. A click on a location opens it in the page of its artefact. */
@Composable
fun TodoToolWindow(tool: TodoToolState, icon: Painter) {
    if (!tool.isOpen)
        return
    Window(
        onCloseRequest = { tool.isOpen = false },
        title = "TODO/FIXME - ${tool.state.libraryName ?: ""}",
        icon = icon,
        state = rememberWindowState(width = 1100.dp, height = 600.dp),
        // above the window of the library (or repository), brought to the front on a click on a location
        alwaysOnTop = true
    ) {
        LaunchedEffect(tool.frontRequests) { window.toFront() }
        LaunchedEffect(Unit) { tool.keepScanning() }
        AwbTheme {
            Surface(Modifier.fillMaxSize()) {
                TodoTable(
                    tool.rows,
                    { it -> tool.openRow(it) },
                    if (tool.isScanned) "No TODO or FIXME in the texts or definitions of the artefacts" else "Scanning the artefacts..."
                )
            }
        }
    }
}
