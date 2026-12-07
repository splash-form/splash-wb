import org.splashform.terminology.TerminologyAccess
import org.splashform.terminology.TerminologyEnv
import org.splashform.terminologyUi.GroupNode
import org.splashform.terminologyUi.KnowledgeResource
import org.splashform.terminologyUi.KnowledgeSearch
import org.splashform.terminologyUi.KnowledgeState
import org.splashform.terminologyUi.TerminologyTreeSource
import org.splashform.terminologyUi.knowledgeResourceOfTab
import org.splashform.terminologyUi.knowledgeTabId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Checks the trees and the search of the knowledge resources on the SPLASH terminology and units
 * repositories ([TerminologyEnv]'s, skipped if there are none), and the keys of the resources.
 */
class KnowledgeTreesTest {

    private val access: TerminologyAccess? = TerminologyEnv.availableAccess

    @Test
    fun terminologyTree() {
        val access = access ?: return
        val source = TerminologyTreeSource(access)
        val roots = source.roots()
        assertEquals(KnowledgeResource.CodeSystems, roots.first().payload)
        // all the issuers, empty ones too
        val issuers = roots.drop(1).map { it -> it.label.substringBefore(" (") }
        assertTrue("openehr" in issuers && "iana" in issuers && "hl7" in issuers, issuers.toString())
        // with the number of their resources; an empty one with no children
        assertTrue(roots.first { it -> it.label.startsWith("hl7 ") }.let { it -> it.label == "hl7 (0)" && !it.hasChildren })
        assertEquals("iana (2)", roots.first { it -> it.label.startsWith("iana ") }.label)
        val openehr = roots.first { it -> it.label.startsWith("openehr ") }
        val groups = source.children(openehr)
        assertEquals(listOf("Code sets", "Terminology", "Value sets"), groups.map { it -> it.label })
        assertEquals(KnowledgeResource.Terminology("openehr"), groups[1].payload)
        val valueSets = source.children(groups[2])
        assertTrue(valueSets.isNotEmpty() && valueSets.all { it -> it.payload is KnowledgeResource.ValueSet }, valueSets.toString())
        assertTrue((groups[0].payload as GroupNode).let { it -> !it.isValueSets })
    }

    @Test
    fun search() {
        val access = access ?: return
        val search = KnowledgeSearch(access, "en")
        // a code of a code set, a concept of a terminology, a unit
        assertTrue(search.find("UTF-8").any { it -> it.resource is KnowledgeResource.CodeSet && it.rowKey == "UTF-8" }, search.find("UTF-8").toString())
        assertTrue(search.find("self").any { it -> it.resource == KnowledgeResource.Terminology("openehr") })
        assertTrue(search.find("centimeter").any { it -> it.resource == KnowledgeResource.PropertyUnits && it.rowKey?.startsWith("unit/") == true })
        assertTrue(search.find("").isEmpty())
    }

    @Test
    fun valueConstraints() {
        val access = access ?: return
        val state = KnowledgeState { _ -> }
        // the resources of the value constraints of BMM types, e.g. «openehr.setting», «iso.iso_639-1»
        assertEquals(KnowledgeResource.ValueSet("openehr", "setting"), state.resourceOf("openehr", "setting"))
        assertEquals(KnowledgeResource.CodeSet("iso", "iso_639-1"), state.resourceOf("ISO", "iso_639-1"))
        assertEquals(null, state.resourceOf("openehr", "no_such_set"))
        assertTrue(access.terminologies.isValid)
    }

    @Test
    fun resourceKeys() {
        listOf(KnowledgeResource.CodeSystems, KnowledgeResource.PropertyUnits, KnowledgeResource.CodeSet("iana", "character_sets"),
            KnowledgeResource.Terminology("openehr"), KnowledgeResource.ValueSet("openehr", "setting")).forEach { it ->
            assertEquals(it, knowledgeResourceOfTab(knowledgeTabId(it)), it.key)
        }
        assertEquals(null, knowledgeResourceOfTab("org.openehr.rm.Composition"))
    }
}
