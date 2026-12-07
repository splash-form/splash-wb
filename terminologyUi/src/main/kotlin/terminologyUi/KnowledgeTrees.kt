package org.splashform.terminologyUi

import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.dp
import org.splashform.terminology.TerminologyAccess
import org.splashform.workbenchUi.SearchField
import org.splashform.workbenchUi.SvgIcons
import org.splashform.workbenchUi.TreeItem
import org.splashform.workbenchUi.TreeSource
import org.splashform.workbenchUi.TreeView

// ---- Nodes ----

/** An issuer of the terminology repository: a node of the Terminology tree. */
class IssuerNode(issuer: String) {
    val issuer: String = issuer
}

/** The group of the code sets ([isValueSets] false) or value sets of [issuer]: a node of the Terminology tree. */
class GroupNode(issuer: String, isValueSets: Boolean) {
    val issuer: String = issuer
    val isValueSets: Boolean = isValueSets
}

/**
 * The tree of the terminology repository of [access]: the registry of the code systems
 * ([KnowledgeResource.CodeSystems]), then each issuer (of the registry, or with a directory, in
 * order of name, empty ones too), labelled with its number of resources (`openehr (21)`), with
 * its code sets, its terminology and its value sets, those it has.
 */
class TerminologyTreeSource(access: TerminologyAccess) : TreeSource {

    val access: TerminologyAccess = access

    override fun roots(): List<TreeItem> {
        val repository = access.terminologies
        val issuers = (repository.codeSystems.map { it -> it.issuer.lowercase() } + repository.issuers).filter { it -> it.isNotEmpty() }.distinct().sorted()
        return listOf(resourceItem(KnowledgeResource.CodeSystems, "Code systems")) +
            issuers.map { it ->
                val count = resourceCount(it)
                TreeItem("issuer/$it", "$it ($count)", "issuer", count > 0, IssuerNode(it))
            }
    }

    /** The number of resources of [issuer]: its code sets, its terminology, and its value sets. */
    private fun resourceCount(issuer: String): Int {
        val repository = access.terminologies
        val terminology = repository.terminology(issuer)
        return repository.codeSets(issuer).size + (if (terminology != null) 1 else 0) + (terminology?.valueSets?.size ?: 0)
    }

    override fun children(item: TreeItem): List<TreeItem> {
        val repository = access.terminologies
        return when (val node = item.payload) {
            // only the groups with something to show
            is IssuerNode -> {
                val terminology = repository.terminology(node.issuer)
                listOfNotNull(
                    TreeItem("code_sets/${node.issuer}", "Code sets", "group", true, GroupNode(node.issuer, false))
                        .takeIf { _ -> repository.codeSets(node.issuer).isNotEmpty() },
                    resourceItem(KnowledgeResource.Terminology(node.issuer), "Terminology").takeIf { _ -> terminology != null },
                    TreeItem("value_sets/${node.issuer}", "Value sets", "group", true, GroupNode(node.issuer, true))
                        .takeIf { _ -> terminology?.valueSets?.isNotEmpty() == true }
                )
            }
            is GroupNode -> when {
                node.isValueSets -> repository.terminology(node.issuer)?.valueSets?.keys?.sorted()?.map { it ->
                    resourceItem(KnowledgeResource.ValueSet(node.issuer, it), it)
                } ?: emptyList()
                else -> repository.codeSets(node.issuer).keys.sorted().map { it -> resourceItem(KnowledgeResource.CodeSet(node.issuer, it), it) }
            }
            else -> emptyList()
        }
    }
}

/** The tree of the units repository: for now, its measurable properties and their units ([KnowledgeResource.PropertyUnits]). */
class UnitsTreeSource : TreeSource {

    override fun roots(): List<TreeItem> = listOf(resourceItem(KnowledgeResource.PropertyUnits, "Property-units"))

    override fun children(item: TreeItem): List<TreeItem> = emptyList()
}

/** The node of [resource], labelled [label]. */
private fun resourceItem(resource: KnowledgeResource, label: String): TreeItem = TreeItem(resource.key, label, "", false, resource)

// ---- Pane ----

/**
 * The tree of the knowledge resources of [kind] of [state], with [header] (e.g. the tabs of the
 * left panel of the workbench) and a search of the resources over it: a click on a resource
 * opens it in a tab; a search result opens its resource at its row. Texts in [language].
 */
@Composable
fun KnowledgePane(state: KnowledgeState, kind: KnowledgeKind, language: String?, modifier: Modifier = Modifier, header: @Composable () -> Unit = {}) {
    Column(modifier) {
        TreeView(
            state = state.tree(kind),
            modifier = Modifier.fillMaxSize(),
            selectedId = state.selectedId,
            onSelect = { it ->
                state.selectedId = it.id
                (it.payload as? KnowledgeResource)?.let { resource -> state.open(resource) }
            },
            contextMenu = { _ -> listOf(ContextMenuItem("Reload the ${kind.title.lowercase()}") { state.reload() }) },
            icon = { it -> KnowledgeIcons.painter(it) },
            header = {
                header()
                SearchField(
                    suggestions = { it -> state.search(it, language) },
                    label = { it -> it.label },
                    detail = { it -> it.detail },
                    onChoose = { it -> state.open(it.resource, it.rowKey) },
                    onSubmit = { it -> state.search(it, language).firstOrNull()?.let { hit -> state.open(hit.resource, hit.rowKey) } != null },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    placeholder = "Search the terminologies and units",
                    icon = { it -> KnowledgeIcons.painter(it.resource.iconName) }
                )
            }
        )
    }
}

// ---- Icons ----

/** The icons of the knowledge resources and the nodes of their trees (`icons/knowledge`). */
object KnowledgeIcons {

    const val TERMINOLOGY: String = "terminology"
    const val UNITS: String = "units"
    const val ISSUER: String = "issuer"
    const val GROUP: String = "group"
    const val CODE_SET: String = "code_set"
    const val VALUE_SET: String = "value_set"
    const val CODE_SYSTEMS: String = "code_systems"

    private val icons: SvgIcons = SvgIcons("icons/knowledge")

    /** The icon [name]. */
    @Composable
    fun painter(name: String): Painter? = icons.painter(name)

    /** The icon of the tab of [resource]: the Terminology icon (`T`), or the Units icon (`U`). */
    @Composable
    fun painter(resource: KnowledgeResource): Painter? = icons.painter(resource.iconName)

    /** The icon of the node [item] of a tree. */
    @Composable
    fun painter(item: TreeItem): Painter? =
        icons.painter(
            when (val node = item.payload) {
                is IssuerNode -> ISSUER
                is GroupNode -> GROUP
                KnowledgeResource.CodeSystems -> CODE_SYSTEMS
                is KnowledgeResource.CodeSet -> CODE_SET
                is KnowledgeResource.Terminology -> TERMINOLOGY
                is KnowledgeResource.ValueSet -> VALUE_SET
                KnowledgeResource.PropertyUnits -> UNITS
                else -> node?.toString() ?: ""
            }
        )
}
