package org.splashform.awbGui

import org.splashform.workbenchUi.CentredText
import org.splashform.workbenchUi.ToggleChip
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.ContextMenuItem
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.dp
import org.splashform.aom2.model.archetype.Archetype
import org.splashform.aom2.model.archetype.Assertion
import org.splashform.aom2.model.archetype.MultiplicityInterval
import org.splashform.aom2.model.archetype.OperationalTemplate
import org.splashform.aom2.model.constraint.ArchetypeConstraint
import org.splashform.aom2.model.constraint.ArchetypeSlot
import org.splashform.aom2.model.constraint.CArchetypeRoot
import org.splashform.aom2.model.constraint.CAttribute
import org.splashform.aom2.model.constraint.CComplexObject
import org.splashform.aom2.model.constraint.CComplexObjectProxy
import org.splashform.aom2.model.constraint.CObject
import org.splashform.aom2.model.constraint.SpecialisationStatus
import org.splashform.aom2.model.primitive.CPrimitiveObject
import org.splashform.aom2.model.primitive.CTerminologyCode
import org.splashform.aom2.model.terminology.Adl2TermCodeTools
import org.splashform.aom2.model.terminology.ArchetypeTerminology
import org.splashform.archetypeLibrary.ArchLibArchetype
import org.splashform.bmmModel.metaModel.feature.BmmProperty
import org.splashform.bmmModel.metaModel.metaClass.BmmClass
import org.splashform.bmmModel.metaModel.model.BmmModel
import org.splashform.bmmUi.BmmIcons
import org.splashform.bmmUi.ClosureClass
import org.splashform.bmmUi.ClosureNode
import org.splashform.bmmUi.ClosureProperty
import org.splashform.bmmUi.ClosureTreeSource
import org.splashform.bmmUi.RmIcons
import org.splashform.workbenchUi.SvgIcons
import org.splashform.workbenchUi.TableColumn
import org.splashform.workbenchUi.TextPart
import org.splashform.workbenchUi.TreeItem
import org.splashform.workbenchUi.TreeSource
import org.splashform.workbenchUi.TreeState
import org.splashform.workbenchUi.TreeView

/**
 * The choices of a window as to how the definition of archetypes is shown, kept from one
 * archetype to the next: in domain terms or RM terms ([isDomainView]), with the node ids, and
 * with the properties of the RM classes not constrained.
 */
class DefinitionViewState {

    /**
     * True to show the nodes in domain terms: by the texts of their codes (the RM class only of
     * the nodes with none), with the icons of their RM classes (domain icons, e.g. observation,
     * quantity); false to show them in RM terms: by their RM classes, with the generic icons of
     * the AOM.
     */
    var isDomainView: Boolean by mutableStateOf(true)

    var isNodeIds: Boolean by mutableStateOf(false)

    var isRmOverlay: Boolean by mutableStateOf(false)

    /**
     * True to show the removed nodes, with their subtrees: objects with `occurrences matches {0}`
     * and attributes with `existence matches {0}` (prohibitions, common in flat templates); false
     * to hide them.
     */
    var isShowRemoved: Boolean by mutableStateOf(true)
}

/** The sub-tabs of the definition of an archetype: its tree, and its source (cADL). */
enum class DefinitionTab(val title: String) {
    TREE("Tree"),
    SOURCE("Source")
}

/**
 * A node of the definition of an archetype: [constraint], with its specialisation [status]; for
 * an object, the [code] shown (its node id, if shown) and the [text] of its code (in the language
 * shown), if any; for an attribute, the [rmProperty] it constrains, if known. [isDefault] if it
 * is a node of a default value (under a [DefaultObjectNode]), not a constraint. In an operational
 * template, the root of an included archetype has its id ([includedArchetype]), shown in its label.
 */
data class ConstraintNode(
    val constraint: ArchetypeConstraint,
    val status: SpecialisationStatus,
    val code: String? = null,
    val text: String? = null,
    val rmProperty: BmmProperty? = null,
    val isDefault: Boolean = false,
    val includedArchetype: String? = null
)

/** An assertion of a slot (an include if [isInclude], else an exclude), with the [status] of the slot. */
data class SlotAssertionNode(val assertion: Assertion, val isInclude: Boolean, val status: SpecialisationStatus)

/**
 * The default value of an object ([CComplexObject.defaultObject]), with the [status] of the
 * object; its attributes and objects under it (as [ConstraintNode]s that are defaults).
 */
data class DefaultObjectNode(val defaultObject: CComplexObject, val status: SpecialisationStatus)

/** A property of the RM class of an object that the archetype does not constrain, shown over it (see [DefinitionViewState.isRmOverlay]). */
data class RmPropertyNode(val property: BmmProperty, val closure: ClosureProperty)

/**
 * The definition of [archetype] as a tree-table: differential or flat as chosen in [state] (flat
 * only if valid); each node with its icon (by kind, occurrences and specialisation status), its
 * occurrences or existence, cardinality, constraint, and the description of its code, in the
 * language shown.
 */
