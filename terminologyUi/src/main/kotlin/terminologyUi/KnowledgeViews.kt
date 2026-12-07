package org.splashform.terminologyUi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.splashform.terminology.MeasurableProperty
import org.splashform.terminology.MeasurementUnit
import org.splashform.terminology.TerminologyAccess
import org.splashform.workbenchUi.IconImage
import org.splashform.workbenchUi.MiniTabs
import org.splashform.workbenchUi.TableColumn
import org.splashform.workbenchUi.TableView
import org.splashform.workbenchUi.Tab
import org.splashform.workbenchUi.TreeItem
import org.splashform.workbenchUi.TreeSource
import org.splashform.workbenchUi.TreeState
import org.splashform.workbenchUi.TreeView
import java.io.File

/** The id of the tab of [resource] in a workbench (see [knowledgeTab]). */
fun knowledgeTabId(resource: KnowledgeResource): String = KNOWLEDGE_TAB_PREFIX + resource.key

/** The resource of the tab [tabId] (see [knowledgeTabId]); null if not the tab of a knowledge resource. */
fun knowledgeResourceOfTab(tabId: String): KnowledgeResource? =
    if (tabId.startsWith(KNOWLEDGE_TAB_PREFIX)) KnowledgeResource.ofKey(tabId.removePrefix(KNOWLEDGE_TAB_PREFIX)) else null

private const val KNOWLEDGE_TAB_PREFIX: String = "knowledge/"

/**
 * The tab of [resource] for the tabs of a workbench: its view ([KnowledgeView]) of [state], in
 * the language [language] gives (read when shown, e.g. the workbench's language selected).
 */
fun knowledgeTab(state: KnowledgeState, resource: KnowledgeResource, language: () -> String?): Tab =
    Tab(knowledgeTabId(resource), resource.title, resource, icon = { KnowledgeIcons.painter(resource) }, tooltip = resource.title) {
        KnowledgeView(state, resource, language())
    }

/**
 * The view of the knowledge resource [resource] of [state], its texts in [language] (else `en`),
 * with the row of its focus ([KnowledgeState.focus]) highlighted.
 */
@Composable
fun KnowledgeView(state: KnowledgeState, resource: KnowledgeResource, language: String?) {
    // shown afresh when the repositories are read again
    state.revision
    val access = state.access
    val focus = state.focus[resource.key]
    Column(Modifier.fillMaxSize()) {
        ResourceHeader(resource, sourceOf(access, resource))
        when (resource) {
            KnowledgeResource.CodeSystems -> CodeSystemsView(access, focus)
            is KnowledgeResource.CodeSet -> CodeSetView(access, resource, focus)
            is KnowledgeResource.Terminology -> TerminologyView(access, resource, language, focus)
            is KnowledgeResource.ValueSet -> ValueSetView(access, resource, language)
            KnowledgeResource.PropertyUnits -> PropertyUnitsView(access, focus)
        }
    }
}

/** The file or directory [resource] is read from, relative to the root of its repository. */
private fun sourceOf(access: TerminologyAccess, resource: KnowledgeResource): File =
    when (resource) {
        KnowledgeResource.CodeSystems -> access.terminologies.rootDir
        is KnowledgeResource.CodeSet -> File(access.terminologies.rootDir, "${resource.issuer}/code_sets/${resource.id}")
        is KnowledgeResource.Terminology -> File(access.terminologies.rootDir, "${resource.issuer}/terminology")
        is KnowledgeResource.ValueSet -> File(access.terminologies.rootDir, "${resource.issuer}/value_sets/${resource.id}")
        KnowledgeResource.PropertyUnits -> access.units.rootDir
    }

