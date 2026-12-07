package org.splashform.awbGui

import org.splashform.workbenchUi.SubTabbedPane
import org.splashform.workbenchUi.CentredText
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.splashform.aom2.model.archetype.Archetype
import org.splashform.aom2.model.terminology.ArchetypeTerminology
import org.splashform.archetypeLibrary.ArchLibArchetype
import org.splashform.resource.AuthoredResource
import org.splashform.workbenchUi.TableColumn
import org.splashform.workbenchUi.TableView
import org.splashform.workbenchUi.TabsState

/** The sub-tabs of the terminology of an archetype. */
enum class TerminologyTab(val title: String) {
    DEFINITIONS("Definitions"),
    VALUE_SETS("Value sets"),
    BINDINGS("Bindings")
}

/**
 * The form of [archetype] to show in [state]: flat if asked for and there is one (i.e. it is
 * valid), else differential; null if it is not parsed.
 */
fun shownArchetype(state: LibraryState, archetype: ArchLibArchetype): Archetype? =
    when {
        state.isFlatView && archetype.isValid -> archetype.flatArchetype ?: archetype.differentialArchetype
        else -> archetype.differentialArchetype
    }

/** Why [archetype] cannot be shown: it is not parsed (yet). */
private fun notParsedText(archetype: ArchLibArchetype): String =
    if (archetype.compileAttempted) "Not parsed: ${archetype.compilationState.displayName.lowercase()} (see Validity)" else "Not compiled yet"

// ---- Description ----

/** A titled group of the rows of a [PropertySheet]: their labels and values. */
data class PropertySection(val title: String, val rows: List<Pair<String, String>>)

/** The description of [archetype] (its authoring and descriptive meta-data), in the language of [state]. */
@Composable
fun DescriptionView(state: LibraryState, archetype: ArchLibArchetype) {
    val differential = archetype.differentialArchetype
    val resource = differential as? AuthoredResource
    when {
        differential == null -> CentredText(notParsedText(archetype))
        resource == null -> CentredText("A template overlay has no description of its own")
        else -> PropertySheet(descriptionSections(resource, shownLanguage(state, archetype) ?: resource.originalLanguage))
    }
}

/** The sections of the description of [resource], with the details in [language] (or the original language). */
fun descriptionSections(resource: AuthoredResource, language: String): List<PropertySection> {
    val description = resource.description
    val details = description.detailForLanguage(language) ?: description.detailForOriginalLanguage()
    val translation = resource.translationForLanguage(language)
    return listOf(
        PropertySection(
            "Status",
            listOf(
                "Lifecycle state" to description.lifecycleState,
                "Original language" to resource.originalLanguage,
                "Languages" to resource.languagesAvailable.sorted().joinToString(", ")
            )
        ),
        PropertySection(
            "Details${details?.let { it -> " (${it.language})" } ?: ""}",
            listOfNotNull(
                details?.let { it -> "Purpose" to it.purpose },
                details?.let { it -> "Use" to it.use },
                details?.let { it -> "Misuse" to it.misuse },
                details?.let { it -> "Keywords" to it.keywords.joinToString(", ") }
            ) + (details?.originalResourceUri?.map { (key, value) -> "Resource URI: $key" to value } ?: emptyList())
                + (details?.otherDetails?.map { (key, value) -> key to value } ?: emptyList())
        ),
        PropertySection("Original author", description.originalAuthor.map { (key, value) -> key to value }),
        PropertySection("Other contributors", description.otherContributors.map { it -> "" to it }),
        PropertySection(
            "Translation${translation?.let { it -> " (${it.language})" } ?: ""}",
            (translation?.author?.map { (key, value) -> "Author: $key" to value } ?: emptyList())
                + listOfNotNull(translation?.accreditation?.let { it -> "Accreditation" to it })
                + (translation?.otherDetails?.map { (key, value) -> key to value } ?: emptyList())
        ),
        PropertySection(
            "Publication",
            listOf(
                "Original namespace" to description.originalNamespace,
                "Original publisher" to description.originalPublisher,
                "Custodian namespace" to description.custodianNamespace,
                "Custodian organisation" to description.custodianOrganisation,
                "Copyright" to description.copyright,
                "Licence" to description.licence,
                "Resource package" to (description.resourcePackageUri ?: "")
            )
        ),
        PropertySection("IP acknowledgements", description.ipAcknowledgements.map { (key, value) -> key to value }),
        PropertySection("References", description.references.map { (key, value) -> key to value }),
        PropertySection("Conversion details", description.conversionDetails.map { (key, value) -> key to value }),
        PropertySection("Other details", description.otherDetails.map { (key, value) -> key to value })
    ).map { it -> it.copy(rows = it.rows.filter { (_, value) -> value.isNotBlank() }) }
        .filter { it -> it.rows.isNotEmpty() }
}