@Composable
fun DefinitionView(state: LibraryState, archetype: ArchLibArchetype, view: DefinitionViewState) {
    val shown = shownArchetype(state, archetype)
    val language = shownLanguage(state, archetype)
    when {
        shown == null || language == null ->
            CentredText(if (archetype.compileAttempted) "Not parsed: ${archetype.compilationState.displayName.lowercase()} (see Validity)" else "Not compiled yet")
        else -> {
            // the texts of the codes inherited are in the terminology of the flat archetype only
            val texts = (if (archetype.isValid) archetype.flatArchetype else null) ?: shown
            DefinitionTree(state, archetype, shown, texts, runCatching { archetype.refModel }.getOrNull(), language, view)
        }
    }
}

/**
 * The definition of [shown] (an archetype, in its differential or flat form, or an operational
 * template) as a tree-table, with the texts of the codes of [texts] in [language], on the RM
 * [refModel], as chosen in [view]; its codes as shown in [state] (see [CodeDisplay]), looked up in
 * [artefact], the artefact shown.
 */
@Composable
fun DefinitionTree(state: LibraryState, artefact: ArchLibArchetype, shown: Archetype, texts: Archetype, refModel: BmmModel?, language: String,
                   view: DefinitionViewState) {
    val colours = definitionColours()
    val options = DefinitionOptions(language, view.isNodeIds, view.isRmOverlay, view.isShowRemoved)
    val codeDisplay = state.codeDisplay
    val source = remember(shown, options, codeDisplay) { DefinitionTreeSource(shown, texts, refModel, options, codeDisplay, artefact) }
    // the tree shown before for this archetype (with other options), whose nodes expanded are kept
    val previous = remember(shown) { mutableStateOf<TreeState?>(null) }
    val treeState = remember(source) {
        TreeState(source, previous.value).also { it ->
            if (previous.value == null)
                expandStructure(it, source, parentClassMatcher(refModel))
            previous.value = it
        }
    }
    Column(Modifier.fillMaxSize()) {
        // no removed nodes in an OPT (removed by the OPT builder): no Show/Hide removed
        DefinitionOptionsBar(view, colours, hasRemovedToggle = shown !is OperationalTemplate)
        HorizontalDivider()
        TreeView(
            state = treeState,
            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
            contextMenu = { it -> definitionContextMenu(state, it, refModel) },
            icon = { it -> definitionIcon(it, view.isDomainView, refModel) },
            labelParts = { it -> definitionLabel(it, view.isDomainView, colours) },
            columns = definitionColumns(source, colours),
            treeColumnTitle = "Node",
            treeColumnWeight = 0.52f
        )
    }
}

/**
 * The context menu of [item] of the definition tree: for a `use_archetype` node, Show in library
 * tree, selecting the archetype, template or template overlay it refers to in the library tree
 * (on its tab), if it is in the library; else (said in the status) nothing.
 */
private fun definitionContextMenu(state: LibraryState, item: TreeItem, refModel: BmmModel?): List<ContextMenuItem> {
    val constraint = (item.payload as? ConstraintNode)?.constraint
    val root = constraint as? CArchetypeRoot
    val target = root?.let { it -> state.library?.archetypeMatchingRef(it.archetypeRef) }
    // the RM class of an object (without its generic parameters), if of the RM of the archetype
    val rmClass = refModel?.let { model -> (constraint as? CObject)?.rmTypeName?.substringBefore('<')?.trim()?.takeIf { it -> model.hasClassDefinition(it) }?.let { it -> model.modelId to it } }
    return listOfNotNull(
        target?.let { it ->
            ContextMenuItem("Show in library tree") {
                if (!state.showArchetype(it))
                    state.status = "${it.id.physicalId} is not in the library tree"
            }
        },
        rmClass?.let { (modelId, className) -> ContextMenuItem(SHOW_IN_RM) { state.app.host.showRmClass(modelId, className) } }
    )
}

/**
 * The choices of how the definition is shown (Show/Hide removed only if [hasRemovedToggle]), and
 * the key of the colours of the specialisation statuses, at the right end.
 */
@Composable
private fun DefinitionOptionsBar(view: DefinitionViewState, colours: DefinitionColours, hasRemovedToggle: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        ToggleChip("Domain", view.isDomainView) { view.isDomainView = true }
        ToggleChip("RM", !view.isDomainView) { view.isDomainView = false }
        Spacer(Modifier.width(12.dp))
        ToggleChip("Node ids", view.isNodeIds) { view.isNodeIds = !view.isNodeIds }
        ToggleChip("RM properties", view.isRmOverlay) { view.isRmOverlay = !view.isRmOverlay }
        if (hasRemovedToggle)
            ToggleChip(if (view.isShowRemoved) "Hide removed" else "Show removed", !view.isShowRemoved) { view.isShowRemoved = !view.isShowRemoved }
        // the key of the colours, at the right end (not buttons)
        Spacer(Modifier.weight(1f))
        StatusKey(colours)
        Text("RM", Modifier.padding(horizontal = 4.dp), color = colours.rmDefault, style = MaterialTheme.typography.labelMedium)
    }
}

