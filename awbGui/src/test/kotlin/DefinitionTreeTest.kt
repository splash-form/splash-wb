import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.splashform.aom2.model.archetype.Archetype
import org.splashform.aom2.model.archetype.ArchetypeHrid
import org.splashform.aom2.model.archetype.MultiplicityInterval
import org.splashform.aom2.model.constraint.CAttribute
import org.splashform.aom2.model.constraint.CComplexObject
import org.splashform.aom2.model.constraint.SpecialisationStatus
import org.splashform.aom2.model.primitive.CString
import org.splashform.aom2.model.terminology.Adl2TermCodeTools
import org.splashform.aom2.model.terminology.ArchetypeTerm
import org.splashform.aom2.model.terminology.ArchetypeTerminology
import org.splashform.awbGui.ConstraintNode
import org.splashform.awbGui.DefaultObjectNode
import org.splashform.awbGui.DefinitionOptions
import org.splashform.awbGui.DefinitionTreeSource
import org.splashform.awbGui.expandStructure
import org.splashform.awbGui.multiplicityName
import org.splashform.workbenchUi.TreeItem
import org.splashform.workbenchUi.TreeState

class DefinitionTreeTest {

    /** OBSERVATION[id1] matches { data matches { HISTORY[id2] matches { events matches { EVENT[id3] occurrences matches {0..*} } } } } */
    private fun archetype(): Archetype {
        val event = CComplexObject("EVENT", "id3").also { it -> it.setOccurrences(MultiplicityInterval.makeOpen()) }
        val history = CComplexObject("HISTORY", "id2").also { it ->
            it.putAttribute(CAttribute.makeMultiple("events").also { events -> events.putChild(event) })
        }
        val root = CComplexObject("OBSERVATION", "id1").also { it ->
            it.putAttribute(CAttribute.makeSingle("data").also { data -> data.putChild(history) })
        }
        val terminology = ArchetypeTerminology.makeDifferential("en", "id1").also { it ->
            it.putDefinitionAndTranslations(mapOf("en" to ArchetypeTerm.makeAll("id2", "History", "The history.")), "id2")
        }
        return Archetype.make(ArchetypeHrid.makeFromString("openEHR-EHR-OBSERVATION.test.v1.0.0"), root, terminology)
    }

    private fun source(isNodeIds: Boolean = true): DefinitionTreeSource {
        val archetype = archetype()
        return DefinitionTreeSource(archetype, archetype, null, DefinitionOptions("en", isNodeIds, isRmOverlay = true))
    }

    private fun DefinitionTreeSource.child(item: TreeItem, label: String): TreeItem =
        children(item).single { it -> it.label == label }

    @Test
    fun theDefinitionIsATreeOfObjectsAndAttributes() {
        val source = source()
        val root = source.roots().single()
        assertEquals("OBSERVATION", root.label)
        val data = source.child(root, "data")
        val history = source.child(data, "HISTORY")
        val event = source.child(source.child(history, "events"), "EVENT")
        assertTrue(!event.hasChildren)
        assertEquals("C_ATTRIBUTE", data.kind)
        assertEquals("C_COMPLEX_OBJECT", history.kind)
    }

    @Test
    fun aDefaultValueIsATreeUnderItsObject() {
        val archetype = archetype()
        val history = archetype.definition.attributes.single().children.single() as CComplexObject
        history.defaultObject = CComplexObject("HISTORY", Adl2TermCodeTools.PRIMITIVE_NODE_ID).also { it ->
            it.putAttribute(CAttribute.makeSingle("summary").also { summary ->
                summary.putChild(CComplexObject("ITEM_TREE", Adl2TermCodeTools.PRIMITIVE_NODE_ID).also { tree ->
                    tree.putAttribute(CAttribute.makeSingle("archetype_node_id").also { attr -> attr.putChild(CString().also { s -> s.addString("x") }) })
                })
            })
        }
        val source = DefinitionTreeSource(archetype, archetype, null, DefinitionOptions("en", true, false))
        val historyItem = source.child(source.child(source.roots().single(), "data"), "HISTORY")
        // after the attributes
        val default = source.children(historyItem).last()
        assertEquals(".default", default.label)
        assertTrue(default.payload is DefaultObjectNode && default.hasChildren)
        val summary = source.child(default, "summary")
        val tree = source.child(summary, "ITEM_TREE")
        val value = source.child(source.child(tree, "archetype_node_id"), "String")
        listOf(summary, tree, value).forEach { it -> assertTrue((it.payload as ConstraintNode).isDefault, it.label) }
        // the constraints of the definition are not defaults
        assertTrue(!(historyItem.payload as ConstraintNode).isDefault)
    }

    @Test
    fun anObjectHasItsCodeAndTheTextOfIt() {
        val source = source()
        val history = source.child(source.child(source.roots().single(), "data"), "HISTORY")
        val node = history.payload as ConstraintNode
        assertEquals("id2", node.code)
        assertEquals("History", node.text)
        assertEquals(SpecialisationStatus.ADDED, node.status)
    }

    @Test
    fun theCodesCanBeLeftOut() {
        val source = source(isNodeIds = false)
        assertNull((source.roots().single().payload as ConstraintNode).code)
    }

