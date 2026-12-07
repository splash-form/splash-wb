package org.splashform.awbGui

import org.splashform.terminologyUi.KnowledgeResource
import org.splashform.terminologyUi.KnowledgeState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.splashform.archetypeLibrary.ArchLibArchetype
import org.splashform.archetypeLibrary.ArchLibTemplate
import org.splashform.archetypeLibrary.ArchLibTemplateOverlay
import org.splashform.bmmModel.modelAccess.AmmProfile
import org.splashform.workbenchUi.IconImage
import org.splashform.workbenchUi.SvgIcons
import org.splashform.workbenchUi.Tab
import org.splashform.workbenchUi.TabbedPane
import org.splashform.workbenchUi.TabsState

/** The tabs of the page of an archetype, with the names of their icons (in `icons/tabs`), if any. */
enum class ArchetypeTab(val title: String, val iconName: String?) {
    DESCRIPTION("Description", "description"),
    TERMINOLOGY("Terminology", "terminology"),
    DEFINITION("Definition", "definition"),
    INTERFACE("Interface", "interface"),
    SLOTS("Slots", "slots"),
    SOURCE("Source", "source"),
    FLAT("Flat", "flat"),
    OPT("OPT", "opt"),
    ANNOTATIONS("Annotations", "annotations"),
    VALIDITY("Validity", "validity"),

    /** Only for an artefact converted from an original source (see [artefactConversion]). */
    CONVERSION("Conversion", "conversion")
}

private val tabIcons: SvgIcons = SvgIcons("icons/tabs")

/** The icon of [tab], if any; in its error or warning variant if [severity] is one (`validity-error`). */
@Composable
private fun tabIcon(tab: ArchetypeTab, severity: Severity): Painter? {
    val name = tab.iconName ?: return null
    return when (severity) {
        Severity.ERROR -> tabIcons.painter("$name-error")
        Severity.WARNING -> tabIcons.painter("$name-warning")
        Severity.NONE -> null
    } ?: tabIcons.painter(name)
}

/** An archetype open in a tab of a window: [archetype], and the state of its [pages] (its [ArchetypeTab]s). */
data class ArchetypeTabPayload(val archetype: ArchLibArchetype, val pages: TabsState)

/**
 * The tabs of the archetypes (and templates) open in the window of [state], one per archetype,
 * each holding the pages of its archetype ([ArchetypeTab]s). A new tab shows the page shown in the
 * tab selected before. The choices of how archetypes are shown in their pages (e.g. the form of
 * the definition) are those of the window, the same in all the tabs.
 */
class ArchetypeTabs(state: LibraryState) {

    val state: LibraryState = state

    val tabs: TabsState = TabsState()

    private val terminologyTabs: TabsState = subTabs(TerminologyTab.entries.map { it -> it.name to it.title })

    private val flatTabs: TabsState = subTabs(SerialisationFormat.entries.map { it -> it.name to it.title })

    /** The sub-tabs of the OPT: its tree first, then its serialisations, then its SPLASH web template. */
    private val optTabs: TabsState = subTabs(listOf(OPT_TREE_TAB to DefinitionTab.TREE.title) + SerialisationFormat.entries.map { it -> it.name to it.title } +
        listOf(OPT_SWT_FLAT_TAB to "SWT flat", OPT_SWT_STRUCTURED_TAB to "SWT structured"))

    private val interfaceView: InterfaceViewState = InterfaceViewState()

    private val definitionView: DefinitionViewState = DefinitionViewState()

    private val definitionTabs: TabsState = subTabs(DefinitionTab.entries.map { it -> it.name to it.title })

    /** The archetype of the tab selected; null if none. */
    val selected: ArchLibArchetype?
        get() = (tabs.selected?.payload as? ArchetypeTabPayload)?.archetype

    /** Select the tab of [archetype], opening one if there is none. */
    fun open(archetype: ArchLibArchetype) {
        val id = archetype.qualifiedName
        when {
            tabs.tabs.any { it -> it.id == id } -> tabs.select(id)
            else -> {
                val page = (tabs.selected?.payload as? ArchetypeTabPayload)?.pages?.selectedId ?: ArchetypeTab.DESCRIPTION.name
                val payload = ArchetypeTabPayload(archetype, pages(archetype, page))
                tabs.open(
                    Tab(
                        id,
                        tabTitle(archetype),
                        payload,
                        icon = {
                            // shown afresh as the library is compiled
                            state.compileRevision
                            AwbIcons.painter(archetype)
                        },
                        tooltip = archetype.id.physicalId
                    ) { ArchetypePage(state, payload) }
                )
            }
        }
    }

    fun closeAll() {
        tabs.closeAll()
    }