/** The colours of the specialisation statuses, the same as those of the nodes (see [DefinitionColours]). */
@Composable
private fun StatusKey(colours: DefinitionColours) {
    listOf(SpecialisationStatus.ADDED, SpecialisationStatus.REDEFINED, SpecialisationStatus.INHERITED).forEach { status ->
        Text(
            status.name.lowercase(),
            Modifier.padding(horizontal = 4.dp),
            color = colours.status(status) ?: MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelMedium
        )
    }
}

// ---- Tree ----

/**
 * What the tree of a definition shows (beyond the archetype): its texts in [language], with node
 * ids, with the RM properties not constrained, with the removed (prohibited) nodes.
 */
data class DefinitionOptions(val language: String, val isNodeIds: Boolean, val isRmOverlay: Boolean, val isShowRemoved: Boolean = true)

/**
 * The definition of [archetype] as a tree: objects, with their attributes under them, and the
 * objects of each attribute under it; the assertions of a slot under it; the texts of the codes
 * from the terminology of [texts] (e.g. the flat form of [archetype], which has those inherited). If
 * [DefinitionOptions.isRmOverlay], the properties of the RM class (in [refModel]) of each object
 * that are not constrained are also under it, each expanding to its closure in the RM. The
 * default value of an object is under it, after its attributes, as a tree of its own. In an
 * operational template, the texts of the codes of the nodes of an included archetype are from
 * its terminology (see [OperationalTemplate.componentTerminologies]).
 */