@Composable
private fun ResourceHeader(resource: KnowledgeResource, source: File) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        KnowledgeIcons.painter(resource)?.let { it -> IconImage(it) }
        Text(resource.title, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
        Text(source.path, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun EmptyText(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---- Code systems ----

private class CodeSystemRow(cells: List<String>) {
    val cells: List<String> = cells
}

/** The registry of the code systems, and their aliases, in sub-tabs; the row of the code system [focus] highlighted. */
@Composable
private fun CodeSystemsView(access: TerminologyAccess, focus: String?) {
    val repository = access.terminologies
    var page by remember { mutableIntStateOf(0) }
    MiniTabs(listOf("Code systems", "Aliases"), page, { it -> page = it }, Modifier.padding(horizontal = 8.dp))
    when (page) {
        0 -> {
            val rows = repository.codeSystems.map { it -> CodeSystemRow(listOf(it.issuer, it.namespace, it.description, it.terminologyUri, it.codeUriRoot, it.fhirMap)) }
            TableView(rows, listOf(
                TableColumn("Issuer", 0.08f) { it -> it.cells[0] },
                TableColumn("Namespace", 0.16f, monospace = true) { it -> it.cells[1] },
                TableColumn("Description", 0.22f) { it -> it.cells[2] },
                TableColumn("Terminology URI", 0.2f, monospace = true) { it -> it.cells[3] },
                TableColumn("Code URI root", 0.2f, monospace = true) { it -> it.cells[4] },
                TableColumn("FHIR", 0.14f, monospace = true) { it -> it.cells[5] }
            ), Modifier.fillMaxSize().padding(8.dp), highlighted = rows.firstOrNull { it -> it.cells[1] == focus })
        }
        else -> {
            val rows = repository.aliases.map { it -> CodeSystemRow(listOf(it.alias, it.issuer, it.namespace)) }
            TableView(rows, listOf(
                TableColumn("Alias", 0.4f, monospace = true) { it -> it.cells[0] },
                TableColumn("Issuer", 0.2f) { it -> it.cells[1] },
                TableColumn("Namespace", 0.4f, monospace = true) { it -> it.cells[2] }
            ), Modifier.fillMaxSize().padding(8.dp), highlighted = rows.firstOrNull { it -> it.cells[2] == focus })
        }
    }
}

// ---- Code sets ----

private class CodeRow(code: String, description: String) {
    val code: String = code
    val description: String = description
}

@Composable
private fun CodeSetView(access: TerminologyAccess, resource: KnowledgeResource.CodeSet, focus: String?) {
    val codeSet = access.terminologies.codeSet(resource.issuer, resource.id) ?: return EmptyText("No code set ${resource.title}")
    val rows = codeSet.codes.map { (code, description) -> CodeRow(code, description) }
    TableView(rows, listOf(
        TableColumn("Code", 0.3f, monospace = true) { it -> it.code },
        TableColumn("Description", 0.7f) { it -> it.description }
    ), Modifier.fillMaxSize().padding(8.dp), highlighted = rows.firstOrNull { it -> it.code == focus })
}

// ---- Terminologies ----

private class ConceptRow(id: String, rubric: String, valueSets: String) {
    val id: String = id
    val rubric: String = rubric
    val valueSets: String = valueSets
}

/** The concepts of a terminology, in order of id (numeric first), their rubrics in one language, and the value sets they are in. */
@Composable
private fun TerminologyView(access: TerminologyAccess, resource: KnowledgeResource.Terminology, language: String?, focus: String?) {
    val terminology = access.terminologies.terminology(resource.issuer) ?: return EmptyText("${resource.issuer} has no terminology")
    val shown = KnowledgeState.shownLanguage(terminology, language)
    val rows = terminology.conceptIds.sortedWith(compareBy({ it -> it.toIntOrNull() ?: Int.MAX_VALUE }, { it -> it })).map { id ->
        ConceptRow(id, shown?.let { it -> terminology.rubric(id, it) }.orEmpty(), terminology.valueSetsOf(id).joinToString(", ") { it -> it.id })
    }
    Text(
        "Language: ${shown ?: "none"} (of ${terminology.languages.sorted().joinToString(", ")})",
        Modifier.padding(horizontal = 8.dp),
        style = MaterialTheme.typography.labelMedium
    )
    TableView(rows, listOf(
        TableColumn("Concept", 0.12f, monospace = true) { it -> it.id },
        TableColumn("Rubric", 0.5f) { it -> it.rubric },
        TableColumn("Value sets", 0.38f) { it -> it.valueSets }
    ), Modifier.fillMaxSize().padding(8.dp), highlighted = rows.firstOrNull { it -> it.id == focus })
}

/** The members of a value set, with their rubrics in one language. */
@Composable
private fun ValueSetView(access: TerminologyAccess, resource: KnowledgeResource.ValueSet, language: String?) {
    val terminology = access.terminologies.terminology(resource.issuer)
    val valueSet = terminology?.valueSet(resource.id) ?: return EmptyText("No value set ${resource.title}")
    val shown = KnowledgeState.shownLanguage(terminology, language)
    val rows = valueSet.members.map { id -> CodeRow(id, shown?.let { it -> terminology.rubric(id, it) }.orEmpty()) }
    TableView(rows, listOf(
        TableColumn("Concept", 0.2f, monospace = true) { it -> it.code },
        TableColumn("Rubric (${shown ?: "-"})", 0.8f) { it -> it.description }
    ), Modifier.fillMaxSize().padding(8.dp))
}

// ---- Units ----

/** The properties of the units repository, each with its units as children. */
private class PropertyUnitsTreeSource(access: TerminologyAccess) : TreeSource {

    val access: TerminologyAccess = access

    override fun roots(): List<TreeItem> =
        access.units.properties.map { it ->
            TreeItem(KnowledgeSearch.propertyRowKey(it.id), it.name, "", access.units.unitsOf(it).isNotEmpty(), it)
        }

    override fun children(item: TreeItem): List<TreeItem> {
        val property = item.payload as? MeasurableProperty ?: return emptyList()
        return access.units.unitsOf(property).map { it -> TreeItem(KnowledgeSearch.unitRowKey(property.id, it.symbol), it.symbol, "", false, it) }
    }
}

/**
 * The measurable properties, a flat tree, each expandable to its units, in a tree-table with the
 * details of each; the property or unit [focus] (a row key, see [KnowledgeSearch]) revealed and selected.
 */
@Composable
private fun PropertyUnitsView(access: TerminologyAccess, focus: String?) {
    val treeState = remember(access) { TreeState(PropertyUnitsTreeSource(access)) }
    var selectedId by remember(access) { mutableStateOf<String?>(null) }
    LaunchedEffect(treeState, focus) {
        val key = focus ?: return@LaunchedEffect
        val path = treeState.findPath { it -> it.id == key || (key.startsWith(UNIT_KEY_PREFIX) && key.startsWith(it.id.replace(PROPERTY_KEY_PREFIX, UNIT_KEY_PREFIX) + "/")) }
        if (path != null) {
            path.forEach { it -> if (it.hasChildren && it.id != key) treeState.expand(it) }
            selectedId = key
            treeState.scrollRequestId = key
        }
    }
    fun unitOf(item: TreeItem): MeasurementUnit? = item.payload as? MeasurementUnit
    TreeView(
        state = treeState,
        modifier = Modifier.fillMaxSize().padding(8.dp),
        selectedId = selectedId,
        onSelect = { it -> selectedId = it.id },
        icon = { it -> KnowledgeIcons.painter(if (it.payload is MeasurableProperty) KnowledgeIcons.UNITS else KnowledgeIcons.CODE_SET) },
        columns = listOf(
            TableColumn("Name", 0.24f) { it -> unitOf(it)?.name.orEmpty() },
            TableColumn("UCUM", 0.16f, monospace = true) { it -> unitOf(it)?.ucum.orEmpty() },
            TableColumn("Conversion", 0.1f) { it -> unitOf(it)?.conversion?.toString().orEmpty() },
            TableColumn("Coefficient", 0.1f) { it -> unitOf(it)?.coefficient?.toString().orEmpty() },
            TableColumn("Primary", 0.08f) { it -> if (unitOf(it)?.isPrimary == true) "yes" else "" },
            TableColumn("openEHR code", 0.1f) { it -> (it.payload as? MeasurableProperty)?.openehrCode.orEmpty() }
        ),
        treeColumnTitle = "Property / unit",
        treeColumnWeight = 0.22f
    )
}

private const val PROPERTY_KEY_PREFIX: String = "property/"
private const val UNIT_KEY_PREFIX: String = "unit/"
