package org.splashform.terminologyUi

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.splashform.terminology.TerminologyAccess
import org.splashform.terminology.TerminologyEnv
import org.splashform.workbenchUi.TreeState

/** The knowledge resources shown in a tab of the left panel of a workbench: the terminologies, or the units. */
enum class KnowledgeKind(val title: String) {
    TERMINOLOGY("Terminology"),
    UNITS("Units")
}

/**
 * A knowledge resource shown in a tab of a workbench: [key] is unique among the resources, [title]
 * is the title of its tab, [iconName] that of its icon (see [KnowledgeIcons]).
 */
sealed class KnowledgeResource(key: String, title: String, iconName: String) {

    val key: String = key

    val title: String = title

    val iconName: String = iconName

    /** The registry of the code systems and their aliases. */
    object CodeSystems : KnowledgeResource("code_systems", "Code systems", KnowledgeIcons.TERMINOLOGY)

    /** The code set [id] of [issuer]. */
    class CodeSet(issuer: String, id: String) : KnowledgeResource("code_set/$issuer/$id", "$issuer:$id", KnowledgeIcons.TERMINOLOGY) {
        val issuer: String = issuer
        val id: String = id
    }

    /** The concept terminology of [issuer]. */
    class Terminology(issuer: String) : KnowledgeResource("terminology/$issuer", "$issuer terminology", KnowledgeIcons.TERMINOLOGY) {
        val issuer: String = issuer
    }

    /** The value set [id] of the terminology of [issuer]. */
    class ValueSet(issuer: String, id: String) : KnowledgeResource("value_set/$issuer/$id", "$issuer:$id", KnowledgeIcons.TERMINOLOGY) {
        val issuer: String = issuer
        val id: String = id
    }

    /** The measurable properties and their units. */
    object PropertyUnits : KnowledgeResource("property_units", "Property-units", KnowledgeIcons.UNITS)

    companion object {
        /** The resource of [key] (see [KnowledgeResource.key]); null if none. */
        fun ofKey(key: String): KnowledgeResource? {
            val parts = key.split('/')
            return when {
                key == CodeSystems.key -> CodeSystems
                key == PropertyUnits.key -> PropertyUnits
                parts.size == 3 && parts[0] == "code_set" -> CodeSet(parts[1], parts[2])
                parts.size == 2 && parts[0] == "terminology" -> Terminology(parts[1])
                parts.size == 3 && parts[0] == "value_set" -> ValueSet(parts[1], parts[2])
                else -> null
            }
        }
    }

    override fun equals(other: Any?): Boolean = other is KnowledgeResource && other.key == key

    override fun hashCode(): Int = key.hashCode()

    override fun toString(): String = key
}

/**
 * The knowledge resources of a window of a workbench: the terminology and units repositories
 * ([access], from [TerminologyEnv]), the states of their trees, the node selected, and the row
 * to show in the view of each resource (e.g. found by a search: [focus], by resource key).
 * [openResource] opens a resource in a tab of the workbench (see [knowledgeTab]).
 */
class KnowledgeState(openResource: (KnowledgeResource) -> Unit) {

    private val openResource: (KnowledgeResource) -> Unit = openResource

    var access: TerminologyAccess by mutableStateOf(TerminologyEnv.access)
        private set

    /** Incremented on each [reload], so that the views are shown afresh. */
    var revision: Int by mutableIntStateOf(0)
        private set

    var terminologyTree: TreeState by mutableStateOf(TreeState(TerminologyTreeSource(access)))
        private set

    var unitsTree: TreeState by mutableStateOf(TreeState(UnitsTreeSource()))
        private set

    /** The id of the node selected in the trees; null if none. */
    var selectedId: String? by mutableStateOf(null)

    /** The row to highlight in the view of each resource, by resource key (see [KnowledgeHit.rowKey]). */
    val focus: MutableMap<String, String> = mutableStateMapOf()

    /** The languages of the terminologies, in order (e.g. for the language selector of a workbench). */
    val languages: List<String>
        get() = access.terminologies.let { repository ->
            repository.issuers.mapNotNull { it -> repository.terminology(it) }.flatMap { it -> it.languages }.distinct().sorted()
        }

    /** The tree of [kind]. */
    fun tree(kind: KnowledgeKind): TreeState =
        when (kind) {
            KnowledgeKind.TERMINOLOGY -> terminologyTree
            KnowledgeKind.UNITS -> unitsTree
        }

    /** Open [resource] in a tab, highlighting its row [rowKey], if given. */
    fun open(resource: KnowledgeResource, rowKey: String? = null) {
        when (rowKey) {
            null -> focus.remove(resource.key)
            else -> focus[resource.key] = rowKey
        }
        openResource(resource)
    }

    /**
     * The resource a value constraint of a BMM type refers to, `issuer.id` (as [issuer] and [id],
     * matched ignoring case): the value set [id] of the terminology of [issuer], else its code set
     * [id]; null if there is none.
     */
    fun resourceOf(issuer: String, id: String): KnowledgeResource? {
        val repository = access.terminologies
        val issuerName = repository.issuers.firstOrNull { it -> it.equals(issuer, ignoreCase = true) } ?: return null
        val valueSet = repository.terminology(issuerName)?.valueSets?.keys?.firstOrNull { it -> it.equals(id, ignoreCase = true) }
        val codeSet = repository.codeSets(issuerName).keys.firstOrNull { it -> it.equals(id, ignoreCase = true) }
        return when {
            valueSet != null -> KnowledgeResource.ValueSet(issuerName, valueSet)
            codeSet != null -> KnowledgeResource.CodeSet(issuerName, codeSet)
            else -> null
        }
    }

    /** Select [resource] in its tree (expanding the nodes above it, and scrolling to it), and open it. */
    fun reveal(resource: KnowledgeResource) {
        val tree = if (resource == KnowledgeResource.PropertyUnits) unitsTree else terminologyTree
        tree.findPath { it -> it.id == resource.key }?.let { it -> tree.reveal(it) }
        selectedId = resource.key
        open(resource)
    }

    /** Read the repositories again (from the same directories), keeping what is expanded in the trees. */
    fun reload() {
        TerminologyEnv.configure(TerminologyEnv.terminologyDir, TerminologyEnv.knowledgeDir)
        access = TerminologyEnv.access
        terminologyTree = TreeState(TerminologyTreeSource(access), terminologyTree)
        unitsTree = TreeState(UnitsTreeSource(), unitsTree)
        revision++
    }

    /** The resources and rows matching [text], in [language] (see [KnowledgeSearch]). */
    fun search(text: String, language: String?): List<KnowledgeHit> = KnowledgeSearch(access, language).find(text)

    companion object {
        /** The language of the texts of [terminology] shown for [language] (the tool's): it, if the terminology has it, else `en`, else its first. */
        fun shownLanguage(terminology: org.splashform.terminology.Terminology, language: String?): String? =
            listOfNotNull(language, DEFAULT_LANGUAGE).firstOrNull { it -> it in terminology.languages } ?: terminology.languages.sorted().firstOrNull()

        const val DEFAULT_LANGUAGE: String = "en"
    }
}