class DefinitionTreeSource(archetype: Archetype, texts: Archetype, refModel: BmmModel?, options: DefinitionOptions,
                           codeDisplay: CodeDisplay? = null, artefact: ArchLibArchetype? = null) : TreeSource {

    val archetype: Archetype = archetype

    /** How the codes are shown (see [showCode]); as they are if null. */
    val codeDisplay: CodeDisplay? = codeDisplay

    /** The artefact of [archetype] in the library, in which its codes are looked up. */
    val artefact: ArchLibArchetype? = artefact

    val texts: Archetype = texts

    val refModel: BmmModel? = refModel

    val options: DefinitionOptions = options

    /** The specialisation depth of [archetype], by which the status of the nodes of a differential archetype is worked out. */
    private val depth: Int = archetype.specialisationDepth

    /** The closure trees of the RM classes, by class name, which expand the RM properties. */
    private val closures: MutableMap<String, ClosureTreeSource> = mutableMapOf()

    override fun roots(): List<TreeItem> =
        listOf(objectItem("", archetype.definition, 0, null))

    override fun children(item: TreeItem): List<TreeItem> =
        when (val payload = item.payload) {
            is ConstraintNode -> if (payload.isDefault) defaultChildren(item, payload) else when (val node = payload.constraint) {
                is CComplexObjectProxy -> emptyList()
                is CComplexObject -> {
                    val rmProperties = rmClass(node)?.asFlatProperties()?.features?.values?.filterIsInstance<BmmProperty>()?.associateBy { it -> it.name } ?: emptyMap()
                    node.attributes.filter { it -> options.isShowRemoved || !it.isProhibited }
                        .map { it -> attributeItem(item.id, it, payload.status, rmProperties[it.rmAttributeName].takeIf { _ -> it.differentialPath == null }) } +
                        listOfNotNull(node.defaultObject?.let { it -> TreeItem("${item.id}/.default", DEFAULT_LABEL, "", it.attributes.isNotEmpty(), DefaultObjectNode(it, payload.status)) }) +
                        rmPropertyItems(item.id, node)
                }
                // the indexes (in the item ids) are those of the objects, whether the removed ones are shown or not
                is CAttribute -> node.children.mapIndexed { index, it -> Pair(index, it) }
                    .filter { (_, it) -> options.isShowRemoved || !it.isProhibited }
                    .map { (index, it) -> objectItem(item.id, it, index, payload.status) }
                is ArchetypeSlot ->
                    node.includes.map { it -> TreeItem("${item.id}/+${it.sourceText}", it.sourceText, "", false, SlotAssertionNode(it, true, payload.status)) } +
                        node.excludes.map { it -> TreeItem("${item.id}/-${it.sourceText}", it.sourceText, "", false, SlotAssertionNode(it, false, payload.status)) }
                else -> emptyList()
            }
            is DefaultObjectNode -> payload.defaultObject.attributes.map { it -> defaultAttributeItem(item.id, it, payload.status) }
            is RmPropertyNode -> closure(payload.closure.branch.first()).children(item.copy(payload = payload.closure))
            is ClosureNode -> closure(payload.branch.first()).children(item)
            else -> emptyList()
        }

    private fun objectItem(parentId: String, node: CObject, index: Int, parentStatus: SpecialisationStatus?): TreeItem {
        val status = objectStatus(node, parentStatus)
        val hasChildren = when (node) {
            is CComplexObjectProxy -> false
            is CComplexObject -> node.attributes.isNotEmpty() || node.hasDefaultObject || (options.isRmOverlay && rmProperties(node).isNotEmpty())
            is ArchetypeSlot -> node.includes.isNotEmpty() || node.excludes.isNotEmpty()
            else -> false
        }
        val code = node.nodeId.takeIf { it -> options.isNodeIds && it.isNotEmpty() && node !is CPrimitiveObject }?.let { it -> showCode(node, it) }
        val text = node.nodeId.takeIf { it -> node !is CPrimitiveObject && it.isNotEmpty() }
            ?.let { it -> textOfCode(node, it) }
        val included = (node as? CArchetypeRoot)?.takeIf { it -> texts is OperationalTemplate && !it.isRoot }?.archetypeRef
        return TreeItem("$parentId/[${node.nodeId}]#$index", node.rmTypeName, aomTypeName(node::class.simpleName ?: ""), hasChildren,
            ConstraintNode(node, status, code, text, includedArchetype = included))
    }

    private fun attributeItem(parentId: String, node: CAttribute, parentStatus: SpecialisationStatus, rmProperty: BmmProperty?): TreeItem {
        val name = node.differentialPath?.let { it -> showText(node, it) } ?: node.rmAttributeName
        val status = if (parentStatus == SpecialisationStatus.ADDED || !archetype.isDifferential) parentStatus else attributeStatus(node, parentStatus)
        return TreeItem("$parentId/@$name", name, "C_ATTRIBUTE", node.children.isNotEmpty(), ConstraintNode(node, status, rmProperty = rmProperty))
    }

    // ---- Default values ----

    /** The attributes of an object of a default value, or the values of an attribute. */
    private fun defaultChildren(item: TreeItem, payload: ConstraintNode): List<TreeItem> =
        when (val node = payload.constraint) {
            is CComplexObject -> node.attributes.map { it -> defaultAttributeItem(item.id, it, payload.status) }
            is CAttribute -> node.children.mapIndexed { index, it -> defaultObjectItem(item.id, it, index, payload.status) }
            else -> emptyList()
        }

    /** An attribute of an object of a default value, with the [status] of the object whose default it is. */
    private fun defaultAttributeItem(parentId: String, node: CAttribute, status: SpecialisationStatus): TreeItem =
        TreeItem("$parentId/@${node.rmAttributeName}", node.rmAttributeName, "C_ATTRIBUTE", node.children.isNotEmpty(),
            ConstraintNode(node, status, isDefault = true))

    /** A value of an attribute of a default value: a primitive value or an object (with no node id). */
    private fun defaultObjectItem(parentId: String, node: CObject, index: Int, status: SpecialisationStatus): TreeItem =
        TreeItem("$parentId/#$index", node.rmTypeName, aomTypeName(node::class.simpleName ?: ""),
            node is CComplexObject && node.attributes.isNotEmpty(), ConstraintNode(node, status, isDefault = true))

    // ---- Codes ----

    /** [code], of [node], as shown ([codeDisplay]): in the coding chosen, looked up in the archetype [node] is in. */
    fun showCode(node: ArchetypeConstraint, code: String): String {
        val display = codeDisplay ?: return code
        return includingArchetypeRef(node)?.let { it -> display.code(code, it) } ?: artefact?.let { it -> display.code(code, it) } ?: code
    }

    /** [text] (a path, a constraint), of [node], with its codes as shown (see [showCode]). */
    fun showText(node: ArchetypeConstraint, text: String): String {
        val display = codeDisplay ?: return text
        return includingArchetypeRef(node)?.let { it -> display.text(text, it) } ?: artefact?.let { it -> display.text(text, it) } ?: text
    }

    /** In an operational template, the reference of the archetype included that [node] is in (the nearest archetype root above it); null if none. */
    private fun includingArchetypeRef(node: ArchetypeConstraint): String? {
        if (texts !is OperationalTemplate) return null
        var csr: ArchetypeConstraint? = node.parent
        while (csr != null) {
            if (csr is CArchetypeRoot && !csr.isRoot) return csr.archetypeRef
            csr = csr.parent
        }
        return null
    }

    // ---- Texts ----

    /**
     * The text of [code], of [node] (or of a term code in it), in the language shown: in the
     * terminology of [texts]; in an operational template, that of the archetype included that
     * [node] is in (the nearest archetype root above it), else of the template.
     */
    fun textOfCode(node: ArchetypeConstraint, code: String): String? =
        terminologiesOf(node).firstNotNullOfOrNull { it -> it.definitionForCode(options.language, code)?.text }

    /** The terminologies in which to find the codes of [node], first that of the archetype it is in. */
    private fun terminologiesOf(node: ArchetypeConstraint): List<ArchetypeTerminology> {
        val opt = texts as? OperationalTemplate ?: return listOf(texts.terminology)
        // the code of the root of an included archetype is one of the archetype it is in
        var csr: ArchetypeConstraint? = if (node is CArchetypeRoot) node.parent else node
        while (csr != null) {
            if (csr is CArchetypeRoot && !csr.isRoot && opt.hasComponentTerminology(csr.archetypeRef))
                return listOf(opt.componentTerminology(csr.archetypeRef), opt.terminology)
            csr = csr.parent
        }
        return listOf(opt.terminology)
    }

    /**
     * The specialisation status of [node]: in a flat archetype, as set by the flattener; in a
     * differential archetype, from its node id (that of a primitive object, from its attribute).
     */
    private fun objectStatus(node: CObject, parentStatus: SpecialisationStatus?): SpecialisationStatus {
        val codeStatus = codeStatus(node)
        return when {
            depth == 0 -> SpecialisationStatus.ADDED
            // a code added or redefined at this level says so, whatever the flattener set (e.g. the root)
            codeStatus == SpecialisationStatus.ADDED || codeStatus == SpecialisationStatus.REDEFINED -> codeStatus
            !archetype.isDifferential -> node.specialisationStatus.takeIf { it -> it != SpecialisationStatus.UNDEFINED } ?: parentStatus ?: SpecialisationStatus.ADDED
            node is CPrimitiveObject -> parentStatus ?: SpecialisationStatus.ADDED
            // a node of a differential archetype with an inherited code redefines it (e.g. its occurrences)
            codeStatus == SpecialisationStatus.INHERITED -> SpecialisationStatus.REDEFINED
            else -> parentStatus ?: SpecialisationStatus.ADDED
        }
    }

    /** The specialisation status of [node] by its code, at the level of [archetype]; null if it has no code (e.g. a primitive object). */
    private fun codeStatus(node: CObject): SpecialisationStatus? =
        node.nodeId.takeIf { it -> node !is CPrimitiveObject && Adl2TermCodeTools.isValidCode(it) }
            ?.let { it -> Adl2TermCodeTools.specialisationStatusFromCode(it, depth) }
            ?.takeIf { it -> it != SpecialisationStatus.UNDEFINED }

    /** In a differential archetype, an attribute under a redefined object is redefined, unless its objects are all added. */
    private fun attributeStatus(node: CAttribute, parentStatus: SpecialisationStatus): SpecialisationStatus =
        when {
            node.children.isNotEmpty() && node.children.all { it -> objectStatus(it, null) == SpecialisationStatus.ADDED } -> SpecialisationStatus.ADDED
            else -> SpecialisationStatus.REDEFINED
        }

    // ---- RM overlay ----

    /** The RM class of [node]; null if none in the RM. */
    private fun rmClass(node: CObject): BmmClass? =
        refModel?.let { model -> runCatching { model.takeIf { it -> it.hasClassDefinition(node.rmTypeName) }?.classDefinition(node.rmTypeName) }.getOrNull() }

    /** The properties of the RM class of [node] that it does not constrain. */
    private fun rmProperties(node: CComplexObject): List<BmmProperty> {
        val cls = rmClass(node) ?: return emptyList()
        val constrained = node.attributes.map { it -> it.rmAttributeName }.toSet()
        return cls.asFlatProperties().features.values.filterIsInstance<BmmProperty>().filter { it -> it.name !in constrained }
    }

    private fun rmPropertyItems(parentId: String, node: CComplexObject): List<TreeItem> {
        if (!options.isRmOverlay)
            return emptyList()
        val cls = rmClass(node) ?: return emptyList()
        return rmProperties(node).map { it ->
            TreeItem("$parentId/~${it.name}", it.name, "", true, RmPropertyNode(it, ClosureProperty(it, listOf(cls), 1)))
        }
    }

    private fun closure(rootClass: BmmClass): ClosureTreeSource =
        closures.getOrPut(rootClass.name) { ClosureTreeSource(rootClass) }
}

