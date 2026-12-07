package org.splashform.awbGui

import org.splashform.workbenchUi.SubTabbedPane
import org.splashform.workbenchUi.subTabs
import org.splashform.workbenchUi.CentredText
import org.splashform.workbenchUi.ToggleChip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.splashform.aom2.model.archetype.Archetype
import org.splashform.aom2.model.constraint.ArchetypeConstraint
import org.splashform.aom2.model.constraint.CAttribute
import org.splashform.aom2.model.constraint.CObject
import org.splashform.archetypeLibrary.ArchLibArchetype
import org.splashform.archetypeLibrary.ArchLibTemplate
import org.splashform.workbenchUi.TableColumn
import org.splashform.workbenchUi.TableView
import org.splashform.workbenchUi.TabsState

/** The sub-tabs of the Interface tab of an archetype. */
enum class InterfaceTab(val title: String) {
    PATHS("ADL2 paths"),
    TAGS("Interface tags")
}

/** The paths of an archetype shown in its ADL2 paths: all, or those to nodes of some kind. */
enum class PathFilter(val title: String) {
    ALL("All"),
    LOCATABLE("Locatables"),
    DATA_VALUE("Data values"),
    PRIMITIVE("Primitives")
}

/** The separators of the segments of interface tags that can be chosen. */
enum class TagDelimiter(val title: String, val delimiter: String) {
    UNDERSCORE("a_b", "_"),
    HYPHEN("a-b", "-"),
    NONE("aB", "")
}

/**
 * The choices of a window as to how the interface of archetypes is shown, kept from one archetype
 * to the next: the paths shown ([pathFilter]), whether as logical paths (in the language shown),
 * and the [tagDelimiter] of interface tags.
 */
class InterfaceViewState {

    val tabs: TabsState = subTabs(InterfaceTab.entries.map { it -> it.name to it.title })

    var pathFilter: PathFilter by mutableStateOf(PathFilter.ALL)

    var isLogicalPaths: Boolean by mutableStateOf(false)

    var tagDelimiter: TagDelimiter by mutableStateOf(TagDelimiter.UNDERSCORE)
}

/** A path of an archetype, with its logical form (if asked for), and the RM and AOM types of its node. */
data class PathRow(val path: String, val shownPath: String, val rmType: String, val aomType: String)

/** A path of an archetype with its interface tag. */
data class TagRow(val path: String, val tag: String)

/**
 * The interface of [archetype], differential or flat as chosen in [state] (flat only if it is
 * valid; for a template, its operational template), in the sub-tab selected of [view]: its ADL2
 * paths, or its interface tags.
 */
@Composable
fun InterfaceView(state: LibraryState, archetype: ArchLibArchetype, view: InterfaceViewState) {
    when (val form = interfaceForm(state, archetype)) {
        null -> CentredText(if (archetype.compileAttempted) "Not parsed: ${archetype.compilationState.displayName.lowercase()} (see Validity)" else "Not compiled yet")
        else -> SubTabbedPane(view.tabs) { tab ->
            when (tab) {
                InterfaceTab.TAGS.name -> TagsView(state, archetype, form, view)
                else -> PathsView(state, archetype, form, view)
            }
        }
    }
}

/** Whether the interface of [archetype] is shown in differential form (true), flat (false), or cannot be (null). */
private fun interfaceForm(state: LibraryState, archetype: ArchLibArchetype): InterfaceForm? =
    when {
        state.isFlatView && archetype.isValid -> InterfaceForm.FLAT
        archetype.differentialArchetype != null -> InterfaceForm.DIFFERENTIAL
        else -> null
    }

private enum class InterfaceForm(val isDifferential: Boolean) {
    DIFFERENTIAL(true),
    FLAT(false)
}

// ---- ADL2 paths ----

@Composable
private fun PathsView(state: LibraryState, archetype: ArchLibArchetype, form: InterfaceForm, view: InterfaceViewState) {
    val language = shownLanguage(state, archetype)
    Column(Modifier.fillMaxSize()) {
        OptionsBar {
            PathFilter.entries.forEach { it -> ToggleChip(it.title, view.pathFilter == it) { view.pathFilter = it } }
            Spacer(Modifier.width(12.dp))
            ToggleChip("Physical", !view.isLogicalPaths) { view.isLogicalPaths = false }
            ToggleChip("Logical", view.isLogicalPaths) { view.isLogicalPaths = true }
        }
        HorizontalDivider()
        val rows = generatedValue(state, archetype, form, view.pathFilter, view.isLogicalPaths, language) {
            pathRows(archetype, form.isDifferential, view.pathFilter, if (view.isLogicalPaths) language else null)
        }
        GeneratedContent(rows) { it ->
            when {
                it.isEmpty() -> CentredText("No paths")
                else -> TableView(
                    it,
                    listOf(
                        // with its codes as shown (see CodeDisplay)
                        TableColumn("Path", 0.62f, monospace = true) { row -> state.codeDisplay.text(row.shownPath, archetype) },
                        TableColumn("RM type", 0.2f, monospace = true) { row -> row.rmType },
                        TableColumn("AOM type", 0.18f, monospace = true) { row -> row.aomType }
                    ),
                    Modifier.fillMaxSize()
                )
            }
        }
    }
}

