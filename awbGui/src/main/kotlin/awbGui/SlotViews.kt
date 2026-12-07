package org.splashform.awbGui

import org.splashform.workbenchUi.CentredText
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.splashform.archetypeCompiler.CompilationState
import org.splashform.archetypeLibrary.ArchLibArchetype
import org.splashform.archetypeLibrary.ArchetypeLibrary
import org.splashform.workbenchUi.TreeItem
import org.splashform.workbenchUi.TreeSource
import org.splashform.workbenchUi.TreeState
import org.splashform.workbenchUi.TreeView

/** A slot of an archetype, at [path], of the RM type [rmType]. */
data class SlotNode(val path: String, val rmType: String)

/**
 * The trees of the slots of an archetype: [fillers], the slots of it with the archetypes that
 * can fill each; and [owners], the archetypes with slots that it can fill, with those slots.
 */
data class SlotTrees(val fillers: TreeSource, val owners: TreeSource)

/**
 * The slots of [archetype] (of its differential or flat form, as chosen in [state]) with the
 * archetypes that can fill them; and the archetypes whose slots it can fill. A double click on
 * an archetype (or its context menu) shows it.
 */
@Composable
fun SlotsView(state: LibraryState, archetype: ArchLibArchetype, revision: Int) {
    val library = state.library
    when {
        library == null -> CentredText("")
        !archetype.compilationState.atLeast(CompilationState.VALIDATED_PHASE_1) -> CentredText(
            if (archetype.compileAttempted) "No slots: ${archetype.compilationState.displayName.lowercase()} (see Validity)" else "Not compiled yet"
        )
        else -> {
            val isFlat = state.isFlatView && archetype.isValid
            // the paths with their codes as shown (see CodeDisplay)
            val codes = state.codeDisplay
            GeneratedContent(generatedValue(state, archetype, isFlat, revision, codes) {
                val restorer = codes.freshRestorer()
                slotTrees(library, archetype, isFlat) { artefact, path -> restorer?.restoreCodes(path, artefact) ?: path }
            }) { it ->
                Row(Modifier.fillMaxSize()) {
                    SlotTree(state, "Slots, and the archetypes that can fill them", it.fillers, "No slots", Modifier.weight(1f))
                    VerticalDivider()
                    SlotTree(state, "Archetypes with slots this archetype can fill", it.owners, "None", Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SlotTree(state: LibraryState, title: String, source: TreeSource, emptyText: String, modifier: Modifier) {
    val treeState = remember(source) { TreeState(source).also { it -> it.expandAll() } }
    Column(modifier.fillMaxHeight().padding(4.dp)) {
        Text(title, Modifier.padding(4.dp), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
        HorizontalDivider()
        when {
            source.roots().isEmpty() -> CentredText(emptyText)
            else -> TreeView(
                state = treeState,
                modifier = Modifier.fillMaxWidth().weight(1f),
                onOpen = { it -> (it.payload as? ArchLibArchetype)?.let { archetype -> state.showArchetype(archetype) } ?: false },
                contextMenu = { it ->
                    when (val payload = it.payload) {
                        is ArchLibArchetype -> listOf(ContextMenuItem("Show archetype") { state.showArchetype(payload) })
                        else -> emptyList()
                    }
                },
                icon = { it -> slotTreeIcon(it) }
            )
        }
    }
}

@Composable
private fun slotTreeIcon(item: TreeItem): Painter? =
    when (val payload = item.payload) {
        is ArchLibArchetype -> AwbIcons.painter(payload)
        is SlotNode -> AwbIcons.tool(SLOT_ICON)
        else -> null
    }

/**
 * The [SlotTrees] of [archetype] of [library]: the slots of its flat form if [isFlat], else of
 * its differential form. The archetypes whose slots it can fill are known once the slot fillers
 * of all of them are (see [indexSlotOwners]). The paths of the slots are shown by [showPath] (of
 * the artefact they are in), e.g. with their codes in another coding.
 */
fun slotTrees(library: ArchetypeLibrary, archetype: ArchLibArchetype, isFlat: Boolean,
              showPath: (ArchLibArchetype, String) -> String = { _, path -> path }): SlotTrees {
    val shown = if (isFlat) archetype.flatArchetype else archetype.differentialArchetype
    val slotTypes = shown?.slotIndex?.associate { it -> it.path to it.rmTypeName } ?: emptyMap()
    val fillersIndex = if (isFlat) archetype.flatSlotFillersIndex else archetype.slotFillersIndex

    val fillers = StaticTreeSource()
    fillersIndex.toSortedMap().forEach { (path, ids) ->
        val slotId = "slot:$path"
        val fillerItems = ids.sorted().filter { it -> library.hasArchetypeWithId(it) }.map { it ->
            archetypeItem("$slotId/$it", library.archetypeWithId(it))
        }
        fillers.add(TreeItem(slotId, "${showPath(archetype, path)} (${fillerItems.size})", slotTypes[path] ?: "", fillerItems.isNotEmpty(),
            SlotNode(path, slotTypes[path] ?: "")), fillerItems)
    }

    val owners = StaticTreeSource()
    val id = archetype.id.physicalId
    archetype.slotOwnersIndex.sorted().filter { it -> library.hasArchetypeWithId(it) }.forEach { ownerId ->
        val owner = library.archetypeWithId(ownerId)
        val ownerSlots = runCatching { owner.slotFillersIndex }.getOrDefault(emptyMap())
            .filterValues { it -> id in it }.keys.sorted()
        val ownerItemId = "owner:$ownerId"
        val slotItems = ownerSlots.map { it -> TreeItem("$ownerItemId/$it", showPath(owner, it), "slot", false, SlotNode(it, "")) }
        owners.add(archetypeItem(ownerItemId, owner, slotItems.isNotEmpty()), slotItems)
    }
    return SlotTrees(fillers, owners)
}

private fun archetypeItem(id: String, archetype: ArchLibArchetype, hasChildren: Boolean = false): TreeItem =
    TreeItem(id, archetype.id.physicalId, archetype.artefactType, hasChildren, archetype)

/**
 * Work out the slot fillers of all the archetypes of [library] validated far enough, so that the
 * archetypes that can fill the slots of others know them ([ArchLibArchetype.slotOwnersIndex]).
 */
fun indexSlotOwners(library: ArchetypeLibrary) {
    library.doAllArchetypes { it ->
        if (it.compilationState.atLeast(CompilationState.VALIDATED_PHASE_1))
            runCatching { it.slotFillersIndex }
    }
}

/** A tree made up front: its roots, each added with its children (which have none). */
private class StaticTreeSource : TreeSource {

    private val roots: MutableList<TreeItem> = mutableListOf()

    private val children: MutableMap<String, List<TreeItem>> = mutableMapOf()

    fun add(root: TreeItem, rootChildren: List<TreeItem>) {
        roots.add(root)
        children[root.id] = rootChildren
    }

    override fun roots(): List<TreeItem> = roots

    override fun children(item: TreeItem): List<TreeItem> = children[item.id] ?: emptyList()
}

private const val SLOT_ICON: String = "slot_fillers"
