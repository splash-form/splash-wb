package org.splashform.bmmWorkbench

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import org.splashform.bmmModel.metaModel.feature.BmmFeature
import org.splashform.bmmModel.metaModel.metaClass.BmmClass
import org.splashform.bmmModel.metaModel.metaClass.BmmEnumeration
import org.splashform.bmmUi.BmmIcons
import org.splashform.bmmUi.ClosureClass
import org.splashform.bmmUi.ClosureProperty
import org.splashform.bmmUi.ClosureTreeSource
import org.splashform.bmmUi.classKind
import org.splashform.workbenchUi.IconImage
import org.splashform.workbenchUi.MarkdownText
import org.splashform.workbenchUi.Tab
import org.splashform.workbenchUi.TabbedPane
import org.splashform.workbenchUi.TableColumn
import org.splashform.workbenchUi.TableView
import org.splashform.workbenchUi.TabsState
import org.splashform.workbenchUi.TextPart
import org.splashform.workbenchUi.TreeItem
import org.splashform.workbenchUi.TreeState
import org.splashform.workbenchUi.TreeView
import org.splashform.workbenchUi.linkedText

/**
 * Page of [bmmClass]: a header, over the [subTabs] of its views (see [classViewTabs]).
 */
@Composable
fun ClassPage(bmmClass: BmmClass, subTabs: TabsState) {
    Column(Modifier.fillMaxSize()) {
        Text(
            "${classKind(bmmClass)} ${bmmClass.type.typeSignature}",
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        TabbedPane(subTabs, Modifier.fillMaxSize(), closable = false)
    }
}

/**
 * What can be done with a class named in a view: a click on the name [open]s it; a right click
 * offers to [select] it or [retarget] to it (see [classContextMenu]).
 */
interface ClassActions {

    /** Open the tab of [bmmClass], or bring it to the front if it is open already. */
    fun open(bmmClass: BmmClass)

    /** Select [bmmClass] in the tree of the models, and open its tab. */
    fun select(bmmClass: BmmClass)

    /** Show [bmmClass] in the current class tab instead of its class, and select it in the tree. */
    fun retarget(bmmClass: BmmClass)

    /**
     * What a click on the value constraint [spec] of a type (`issuer.id`, e.g. `openehr.setting`)
     * does: show the resource of a terminology it refers to; null if it refers to none.
     */
    fun valueConstraintAction(spec: String): (() -> Unit)? = null
}

/** The context menu of a class name: Select and Retarget (see [ClassActions]). */
fun ClassActions.classContextMenu(bmmClass: BmmClass): List<ContextMenuItem> =
    listOf(
        ContextMenuItem("Select") { select(bmmClass) },
        ContextMenuItem("Retarget") { retarget(bmmClass) }
    )

/**
 * The context menu of text naming [classes] (e.g. a type): that of [classContextMenu] if one
 * class, else Select and Retarget for each class, with its name; empty if none.
 */
fun ClassActions.classesContextMenu(classes: List<BmmClass>): List<ContextMenuItem> =
    when (classes.size) {
        0 -> emptyList()
        1 -> classContextMenu(classes.single())
        else -> classes.map { it -> ContextMenuItem("Select ${it.name}") { select(it) } } +
            classes.map { it -> ContextMenuItem("Retarget ${it.name}") { retarget(it) } }
    }

/**
 * The views of [bmmClass], as tabs: its specification (own features); the features and
 * properties of its flat form; its closure under its properties; its ancestors and descendants;
 * its clients (the features of the classes whose types refer to it); its BMML source, which can
 * be edited and saved through [sources]; its validity (the errors and warnings of the compiler).
 * An enumeration has no flat features, properties or closure (its values are in its specification). The view [selectedId] is selected if not null, else the
 * specification. Class names in the views act through [actions]. The data of each view is only
 * computed when it is first shown.
 */
fun classViewTabs(bmmClass: BmmClass, actions: ClassActions, sources: SourceActions, selectedId: String? = null): TabsState {
    val flatFeatures by lazy { flatFeatureRows(bmmClass) }
    val flatProperties by lazy { flatPropertyRows(bmmClass) }
    val flatInvariants by lazy { flatInvariantRows(bmmClass) }
    val closure by lazy { TreeState(ClosureTreeSource(bmmClass)).also { it -> it.expand(it.roots.first()) } }
    val closureSelection = mutableStateOf<String?>(null)
    val source by lazy { classSource(bmmClass) }
    val sourceEditor by lazy { (source as? ClassSource.Text)?.let { it -> SourceEditorState(it.path, it.text, sources) } }
    val statuses by lazy { classStatuses(bmmClass) }
    val ancestors by lazy { TreeState(AncestorsTreeSource(bmmClass)).also { it -> it.expandAll() } }
    val descendants by lazy { TreeState(DescendantsTreeSource(bmmClass)).also { it -> it.expandAll() } }

    val clientOptions = ClientOptions()
    val clientsTab = Tab(CLIENTS_TAB, "Clients") { ClientTable(bmmClass, clientOptions, actions) }
    val featureTabs = when (bmmClass) {
        is BmmEnumeration -> listOf(clientsTab)
        else -> listOf(
            Tab(FLAT_TAB, "Flat") { FeatureTable(bmmClass, flatFeatures, "Feature", actions, flatInvariants) },
            Tab(PROPERTIES_TAB, "Properties") { PropertyTable(bmmClass, flatProperties, actions) },
            clientsTab,
            Tab(CLOSURE_TAB, "Closure") { ClosureTree(closure, closureSelection, actions) }
        )
    }

    return TabsState().apply {
        (listOf(Tab(SPEC_TAB, "Spec") { SpecView(bmmClass, actions) }) +
            featureTabs +
            listOf(
                Tab(ANCESTORS_TAB, "Ancestors") {
                    InheritanceTree(ancestors, actions) { it -> (ancestors.source as AncestorsTreeSource).type(it)?.let { type -> typeParts(type) } }
                },
                Tab(DESCENDANTS_TAB, "Descendants") {
                    InheritanceTree(descendants, actions) { it ->
                        (it.payload as? BmmClass)?.takeIf { cls -> cls !== bmmClass }?.let { cls -> listOf(ClassNamePart(cls.name, cls)) }
                    }
                },
                Tab(SOURCE_TAB, "Source") {
                    when (val editor = sourceEditor) {
                        null -> NoSourceView((source as? ClassSource.None)?.reason ?: "")
                        else -> SourceEditor(bmmClass, editor, statuses, actions)
                    }
                },
                Tab(VALIDITY_TAB, "Validity") { ValidityView(bmmClass, statuses) }
            )
        ).forEach { it -> open(it) }
        select(selectedId?.takeIf { id -> tabs.any { it -> it.id == id } } ?: SPEC_TAB)
    }
}

// ---- Views ----

/** The class as declared: its main attributes, then a table of its own features, or of its values if an enumeration. */
@Composable
private fun SpecView(bmmClass: BmmClass, actions: ClassActions) {
    SelectionContainer {
        LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            item { Attribute("Package", bmmClass.packagePath) }
            item {
                Row {
                    AttributeName("Inherits")
                    when {
                        bmmClass.inheritanceParents.isEmpty() -> Text("-", style = MaterialTheme.typography.bodyMedium)
                        else -> bmmClass.inheritanceParents.forEach { (typeName, type) ->
                            ClassLink(typeName, type.definingClass, actions, Modifier.padding(end = 12.dp))
                        }
                    }
                }
            }
            val description = displayText(bmmClass.documentation)
            if (description.isNotEmpty())
                item {
                    Row {
                        AttributeName("Description")
                        MarkdownText(description)
                    }
                }
            when (bmmClass) {
                is BmmEnumeration -> enumerationValueItems(enumerationValueRows(bmmClass))
                else -> featureItems(bmmClass.features.values.sortedBy { it -> it.name }, actions)
            }
            invariantItems(ownInvariantRows(bmmClass), null, actions)
        }
    }
}