/**
 * The matcher of the RM types conforming to the archetype parent class of [refModel] (its AMM
 * profile's `archetype_parent_class`, e.g. LOCATABLE for openEHR); null if it has none.
 */
private fun parentClassMatcher(refModel: BmmModel?): ((String) -> Boolean)? {
    val model = refModel ?: return null
    val parentClass = model.ammProfile?.archetypeParentClass?.takeIf { it -> it.isNotEmpty() } ?: return null
    return { rmType -> runCatching { model.typeConformsTo(rmType, parentClass) }.getOrDefault(false) }
}

/**
 * Expand the tree of [source] (in [state]) as far as the structure of the archetype: the
 * attributes, and the objects of the archetype parent class of its RM ([isParentClass], e.g.
 * LOCATABLE), except those with none under them (e.g. ELEMENTs), whose contents are only shown on
 * demand; the root is expanded whatever its class. The RM properties shown over the constraints
 * are not expanded. If [isParentClass] is null (no parent class), all the constraints are
 * expanded. At most [maxRows] nodes are visited.
 */
fun expandStructure(state: TreeState, source: TreeSource, isParentClass: ((String) -> Boolean)?, maxRows: Int = MAX_EXPANDED_ROWS) {
    var rows = 0
    // true if [item] is an object of the parent class, or has one under it
    fun visit(item: TreeItem, isRoot: Boolean): Boolean {
        val node = (item.payload as? ConstraintNode)?.constraint ?: return false
        rows++
        val children = if (item.hasChildren && rows < maxRows) source.children(item) else emptyList()
        // all are visited (not any), to expand the attributes under each
        val hasParentClass = children.map { it -> visit(it, false) }.any { it -> it }
        val isParentClassObject = node is CObject && isParentClass?.invoke(node.rmTypeName) == true
        val isExpanded = when {
            !item.hasChildren -> false
            isParentClass == null || isRoot || node is CAttribute -> true
            else -> isParentClassObject && hasParentClass
        }
        if (isExpanded)
            state.expand(item)
        return hasParentClass || isParentClassObject
    }
    source.roots().forEach { it -> visit(it, true) }
}