/**
 * The rows of the paths of [archetype] (differential if [isDifferential], else flat) passing
 * [filter], in path order; each also in logical form, in [language], if not null.
 */
fun pathRows(archetype: ArchLibArchetype, isDifferential: Boolean, filter: PathFilter, language: String?): List<PathRow> {
    val shown = interfaceArchetype(archetype, isDifferential)
    val paths = when (filter) {
        PathFilter.ALL -> archetype.allPaths(isDifferential)
        PathFilter.LOCATABLE -> archetype.locatablePaths(isDifferential)
        PathFilter.DATA_VALUE -> archetype.dataValuePaths(isDifferential)
        PathFilter.PRIMITIVE -> archetype.primitivePaths(isDifferential)
    }
    val pathMap = shown.pathMap
    return paths.sorted().map { path ->
        val node = pathMap[path]
        PathRow(
            path,
            language?.let { it -> runCatching { shown.annotatedPath(path, it, false) }.getOrDefault(path) } ?: path,
            node?.let { it -> rmTypeOf(it) } ?: "",
            node?.let { it -> aomTypeName(it) } ?: ""
        )
    }
}

/** The archetype whose interface is shown: the differential if [isDifferential], else the flat (for a template, its OPT). */
private fun interfaceArchetype(archetype: ArchLibArchetype, isDifferential: Boolean): Archetype =
    when {
        isDifferential -> requireNotNull(archetype.differentialArchetype) { "differential archetype" }
        archetype is ArchLibTemplate -> archetype.opt
        else -> requireNotNull(archetype.flatArchetype) { "flat archetype" }
    }

/** The RM type of [node]: of an object, its own; of an attribute, those of its children. */
private fun rmTypeOf(node: ArchetypeConstraint): String =
    when (node) {
        is CObject -> node.rmTypeName
        is CAttribute -> node.children.map { it -> it.rmTypeName }.distinct().joinToString(", ")
        else -> ""
    }

/** The name of the AOM class of [node], as in the AOM specification (e.g. `C_COMPLEX_OBJECT`). */
private fun aomTypeName(node: ArchetypeConstraint): String = aomTypeName(node::class.simpleName ?: "")

/** The AOM class name [className] (e.g. `CComplexObject`) as in the AOM specification (`C_COMPLEX_OBJECT`). */
fun aomTypeName(className: String): String =
    className.split(AOM_NAME_BREAK).joinToString("_") { it -> it.uppercase() }

/** Between the words of a class name, e.g. `C|Complex|Object`, `Archetype|Slot`. */
private val AOM_NAME_BREAK: Regex = Regex("(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])")

// ---- Interface tags ----

@Composable
private fun TagsView(state: LibraryState, archetype: ArchLibArchetype, form: InterfaceForm, view: InterfaceViewState) {
    val language = shownLanguage(state, archetype)
    Column(Modifier.fillMaxSize()) {
        OptionsBar {
            Text("Separator:", style = MaterialTheme.typography.labelMedium)
            TagDelimiter.entries.forEach { it -> ToggleChip(it.title, view.tagDelimiter == it) { view.tagDelimiter = it } }
        }
        HorizontalDivider()
        when (language) {
            null -> CentredText("No language")
            else -> {
                val rows = generatedValue(state, archetype, form, view.tagDelimiter, language) {
                    archetype.interfacePaths(form.isDifferential, language, view.tagDelimiter.delimiter)
                        .map { (path, tag) -> TagRow(path, tag) }
                        .sortedBy { it -> it.path }
                }
                GeneratedContent(rows) { it ->
                    when {
                        it.isEmpty() -> CentredText("No interface tags")
                        else -> TableView(
                            it,
                            listOf(
                                TableColumn("Path", 0.55f, monospace = true) { row -> state.codeDisplay.text(row.path, archetype) },
                                TableColumn("Interface tag", 0.45f, monospace = true) { row -> row.tag }
                            ),
                            Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

/** A row of the options of a view, over it. */
@Composable
private fun OptionsBar(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        content()
    }
}