    /**
     * Select the tab of [archetype] (opening one if there is none) at its page [tab], and, for
     * the Definition, its sub-page [definitionTab]; and for the Terminology, its definitions.
     */
    fun show(archetype: ArchLibArchetype, tab: ArchetypeTab, definitionTab: DefinitionTab? = null) {
        open(archetype)
        (tabs.selected?.payload as? ArchetypeTabPayload)?.pages?.select(tab.name)
        definitionTab?.let { it -> definitionTabs.select(it.name) }
        if (tab == ArchetypeTab.TERMINOLOGY)
            terminologyTabs.select(TerminologyTab.DEFINITIONS.name)
    }

    /** The pages of [archetype], with [selected] (the id of an [ArchetypeTab]) selected. */
    private fun pages(archetype: ArchLibArchetype, selected: String): TabsState {
        // the icon of each tab, if any; of the Validity and Conversion tabs, red or yellow if their
        // messages have errors or warnings
        fun icon(tab: ArchetypeTab): (@Composable () -> Painter?)? =
            when (tab) {
                ArchetypeTab.VALIDITY -> { -> state.compileRevision.let { _ -> tabIcon(tab, validitySeverity(archetype)) } }
                ArchetypeTab.CONVERSION -> { -> tabIcon(tab, conversionSeverity(archetype)) }
                else -> tab.iconName?.let { _ -> { -> tabIcon(tab, Severity.NONE) } }
            }
        fun page(tab: ArchetypeTab, content: @Composable () -> Unit): Tab = Tab(tab.name, tab.title, icon = icon(tab)) { content() }
        return TabsState().also { pages ->
            val isConverted = artefactConversion(archetype) != null
            // the Conversion tab only for an artefact converted; the OPT tab only for a template
            ArchetypeTab.entries.filter { it ->
                (it != ArchetypeTab.CONVERSION || isConverted) && (it != ArchetypeTab.OPT || archetype is ArchLibTemplate)
            }.forEach { tab ->
                pages.open(page(tab) {
                    when (tab) {
                        ArchetypeTab.DESCRIPTION -> DescriptionView(state, archetype)
                        ArchetypeTab.TERMINOLOGY -> TerminologyView(state, archetype, terminologyTabs)
                        ArchetypeTab.DEFINITION -> SubTabbedPane(definitionTabs) { it ->
                            when (it) {
                                DefinitionTab.SOURCE.name -> DefinitionSourceView(state, archetype)
                                else -> DefinitionView(state, archetype, definitionView)
                            }
                        }
                        ArchetypeTab.INTERFACE -> InterfaceView(state, archetype, interfaceView)
                        ArchetypeTab.SLOTS -> SlotsView(state, archetype, state.slotRevision)
                        ArchetypeTab.SOURCE -> SourceView(state, archetype)
                        ArchetypeTab.FLAT -> FlatView(state, archetype, flatTabs)
                        ArchetypeTab.OPT -> OptView(state, archetype, optTabs, definitionView)
                        ArchetypeTab.ANNOTATIONS -> AnnotationsView(state, archetype)
                        ArchetypeTab.VALIDITY -> ValidityView(archetype, state.compileRevision)
                        ArchetypeTab.CONVERSION -> ConversionView(archetype)
                    }
                })
            }
            // the page selected before, if this artefact has it (e.g. not OPT, of a template, for an archetype)
            pages.select(if (pages.tabs.any { it -> it.id == selected }) selected else pages.tabs.first().id)
        }
    }

    companion object {
        /**
         * The title of the tab of [archetype]: the short name of its RM class (from the AMM
         * profile of its RM, else the start of the class name; see [AmmProfile.rmShortName]) and
         * the start of its concept, e.g. OBS-blood_pressu (its full id is the tooltip of the tab).
         */
        fun tabTitle(archetype: ArchLibArchetype): String {
            val rmClass = archetype.id.rmClass
            val profile = runCatching { archetype.refModel.ammProfile }.getOrNull()
            val shortName = profile?.rmShortName(rmClass) ?: AmmProfile.defaultRmShortName(rmClass)
            return "$shortName$TITLE_DELIMITER${archetype.id.conceptId.take(TITLE_CONCEPT_LENGTH)}"
        }

        private const val TITLE_DELIMITER: String = "-"
        private const val TITLE_CONCEPT_LENGTH: Int = 12
    }
}

/** The tabs of the archetypes open in the window of [state] (see [ArchetypeTabs]); selecting one selects its archetype in the tree. */
@Composable
fun ArchetypeTabsPane(state: LibraryState, modifier: Modifier = Modifier) {
    TabbedPane(
        state.archetypeTabs.tabs,
        modifier,
        closable = true,
        onTabClick = { it -> (it.payload as? ArchetypeTabPayload)?.let { payload -> state.showArchetype(payload.archetype) } },
        placeholder = { CentredText(if (state.library == null) "" else "Click an archetype to show it") }
    )
}

/**
 * The page of an archetype in its tab ([payload]): its icon, id (with, for an overlay, a button
 * to show its template) and compile state, over its pages ([ArchetypeTab]s).
 */