// ---- Rendering ----

/**
 * The label of a node: an object, if [isDomainView], as the text of its code, with its node id
 * if shown, in the form `id4.1|text|`; its node id alone if its code has no text; its RM type if
 * neither is shown; else (in RM terms) as its RM type and its node id and text; an attribute as its name; an RM property (not constrained) subdued, as node ids.
 */
private fun definitionLabel(item: TreeItem, isDomainView: Boolean, colours: DefinitionColours): List<TextPart>? =
    when (val payload = item.payload) {
        is ConstraintNode -> {
            val colour = if (payload.isDefault) colours.defaultValue else colours.status(payload.status)
            when (val node = payload.constraint) {
                is CObject -> {
                    // in domain terms, the RM type only of an object with neither a text nor a code shown
                    val rmType = TextPart(node.rmTypeName, color = colour).takeIf { _ -> !isDomainView || (payload.text == null && payload.code == null) }
                    val separator = TextPart(" ").takeIf { _ -> rmType != null && (payload.code != null || payload.text != null) }
                    // in an OPT, the root of an included archetype with the archetype's id
                    listOfNotNull(rmType, separator) + codedText(payload.code, payload.text, colour) +
                        listOfNotNull(payload.includedArchetype?.let { it -> TextPart(" $it", isSubdued = true) })
                }
                else -> listOf(TextPart(item.label, color = colour))
            }
        }
        is SlotAssertionNode -> listOf(TextPart(if (payload.isInclude) "include" else "exclude", isSubdued = true))
        is DefaultObjectNode -> listOf(TextPart(item.label, color = colours.defaultValue))
        is RmPropertyNode, is ClosureNode -> listOf(TextPart(item.label, color = colours.rmDefault))
        else -> null
    }

/**
 * [code] and [text] in the standard form `code|text|` (the code and bars subdued), or either
 * alone if the other is null.
 */
private fun codedText(code: String?, text: String?, colour: Color?): List<TextPart> =
    when {
        code != null && text != null -> listOf(TextPart("$code|", isSubdued = true), TextPart(text, color = colour), TextPart("|", isSubdued = true))
        code != null -> listOf(TextPart(code, isSubdued = true))
        text != null -> listOf(TextPart(text, color = colour))
        else -> emptyList()
    }

/**
 * The icon of a node: if [isDomainIcons], that of its RM class (in [refModel]), if it has one;
 * else by its AOM kind, occurrences and specialisation status.
 */
@Composable
private fun definitionIcon(item: TreeItem, isDomainIcons: Boolean, refModel: BmmModel?): Painter? =
    when (val payload = item.payload) {
        is ConstraintNode -> when {
            payload.isDefault -> defaultIcon(payload)
            else -> (if (isDomainIcons) domainIcon(payload.constraint, refModel) else null) ?: aomIcon(payload)
        }
        is DefaultObjectNode -> amIcons.painter("default_block-${statusName(payload.status)}")
        is SlotAssertionNode -> amIcons.painter(if (payload.isInclude) "slot_include" else "slot_exclude")
        is RmPropertyNode -> BmmIcons.painter(payload.property)
        is ClosureProperty -> BmmIcons.painter(payload.property)
        is ClosureClass -> payload.bmmClass?.let { it -> BmmIcons.painter(it) }
        else -> null
    }

/**
 * The domain icon of [node], an object of the definition of an archetype on [refModel]: that of
 * its RM class published with the RM (see [RmIcons]; a slot or a reference to an archetype in its
 * variant), else that of BMM classes (e.g. abstract or not); null if its class is not in [refModel].
 */
@Composable
private fun domainIcon(node: ArchetypeConstraint, refModel: BmmModel?): Painter? {
    val obj = node as? CObject ?: return null
    val cls = refModel?.let { model -> runCatching { model.takeIf { it -> it.hasClassDefinition(obj.rmTypeName) }?.classDefinition(obj.rmTypeName) }.getOrNull() }
    val source = refModel?.let { it -> AwbIcons.rmIconSource(it) }
    val variant = when (obj) {
        is ArchetypeSlot -> SLOT_VARIANT
        is CArchetypeRoot -> REFERENCE_VARIANT
        else -> null
    }
    return when (cls) {
        null -> null
        else -> source?.let { it -> RmIcons.painter(it, cls, obj.rmTypeName, variant) } ?: BmmIcons.painter(cls)
    }
}

private const val SLOT_VARIANT: String = "slot"
private const val REFERENCE_VARIANT: String = "reference"