/** A row of the [titles] of columns, each with its share of the width. */
private fun LazyListScope.columnTitles(titles: List<Pair<String, Float>>) {
    item {
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            titles.forEach { (title, weight) ->
                Text(title, modifier = Modifier.weight(weight), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** A section of the specification, headed [title]. */
private fun LazyListScope.sectionTitle(title: String) {
    item {
        Text(title, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.titleMedium)
        HorizontalDivider()
    }
}

/**
 * The (own) [features] of a class: name with icon, type (with a class context menu),
 * multiplicity, description. The classes named in the types of the features and of the
 * parameters of routines are links opening them.
 */
private fun LazyListScope.featureItems(features: List<BmmFeature>, actions: ClassActions) {
    sectionTitle("Features (${features.size})")
    if (features.isNotEmpty())
        columnTitles(listOf("Feature" to 0.24f, "Type" to 0.24f, "Multiplicity" to 0.12f, "Description" to 0.40f))
    items(features, key = { it -> it.name }) { feature ->
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            Row(Modifier.weight(0.24f).padding(end = 8.dp)) {
                BmmIcons.painter(feature)?.let { it -> IconImage(it, Modifier.padding(top = 2.dp, end = 6.dp)) }
                DisableSelection {
                    Text(
                        linkedText(actions.links(featureNameParts(feature))),
                        fontFamily = FontFamily.Monospace,
                        fontStyle = if (isAbstractFeature(feature)) FontStyle.Italic else null,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            Box(Modifier.weight(0.24f).padding(end = 8.dp)) {
                DisableSelection {
                    ContextMenuArea(items = { actions.classesContextMenu(typeClasses(feature.bmmType)) }) {
                        Text(linkedText(actions.links(featureTypeParts(feature))), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Text(featureMultiplicity(feature), modifier = Modifier.weight(0.12f).padding(end = 8.dp), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
            MarkdownText(firstParagraph(displayText(feature.documentation)), Modifier.weight(0.40f), MaterialTheme.typography.bodySmall)
        }
    }
}

/**
 * A section of [rows] of invariants: name and expression, after the class each comes from if
 * [currentClass] is set (blank for that class itself; a link for an ancestor).
 */
private fun LazyListScope.invariantItems(rows: List<InvariantRow>, currentClass: BmmClass?, actions: ClassActions) {
    sectionTitle("Invariants (${rows.size})")
    // in a table (with the class column), the cells are padded as those of the table
    val cellPadding = if (currentClass != null) TABLE_CELL_PADDING.dp else 0.dp
    items(rows, key = { it -> "${it.fromClass.classPath}.${it.invariant.name}" }) { row ->
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            if (currentClass != null)
                Row(Modifier.weight(0.16f).padding(horizontal = cellPadding)) {
                    if (row.fromClass !== currentClass) {
                        BmmIcons.painter(row.fromClass)?.let { it -> IconImage(it, Modifier.padding(top = 2.dp, end = 4.dp)) }
                        ClassLink(row.fromClass.name, row.fromClass, actions)
                    }
                }
            Text(
                row.invariant.name,
                modifier = Modifier.weight(if (currentClass != null) 0.20f else 0.24f).padding(start = cellPadding, end = maxOf(cellPadding, 8.dp)),
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                row.expressionText,
                modifier = Modifier.weight(if (currentClass != null) 0.64f else 0.76f).padding(horizontal = cellPadding),
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

/** The values of an enumeration: symbolic name, value (quoted if a string), type of the value, description. */
private fun LazyListScope.enumerationValueItems(rows: List<EnumerationValueRow>) {
    sectionTitle("Values (${rows.size})")
    if (rows.isNotEmpty())
        columnTitles(listOf("Name" to 0.25f, "Value" to 0.20f, "Type" to 0.10f, "Description" to 0.45f))
    items(rows, key = { it -> it.name }) { row ->
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            Text(row.name, modifier = Modifier.weight(0.25f).padding(end = 8.dp), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
            Text(row.displayValue, modifier = Modifier.weight(0.20f).padding(end = 8.dp), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
            Text(row.type, modifier = Modifier.weight(0.10f).padding(end = 8.dp), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
            MarkdownText(firstParagraph(row.description), Modifier.weight(0.45f), MaterialTheme.typography.bodySmall)
        }
    }
}

/**
 * Table of features of the flat form of [bmmClass]: the class each comes from (a link; blank if
 * [bmmClass] itself), its name (headed [nameTitle]), its type and multiplicity (none for a
 * procedure), its description; then the [invariants], if set.
 */
@Composable
private fun FeatureTable(bmmClass: BmmClass, rows: List<FlatFeatureRow>, nameTitle: String, actions: ClassActions, invariants: List<InvariantRow>? = null) {
    TableView(
        rows,
        listOf(
            fromClassColumn(bmmClass, actions, 0.16f),
            TableColumn(
                nameTitle,
                0.20f,
                monospace = true,
                icon = { it -> BmmIcons.painter(it.feature) },
                links = { it -> actions.links(featureNameParts(it.feature)) },
                italic = { it -> isAbstractFeature(it.feature) }
            ) { it -> featureName(it.feature) },
            typeColumn(actions, 0.20f),
            TableColumn("Multiplicity", 0.12f, monospace = true) { it -> featureMultiplicity(it.feature) },
            TableColumn("Description", 0.32f, markdown = true) { it -> firstParagraph(displayText(it.feature.documentation)) }
        ),
        Modifier.fillMaxSize().padding(8.dp),
        footer = invariants?.let { rows -> { invariantItems(rows, bmmClass, actions) } }
    )
}

/**
 * Table of the flat properties of [bmmClass] ([rows]): as [FeatureTable], without the
 * description, which is shown instead when hovering over a property (see [TableColumn.tooltip]).
 */
@Composable
private fun PropertyTable(bmmClass: BmmClass, rows: List<FlatFeatureRow>, actions: ClassActions) {
    TableView(
        rows,
        listOf(
            fromClassColumn(bmmClass, actions, 0.24f),
            TableColumn(
                "Property",
                0.28f,
                monospace = true,
                icon = { it -> BmmIcons.painter(it.feature) },
                tooltip = { it -> displayText(it.feature.documentation) },
                links = { it -> actions.links(featureNameParts(it.feature)) },
                italic = { it -> isAbstractFeature(it.feature) }
            ) { it -> featureName(it.feature) },
            typeColumn(actions, 0.32f),
            TableColumn("Multiplicity", 0.16f, monospace = true) { it -> featureMultiplicity(it.feature) }
        ),
        Modifier.fillMaxSize().padding(8.dp)
    )
}

/** What the [ClientTable] of a class shows: the features of built-in classes too, if [includeBuiltin]; only properties, if [propertiesOnly]. */
private class ClientOptions {

    var includeBuiltin: Boolean by mutableStateOf(false)

    var propertiesOnly: Boolean by mutableStateOf(false)
}

/**
 * Table of the clients of [bmmClass] (see [clientRows]): the class of each feature whose type
 * refers to it, and the feature, both links opening the class; after buttons to include or
 * exclude the features of built-in classes, and to show only properties or all features ([options]).
 */
@Composable
private fun ClientTable(bmmClass: BmmClass, options: ClientOptions, actions: ClassActions) {
    val rows = remember(bmmClass, options.propertiesOnly, options.includeBuiltin) {
        clientRows(bmmClass, options.propertiesOnly, options.includeBuiltin)
    }
    Column(Modifier.fillMaxSize().padding(8.dp)) {
        Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { options.includeBuiltin = !options.includeBuiltin }, contentPadding = BUTTON_PADDING) {
                Text(if (options.includeBuiltin) "Exclude builtin types" else "Include builtin types", style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick = { options.propertiesOnly = !options.propertiesOnly }, contentPadding = BUTTON_PADDING) {
                Text(if (options.propertiesOnly) "All features" else "Properties only", style = MaterialTheme.typography.bodySmall)
            }
            val classCount = rows.distinctBy { it -> it.fromClass.classPath }.size
            Text("${rows.size} ${if (options.propertiesOnly) "properties" else "features"} of $classCount classes", style = MaterialTheme.typography.bodySmall)
        }
        TableView(
            rows,
            listOf(
                TableColumn(
                    "From class",
                    0.40f,
                    onClick = { it -> actions.open(it.fromClass) },
                    contextMenu = { it -> actions.classContextMenu(it.fromClass) },
                    icon = { it -> BmmIcons.painter(it.fromClass) }
                ) { it -> it.fromClass.name },
                TableColumn(
                    "Feature",
                    0.60f,
                    monospace = true,
                    onClick = { it -> actions.open(it.fromClass) },
                    icon = { it -> BmmIcons.painter(it.feature) },
                    italic = { it -> isAbstractFeature(it.feature) }
                ) { it -> featureName(it.feature) }
            ),
            Modifier.fillMaxSize()
        )
    }
}

/** Column of the class a feature is from, in a table of the flat features of [bmmClass]: empty if [bmmClass]. */
private fun fromClassColumn(bmmClass: BmmClass, actions: ClassActions, weight: Float): TableColumn<FlatFeatureRow> =
    TableColumn(
        "From class",
        weight,
        onClick = { it -> actions.open(it.fromClass) },
        contextMenu = { it -> if (it.fromClass === bmmClass) emptyList() else actions.classContextMenu(it.fromClass) },
        icon = { it -> if (it.fromClass === bmmClass) null else BmmIcons.painter(it.fromClass) }
    ) { it -> if (it.fromClass === bmmClass) "" else it.fromClass.name }

/** Column of the type of a feature, its classes links opening them, with the context menu of the classes of the type. */
private fun typeColumn(actions: ClassActions, weight: Float): TableColumn<FlatFeatureRow> =
    TableColumn(
        "Type",
        weight,
        monospace = true,
        contextMenu = { it -> actions.classesContextMenu(typeClasses(it.feature.bmmType)) },
        links = { it -> actions.links(featureTypeParts(it.feature)) }
    ) { it -> featureType(it.feature) }

/**
 * The closure tree of a class (see [ClosureTreeSource]): a click selects a node; a double click
 * on a class opens it, and on a property expands or collapses it; a right click on either shows
 * the context menu of the classes of its type (that of the class, for the root).
 */
@Composable
private fun ClosureTree(state: TreeState, selection: MutableState<String?>, actions: ClassActions) {
    Box(Modifier.fillMaxSize().padding(8.dp)) {
        TreeView(
            state = state,
            modifier = Modifier.fillMaxSize(),
            selectedId = selection.value,
            onSelect = { it -> selection.value = it.id },
            onOpen = { it ->
                when (val cls = (it.payload as? ClosureClass)?.bmmClass) {
                    null -> false
                    else -> {
                        actions.open(cls)
                        true
                    }
                }
            },
            contextMenu = { it ->
                when (val node = it.payload) {
                    is ClosureClass -> {
                        val bmmType = node.bmmType
                        val bmmClass = node.bmmClass
                        when {
                            bmmType != null -> actions.classesContextMenu(typeClasses(bmmType))
                            bmmClass != null -> actions.classContextMenu(bmmClass)
                            else -> emptyList()
                        }
                    }
                    is ClosureProperty -> actions.classesContextMenu(typeClasses(node.property.bmmType))
                    else -> emptyList()
                }
            },
            icon = { it ->
                when (val node = it.payload) {
                    is ClosureClass -> node.bmmClass?.let { cls -> BmmIcons.painter(cls) }
                    is ClosureProperty -> BmmIcons.painter(node.property)
                    else -> null
                }
            }
        )
    }
}

/**
 * Inheritance tree; a click on a class opens it, a right click shows its [classContextMenu]. The
 * label of a node is shown in its [labelParts] if not null, the classes named in them links.
 */
@Composable
private fun InheritanceTree(state: TreeState, actions: ClassActions, labelParts: (TreeItem) -> List<ClassNamePart>?) {
    Box(Modifier.fillMaxSize().padding(8.dp)) {
        TreeView(
            state = state,
            modifier = Modifier.fillMaxSize(),
            onSelect = { it -> (it.payload as? BmmClass)?.let { cls -> actions.open(cls) } },
            contextMenu = { it -> (it.payload as? BmmClass)?.let { cls -> actions.classContextMenu(cls) } ?: emptyList() },
            icon = { it -> it.payload?.let { element -> BmmIcons.painter(element) } },
            labelParts = { it -> labelParts(it)?.let { parts -> actions.links(parts) } }
        )
    }
}

/** The errors and warnings of the compiler for [bmmClass], one per line with the models that reported it, as plain text. */
@Composable
private fun ValidityView(bmmClass: BmmClass, statuses: List<ClassStatus>) {
    when {
        statuses.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No errors or warnings for ${bmmClass.name}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
        }
        else -> {
            val verticalScroll = rememberScrollState()
            Box(Modifier.fillMaxSize().padding(8.dp)) {
                SelectionContainer(Modifier.fillMaxSize().padding(end = 12.dp).verticalScroll(verticalScroll)) {
                    Text(
                        statuses.joinToString("\n"),
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                VerticalScrollbar(rememberScrollbarAdapter(verticalScroll), Modifier.align(Alignment.CenterEnd))
            }
        }
    }
}

// ---- Parts ----

@Composable
private fun Attribute(name: String, value: String) {
    Row {
        AttributeName(name)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun AttributeName(name: String) {
    Text("$name:", modifier = Modifier.padding(end = 8.dp), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
}

/**
 * [parts] as parts of a text, those naming classes links opening them, argument names subdued (see
 * [linkedText]); the value constraints of types (`«openehr.setting»`) that refer to a resource of a
 * terminology links showing it (see [ClassActions.valueConstraintAction]).
 */
private fun ClassActions.links(parts: List<ClassNamePart>): List<TextPart> =
    parts.flatMap { part ->
        when {
            part.bmmClass != null -> listOf(TextPart(part.text, { open(part.bmmClass) }))
            part.isArgumentName -> listOf(TextPart(part.text, null, isSubdued = true))
            else -> valueConstraintParts(part.text)
        }
    }

/** [text] as parts, its value constraints (`«issuer.id»`) that refer to a resource of a terminology as links to it. */
private fun ClassActions.valueConstraintParts(text: String): List<TextPart> {
    val result = mutableListOf<TextPart>()
    var start = 0
    VALUE_CONSTRAINT_REGEX.findAll(text).forEach { match ->
        val action = valueConstraintAction(match.groupValues[1]) ?: return@forEach
        val inner = match.groups[1]!!.range
        result.add(TextPart(text.substring(start, inner.first), null))
        result.add(TextPart(match.groupValues[1], action))
        start = inner.last + 1
    }
    result.add(TextPart(text.substring(start), null))
    return result.filter { it -> it.text.isNotEmpty() }
}

/** A value constraint of a type, e.g. `«openehr.setting»`: its specification is the group. */
private val VALUE_CONSTRAINT_REGEX: Regex = Regex("«([^»]+)»")

/** [text] naming [bmmClass], as a link opening it, with its [classContextMenu]. */
@Composable
private fun ClassLink(text: String, bmmClass: BmmClass, actions: ClassActions, modifier: Modifier = Modifier) {
    DisableSelection {
        ContextMenuArea(items = { actions.classContextMenu(bmmClass) }) {
            Text(
                text,
                modifier = modifier.clickable { actions.open(bmmClass) },
                color = MaterialTheme.colorScheme.primary,
                textDecoration = TextDecoration.Underline,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

private const val SPEC_TAB: String = "spec"
private const val TABLE_CELL_PADDING: Int = 6
private const val FLAT_TAB: String = "flat"
private const val PROPERTIES_TAB: String = "properties"
private const val CLIENTS_TAB: String = "clients"
private const val CLOSURE_TAB: String = "closure"
private const val ANCESTORS_TAB: String = "ancestors"
private const val DESCENDANTS_TAB: String = "descendants"
internal const val SOURCE_TAB: String = "source"
private const val VALIDITY_TAB: String = "validity"

/** The padding of the small buttons of the views. */
private val BUTTON_PADDING: PaddingValues = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