/** [sections] of labelled values, the text selectable. */
@Composable
fun PropertySheet(sections: List<PropertySection>) {
    SelectionContainer {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
            sections.forEach { section ->
                item(key = "section:${section.title}") {
                    Text(section.title, Modifier.padding(top = 10.dp, bottom = 4.dp), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    HorizontalDivider()
                }
                items(section.rows) { (label, value) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text(label, Modifier.width(LABEL_WIDTH.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

private const val LABEL_WIDTH: Int = 200

// ---- Terminology ----

/** A term of a terminology: its [code], [text] and [description]. */
data class TermRow(val code: String, val text: String, val description: String)

/** A value set: its [id], with its text, and its members, with theirs. */
data class ValueSetRow(val id: String, val text: String, val members: String)

/** A binding of a code or path ([key]) to [target] in [terminology]. */
data class BindingRow(val terminology: String, val key: String, val target: String)

/**
 * The terminology of [archetype] (differential or flat, as in [state]), in the language of
 * [state]: in the sub-tab selected of [tabs], its term definitions, value sets, or bindings.
 */
@Composable
fun TerminologyView(state: LibraryState, archetype: ArchLibArchetype, tabs: TabsState) {
    val shown = shownArchetype(state, archetype)
    when (shown) {
        null -> CentredText(notParsedText(archetype))
        else -> {
            val terminology = shown.terminology
            val language = shownLanguage(state, archetype)?.takeIf { it -> terminology.hasLanguage(it) } ?: terminology.originalLanguage
            // the codes as shown (see CodeDisplay); the rows in the order of the ADL 2 codes
            val codes = state.codeDisplay
            SubTabbedPane(tabs) { tab ->
                when (tab) {
                    TerminologyTab.VALUE_SETS.name -> ValueSetTable(valueSetRows(terminology, language).map { it ->
                        it.copy(id = codes.code(it.id, archetype), members = it.members.lines().joinToString("\n") { line ->
                            val member = line.substringBefore("  ")
                            codes.code(member, archetype) + line.substring(member.length)
                        })
                    })
                    TerminologyTab.BINDINGS.name -> BindingTable(bindingRows(terminology).map { it ->
                        it.copy(key = if (it.key.startsWith("/")) codes.text(it.key, archetype) else codes.code(it.key, archetype))
                    })
                    else -> TermTable(termRows(terminology, language).map { it -> it.copy(code = codes.code(it.code, archetype)) })
                }
            }
        }
    }
}

fun termRows(terminology: ArchetypeTerminology, language: String): List<TermRow> =
    terminology.termDefinitionsForLanguage(language).values
        .sortedWith { a, b -> compareCodes(a.code, b.code) }
        .map { it -> TermRow(it.code, it.text, it.description) }

fun valueSetRows(terminology: ArchetypeTerminology, language: String): List<ValueSetRow> {
    fun text(code: String): String = terminology.definitionForCode(language, code)?.text ?: ""
    return terminology.valueSets.values
        .sortedWith { a, b -> compareCodes(a.id, b.id) }
        .map { it -> ValueSetRow(it.id, text(it.id), it.members.joinToString("\n") { member -> "$member  ${text(member)}" }) }
}

fun bindingRows(terminology: ArchetypeTerminology): List<BindingRow> =
    terminology.termBindings.toSortedMap().flatMap { (name, bindings) ->
        bindings.entries.sortedWith { a, b -> compareCodes(a.key, b.key) }.map { it -> BindingRow(name, it.key, it.value) }
    }

/**
 * Order of codes (e.g. `id2` < `id10` < `id10.1` < `at1`): by their leader (`id`, `at`, `ac`),
 * then numerically by their parts; other keys (e.g. paths) by text, after codes.
 */
fun compareCodes(a: String, b: String): Int {
    val codeA = CODE.matchEntire(a)
    val codeB = CODE.matchEntire(b)
    return when {
        codeA == null && codeB == null -> a.compareTo(b)
        codeA == null -> 1
        codeB == null -> -1
        else -> {
            val leaders = CODE_LEADERS.indexOf(codeA.groupValues[1]).compareTo(CODE_LEADERS.indexOf(codeB.groupValues[1]))
            if (leaders != 0)
                leaders
            else {
                val partsA = codeA.groupValues[2].split('.').map { it -> it.toInt() }
                val partsB = codeB.groupValues[2].split('.').map { it -> it.toInt() }
                partsA.zip(partsB).map { (x, y) -> x.compareTo(y) }.firstOrNull { it -> it != 0 } ?: partsA.size.compareTo(partsB.size)
            }
        }
    }
}

private val CODE: Regex = Regex("(id|at|ac)(\\d+(?:\\.\\d+)*)")

private val CODE_LEADERS: List<String> = listOf("id", "at", "ac")

@Composable
private fun TermTable(rows: List<TermRow>) {
    when {
        rows.isEmpty() -> CentredText("No term definitions")
        else -> TableView(
            rows,
            listOf(
                TableColumn("Code", 0.12f, monospace = true) { it -> it.code },
                TableColumn("Text", 0.33f) { it -> it.text },
                TableColumn("Description", 0.55f) { it -> it.description }
            ),
            Modifier.fillMaxSize().padding(8.dp)
        )
    }
}

@Composable
private fun ValueSetTable(rows: List<ValueSetRow>) {
    when {
        rows.isEmpty() -> CentredText("No value sets")
        else -> TableView(
            rows,
            listOf(
                TableColumn("Value set", 0.12f, monospace = true) { it -> it.id },
                TableColumn("Text", 0.33f) { it -> it.text },
                TableColumn("Members", 0.55f, monospace = true) { it -> it.members }
            ),
            Modifier.fillMaxSize().padding(8.dp)
        )
    }
}

@Composable
private fun BindingTable(rows: List<BindingRow>) {
    when {
        rows.isEmpty() -> CentredText("No term bindings")
        else -> TableView(
            rows,
            listOf(
                TableColumn("Terminology", 0.15f) { it -> it.terminology },
                TableColumn("Code or path", 0.35f, monospace = true) { it -> it.key },
                TableColumn("Target", 0.50f, monospace = true) { it -> it.target }
            ),
            Modifier.fillMaxSize().padding(8.dp)
        )
    }
}

// ---- Annotations ----

/** An annotation: at [path], [key] = [value]. */
data class AnnotationRow(val path: String, val key: String, val value: String)

/** The annotations of [archetype] (differential or flat, as in [state]), in the language of [state]. */
@Composable
fun AnnotationsView(state: LibraryState, archetype: ArchLibArchetype) {
    val shown = shownArchetype(state, archetype)
    val resource = shown as? AuthoredResource
    when {
        shown == null -> CentredText(notParsedText(archetype))
        resource == null -> CentredText("A template overlay has no annotations of its own")
        else -> {
            val codes = state.codeDisplay
            val rows = annotationRows(resource, shownLanguage(state, archetype) ?: resource.originalLanguage).map { it -> it.copy(path = codes.text(it.path, archetype)) }
            when {
                rows.isEmpty() -> CentredText("No annotations")
                else -> TableView(
                    rows,
                    listOf(
                        TableColumn("Path", 0.40f, monospace = true) { it -> it.path },
                        TableColumn("Key", 0.15f) { it -> it.key },
                        TableColumn("Value", 0.45f) { it -> it.value }
                    ),
                    Modifier.fillMaxSize().padding(8.dp)
                )
            }
        }
    }
}

/** The annotations of [resource] in [language] (if any in it, else in its original language). */
fun annotationRows(resource: AuthoredResource, language: String): List<AnnotationRow> {
    val annotations = resource.annotations ?: return emptyList()
    val table = annotations.pathTableForLanguage(language) ?: annotations.pathTableForLanguage(resource.originalLanguage) ?: return emptyList()
    return table.flatMap { (path, items) -> items.map { (key, value) -> AnnotationRow(path, key, value) } }
}