@Composable
private fun aomIcon(node: ConstraintNode): Painter? {
    val constraint = node.constraint
    if (constraint is CAttribute)
        // the same as the icons of the properties of BMM classes
        return BmmIcons.propertyPainter(constraint.isMultiple, attributeIsMandatory(constraint, node.rmProperty))
    val kind = when (constraint) {
        is CArchetypeRoot -> "c_archetype_root"
        is CComplexObjectProxy -> "c_complex_object_proxy"
        is CComplexObject -> "c_complex_object"
        is ArchetypeSlot -> "archetype_slot"
        is CPrimitiveObject -> "c_primitive_object"
        else -> return null
    }
    return amIcons.painter("$kind-${multiplicityName(constraint)}-${statusName(node.status)}")
}

/**
 * The icon of [node], of a default value: variants of those of the definition: of an attribute,
 * the arrow with `=`; of an object or a primitive value, hollow, with `=` for the multiplicity.
 */
@Composable
private fun defaultIcon(node: ConstraintNode): Painter? =
    when (val constraint = node.constraint) {
        is CAttribute -> amIcons.painter("c_attribute-default")
        is CComplexObject -> amIcons.painter("c_complex_object-default-${statusName(node.status)}")
        is CPrimitiveObject -> amIcons.painter("c_primitive_object-default-${statusName(node.status)}")
        else -> null
    }

/** The specialisation [status] in the names of the icons. */
private fun statusName(status: SpecialisationStatus): String =
    when (status) {
        SpecialisationStatus.REDEFINED -> "redefined"
        SpecialisationStatus.INHERITED -> "inherited"
        else -> "added"
    }

/** True if [node] is mandatory: by its existence, else by that of the RM property [rmProperty] it constrains, if known. */
fun attributeIsMandatory(node: CAttribute, rmProperty: BmmProperty?): Boolean =
    node.existence?.isMandatory ?: rmProperty?.isMandatory ?: false

/** The multiplicity of [node] in the names of the icons: of the occurrences of an object, of the existence and cardinality of an attribute. */
fun multiplicityName(node: ArchetypeConstraint): String {
    val (isMultiple, isMandatory) = when (node) {
        is CAttribute -> node.isMultiple to (node.existence?.isMandatory ?: false)
        is CObject -> when (val occurrences = node.occurrences) {
            null -> (node.parent as? CAttribute)?.isMultiple.let { it -> it == true } to ((node.parent as? CAttribute)?.isMultiple != true)
            else -> occurrences.isMultiple to (occurrences.lower >= 1)
        }
        else -> false to false
    }
    return (if (isMultiple) "multiple" else "single") + "_" + (if (isMandatory) "mandatory" else "optional")
}

/** The colour of the specialisation [status] (as in the icons); null for none. */
/**
 * The colours of the definition tree in the dark theme if [isDark], else the light: those of the
 * specialisation statuses of the nodes ([status]), the same in the key of the toolbar; and of the
 * RM ([rmDefault]: the properties not constrained, and the constraints of the RM that hold where
 * the archetype has none, e.g. the existence of an attribute); and of the default values
 * ([defaultValue]).
 */
class DefinitionColours(isDark: Boolean) {

    /** Added nodes: bright, near-white with a touch of blue (dark theme); near-black with a touch of blue (light). */
    val added: Color = if (isDark) Color(0xFFF3F8FF) else Color(0xFF14213D)

    val redefined: Color = if (isDark) Color(0xFFF68728) else Color(0xFFE07B24)

    /** Inherited nodes: a light grey (dark theme), a mid grey (light). */
    val inherited: Color = if (isDark) Color(0xFFB9BFCA) else Color(0xFF7A7F89)

    /** The RM: a light-mid blue, as bright as [inherited]. */
    val rmDefault: Color = if (isDark) Color(0xFFA9C0E6) else Color(0xFF6382B5)

    /** Default values (`.default` blocks, and the defaults of primitive constraints): yellow (dark theme), a dark gold (light). */
    val defaultValue: Color = if (isDark) Color(0xFFF2D04B) else Color(0xFFA67C00)

    fun status(status: SpecialisationStatus): Color? =
        when (status) {
            SpecialisationStatus.ADDED -> added
            SpecialisationStatus.REDEFINED -> redefined
            SpecialisationStatus.INHERITED -> inherited
            SpecialisationStatus.UNDEFINED -> null
        }
}

/** The colours of the definition tree in the current theme. */
@Composable
fun definitionColours(): DefinitionColours = DefinitionColours(isSystemInDarkTheme())

/**
 * The columns of the tree-table of the definition of [source]: the existence of an attribute;
 * the occurrences of an object, or the cardinality of an attribute (each a constraint of one kind
 * of node only); and the constraint of a leaf node, or a default value.
 */
private fun definitionColumns(source: DefinitionTreeSource, colours: DefinitionColours): List<TableColumn<TreeItem>> =
    listOf(
        TableColumn("Existence", 0.08f, monospace = true, links = { it -> existenceParts(it, colours) }) { it -> existenceParts(it, colours).joinToString("") { part -> part.text } },
        TableColumn("Occ./Card.", 0.1f, monospace = true) { it -> occurrencesOrCardinalityText(it) },
        TableColumn("Constraint", 0.3f, monospace = true, links = { it -> constraintParts(it, source, colours) }) { it -> constraintText(it, source) }
    )