@Composable
private fun ArchetypePage(state: LibraryState, payload: ArchetypeTabPayload) {
    val archetype = payload.archetype
    Column(Modifier.fillMaxSize()) {
        // shown afresh as the library is compiled
        val revision = state.compileRevision
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AwbIcons.painter(archetype)?.let { it -> IconImage(it) }
            Text(archetype.id.physicalId, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            // an overlay: to its template (selected in the library tree, if there, and its tab opened)
            (archetype as? ArchLibTemplateOverlay)?.let { overlay ->
                OutlinedButton(
                    onClick = { if (!state.showArchetype(overlay.template)) state.archetypeTabs.open(overlay.template) },
                    modifier = Modifier.height(26.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                ) { Text("Show template", style = MaterialTheme.typography.labelMedium) }
            }
            Spacer(Modifier.weight(1f))
            Text(
                compileSummary(archetype, revision),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        TabbedPane(payload.pages, Modifier.fillMaxSize(), closable = false)
    }
}

/**
 * The state of sub-tabs, with ids and titles [idsAndTitles], whose pages are drawn by the page of
 * the tab holding them (see [SubTabbedPane]); the first selected.
 */
fun subTabs(idsAndTitles: List<Pair<String, String>>): TabsState =
    TabsState().also { tabs ->
        idsAndTitles.forEach { (id, title) -> tabs.open(Tab(id, title) {}) }
        idsAndTitles.firstOrNull()?.let { (id, _) -> tabs.select(id) }
    }

/** The strip of sub-tabs [tabs], over the [page] of the one selected (by its id). */
@Composable
fun SubTabbedPane(tabs: TabsState, page: @Composable (String) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            tabs.tabs.forEach { tab ->
                ToggleChip(tab.title, tab.id == tabs.selectedId) { tabs.select(tab.id) }
            }
        }
        HorizontalDivider()
        tabs.selectedId?.let { it -> Box(Modifier.fillMaxSize()) { page(it) } }
    }
}

/** A small button showing [text], highlighted if [isSelected]. */
@Composable
fun ToggleChip(text: String, isSelected: Boolean, onClick: () -> Unit) {
    Text(
        text,
        Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelMedium
    )
}

/**
 * The tool bar over the archetypes of the window of [state]: [search] (of the tree of the
 * library) at the left; the form (differential or flat) and language to show the archetypes in at
 * the right.
 */
@Composable
fun ArchetypesToolBar(state: LibraryState, search: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        search()
        Spacer(Modifier.weight(1f))
        ToggleChip("Differential", !state.isFlatView) { state.isFlatView = false }
        ToggleChip("Flat", state.isFlatView) { state.isFlatView = true }
        // the coding in which codes are shown, in all the windows (saved in the config)
        val isAdl14 = state.app.config.isAdl14IdCoding
        TextButton(onClick = { state.app.setAdl14IdCoding(!isAdl14) }) {
            Text("Id-coding: ${if (isAdl14) "ADL1.4" else "ADL2"}", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium)
        }
        LanguageSelector(state, state.selected)
    }
}

/** The choice of the language to show archetypes in, among those of [archetype] (that shown); none if null. */
@Composable
private fun LanguageSelector(state: LibraryState, archetype: ArchLibArchetype?) {
    // a knowledge resource shown (e.g. a terminology): the languages of the terminologies
    val isKnowledge = archetype == null && state.archetypeTabs.tabs.selected?.payload is KnowledgeResource
    val languages = when {
        isKnowledge -> state.knowledge.languages
        else -> archetype?.differentialArchetype?.languagesAvailable?.sorted() ?: emptyList()
    }
    var isExpanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { isExpanded = true }, enabled = languages.isNotEmpty()) {
            val shown = archetype?.let { it -> shownLanguage(state, it) } ?: state.language ?: (if (isKnowledge) KnowledgeState.DEFAULT_LANGUAGE else "-")
            Text("Language: $shown ▾", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium)
        }
        DropdownMenu(expanded = isExpanded, onDismissRequest = { isExpanded = false }) {
            languages.forEach { language ->
                DropdownMenuItem(text = { Text(language) }, onClick = {
                    state.language = language
                    isExpanded = false
                })
            }
        }
    }
}

/**
 * The language to show [archetype] in: that chosen in [state] if it has it, else its original
 * language; null if it is not parsed.
 */
fun shownLanguage(state: LibraryState, archetype: ArchLibArchetype): String? {
    val differential = archetype.differentialArchetype ?: return null
    return state.language?.takeIf { it -> it in differential.languagesAvailable } ?: differential.originalLanguage
}

/** The compile state of [archetype], with its numbers of errors and warnings, as of [revision]. */
@Suppress("UNUSED_PARAMETER")
private fun compileSummary(archetype: ArchLibArchetype, revision: Int): String {
    val state = archetype.compilationState
    val errors = archetype.errors
    return when {
        !archetype.compileAttempted -> state.displayName
        else -> "${state.displayName} - ${errors.errorCount} errors, ${errors.warningCount} warnings"
    }
}

/** [text] in the middle of the space given. */
@Composable
fun CentredText(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