    /** The events of [archetype] with a removed (prohibited) POINT_EVENT[id4] added after EVENT[id3]. */
    private fun withRemovedEvent(isShowRemoved: Boolean): Pair<DefinitionTreeSource, TreeItem> {
        val archetype = archetype()
        val events = archetype.definition.attributeAtPath("/data[id2]/events")
        events.putChild(CComplexObject("POINT_EVENT", "id4").also { it -> it.setOccurrences(MultiplicityInterval.makeProhibited()) })
        val source = DefinitionTreeSource(archetype, archetype, null, DefinitionOptions("en", true, false, isShowRemoved))
        return Pair(source, source.child(source.child(source.child(source.roots().single(), "data"), "HISTORY"), "events"))
    }

    @Test
    fun removedNodesCanBeHidden() {
        val (shown, shownEvents) = withRemovedEvent(true)
        assertEquals(listOf("EVENT", "POINT_EVENT"), shown.children(shownEvents).map { it -> it.label })
        val (hidden, hiddenEvents) = withRemovedEvent(false)
        assertEquals(listOf("EVENT"), hidden.children(hiddenEvents).map { it -> it.label })
    }

    @Test
    fun removedAttributesCanBeHidden() {
        fun protocolShown(isShowRemoved: Boolean): Boolean {
            val archetype = archetype()
            archetype.definition.putAttribute(CAttribute.makeSingle("protocol").also { it -> it.setProhibited() })
            val source = DefinitionTreeSource(archetype, archetype, null, DefinitionOptions("en", true, false, isShowRemoved))
            return source.children(source.roots().single()).any { it -> it.label == "protocol" }
        }
        assertTrue(protocolShown(true))
        assertTrue(!protocolShown(false))
    }

    @Test
    fun withoutAReferenceModelThereAreNoRmProperties() {
        val source = source()
        assertEquals(listOf("data"), source.children(source.roots().single()).map { it -> it.label })
    }

    @Test
    fun theMultiplicityOfANodeNamesItsIcon() {
        val source = source()
        val events = source.child(source.child(source.child(source.roots().single(), "data"), "HISTORY"), "events")
        val event = source.child(events, "EVENT")
        assertEquals("multiple_optional", multiplicityName((events.payload as ConstraintNode).constraint))
        assertEquals("multiple_optional", multiplicityName((event.payload as ConstraintNode).constraint))
        assertEquals("single_optional", multiplicityName((source.child(source.roots().single(), "data").payload as ConstraintNode).constraint))
    }

    /**
     * OBSERVATION[id1] { data { HISTORY[id2] { events { EVENT[id3] { data { ITEM_TREE[id4] {
     * items { ELEMENT[id5] { value { DV_TEXT[id6] { value { String } } } } } } } } } } } }
     */
    private fun deepArchetype(): Archetype {
        val text = CComplexObject("DV_TEXT", "id6")
        val element = CComplexObject("ELEMENT", "id5").also { it ->
            it.putAttribute(CAttribute.makeSingle("value").also { value -> value.putChild(text) })
        }
        fun objectWith(rmType: String, nodeId: String, attribute: CAttribute, child: CComplexObject): CComplexObject =
            CComplexObject(rmType, nodeId).also { it -> it.putAttribute(attribute.also { attr -> attr.putChild(child) }) }
        val tree = objectWith("ITEM_TREE", "id4", CAttribute.makeMultiple("items"), element)
        val event = objectWith("EVENT", "id3", CAttribute.makeSingle("data"), tree)
        val history = objectWith("HISTORY", "id2", CAttribute.makeMultiple("events"), event)
        val root = objectWith("OBSERVATION", "id1", CAttribute.makeSingle("data"), history)
        return Archetype.make(ArchetypeHrid.makeFromString("openEHR-EHR-OBSERVATION.deep.v1.0.0"), root, ArchetypeTerminology.makeDifferential("en", "id1"))
    }

    /** The labels of the rows of [state] shown, indented by depth. */
    private fun shown(state: TreeState): List<String> {
        val result = mutableListOf<String>()
        fun add(items: List<TreeItem>, depth: Int) {
            items.forEach { it ->
                result.add("  ".repeat(depth) + it.label)
                state.expanded[it.id]?.let { children -> add(children, depth + 1) }
            }
        }
        add(state.roots, 0)
        return result
    }

    private val locatables: Set<String> = setOf("OBSERVATION", "HISTORY", "EVENT", "ITEM_TREE", "ELEMENT")

    @Test
    fun theStructureIsExpandedDownToTheLeafLocatables() {
        val archetype = deepArchetype()
        val source = DefinitionTreeSource(archetype, archetype, null, DefinitionOptions("en", true, false))
        val state = TreeState(source)
        expandStructure(state, source, { it -> it in locatables })
        assertEquals(
            listOf("OBSERVATION", "  data", "    HISTORY", "      events", "        EVENT", "          data", "            ITEM_TREE", "              items", "                ELEMENT"),
            shown(state)
        )
        // the attributes of the ELEMENT are expanded, for when it is
        val element = state.expanded.values.flatten().single { it -> it.label == "ELEMENT" }
        state.expand(element)
        assertEquals(listOf("value", "DV_TEXT"), shown(state).drop(9).map { it -> it.trim() })
    }

    @Test
    fun withoutAParentClassAllTheConstraintsAreExpanded() {
        val archetype = deepArchetype()
        val source = DefinitionTreeSource(archetype, archetype, null, DefinitionOptions("en", true, false))
        val state = TreeState(source)
        expandStructure(state, source, null)
        assertEquals("DV_TEXT", shown(state).last().trim())
    }
}