/**
 * The existence of an attribute: that of the archetype; else (in grey) that of the RM property
 * it constrains; and that of an RM property shown over the definition.
 */
private fun existenceParts(item: TreeItem, colours: DefinitionColours): List<TextPart> =
    when (val payload = item.payload) {
        // the attributes of a default value are values, not constraints
        is ConstraintNode -> if (payload.isDefault) emptyList() else when (val node = payload.constraint) {
            is CAttribute -> when (val existence = node.existence) {
                null -> payload.rmProperty?.let { it -> listOf(TextPart(rmExistence(it), color = colours.rmDefault)) } ?: emptyList()
                else -> listOf(TextPart(existence.asString()))
            }
            else -> emptyList()
        }
        is RmPropertyNode -> listOf(TextPart(rmExistence(payload.property), color = colours.rmDefault))
        else -> emptyList()
    }

/** The existence of [property] in its RM: 1 if mandatory, else 0..1. */
private fun rmExistence(property: BmmProperty): String =
    (if (property.isMandatory) MultiplicityInterval.makeMandatory() else MultiplicityInterval.makeOptional()).asString()

/** The occurrences of an object, or the cardinality of an attribute. */
private fun occurrencesOrCardinalityText(item: TreeItem): String =
    when (val node = (item.payload as? ConstraintNode)?.constraint) {
        is CAttribute -> node.cardinality?.asString() ?: ""
        is CObject -> node.occurrences?.asString() ?: ""
        else -> ""
    }

/**
 * The constraint of a node other than its structure: of a primitive object, of a reference to an
 * archetype, of a proxy, of a slot; a default value (a primitive value, or a whole default object
 * on one line).
 */
private fun constraintText(item: TreeItem, source: DefinitionTreeSource): String =
    when (val payload = item.payload) {
        is ConstraintNode -> when (val node = payload.constraint) {
            is CTerminologyCode -> {
                val text = source.textOfCode(node, node.constraint)
                source.showText(node, node.asString()) + (text?.let { it -> "  ($it)" } ?: "")
            }
            is CPrimitiveObject -> node.asString()
            // in an OPT, an included archetype is no longer a constraint (its id is in the node's label)
            is CArchetypeRoot -> if (payload.includedArchetype != null) "" else node.archetypeRef
            is CComplexObjectProxy -> "use_node ${source.showText(node, node.targetPath)}"
            is ArchetypeSlot -> if (node.isClosed) "closed" else ""
            else -> ""
        }
        is SlotAssertionNode -> payload.assertion.sourceText
        is DefaultObjectNode -> source.artefact?.let { it -> source.codeDisplay?.text(defaultObjectText(payload.defaultObject), it) } ?: defaultObjectText(payload.defaultObject)
        else -> ""
    }

/**
 * The constraint of a node (see [constraintText]), with the default values in their colour: all of
 * a node of a default value, and the default of a primitive constraint (`; = value`).
 */
private fun constraintParts(item: TreeItem, source: DefinitionTreeSource, colours: DefinitionColours): List<TextPart> {
    val text = constraintText(item, source)
    val payload = item.payload
    return when {
        text.isEmpty() -> emptyList()
        payload is DefaultObjectNode || (payload as? ConstraintNode)?.isDefault == true -> listOf(TextPart(text, color = colours.defaultValue))
        (payload as? ConstraintNode)?.constraint.let { it -> it is CPrimitiveObject && it.hasDefaultValue } -> {
            val start = text.indexOf(DEFAULT_VALUE_MARK)
            // a term code's default is within its brackets: `[ac1; = at6]`
            val end = if (payload.let { it -> (it as ConstraintNode).constraint is CTerminologyCode }) text.indexOf(']', start).takeIf { it -> it >= 0 } ?: text.length else text.length
            when {
                start < 0 -> listOf(TextPart(text))
                else -> listOfNotNull(
                    TextPart(text.substring(0, start)),
                    TextPart(text.substring(start, end), color = colours.defaultValue),
                    text.substring(end).takeIf { it -> it.isNotEmpty() }?.let { it -> TextPart(it) }
                )
            }
        }
        else -> listOf(TextPart(text))
    }
}

/** The start of the default value of a primitive constraint in its text. */
private const val DEFAULT_VALUE_MARK: String = "; = "

/** [obj], a default value, on one line: `value = 2, symbol = [at6]`, an object as `TYPE(...)`. */
private fun defaultObjectText(obj: CComplexObject): String =
    obj.attributes.joinToString(", ") { attr ->
        attr.rmAttributeName + " = " + when (val value = attr.children.singleOrNull()) {
            is CPrimitiveObject -> value.asString()
            is CComplexObject -> "${value.rmTypeName}(${defaultObjectText(value)})"
            else -> ""
        }
    }

/** The label of the default value of an object in the tree. */
private const val DEFAULT_LABEL: String = ".default"

private val amIcons: SvgIcons = SvgIcons("icons/am")

private const val MAX_EXPANDED_ROWS: Int = 5000
