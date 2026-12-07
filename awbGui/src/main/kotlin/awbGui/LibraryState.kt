package org.splashform.awbGui

import org.splashform.terminologyUi.KnowledgeKind
import org.splashform.terminologyUi.KnowledgeResource
import org.splashform.terminologyUi.KnowledgeState
import org.splashform.terminologyUi.knowledgeTab
import org.splashform.terminologyUi.knowledgeTabId
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.splashform.adl2Common.ArchetypeEnv
import org.splashform.archetypeLibrary.ArchLibArchetype
import org.splashform.archetypeLibrary.ArchetypeLibrary
import org.splashform.archetypeLibrary.ArchetypeLibraryInterface
import org.splashform.grammarUtils.Logger
import org.splashform.workbenchUi.CodeFindHolder
import org.splashform.workbenchUi.ConsoleLog
import org.splashform.workbenchUi.TreeItem
import org.splashform.workbenchUi.TreeSource
import org.splashform.workbenchUi.TreeState
import org.splashform.workbenchUi.consoleLogger

/** The trees of a library that can be shown: of the archetypes by RM class, or by file. */
enum class LibraryTreeMode(val title: String) {
    SEMANTIC("By RM class"),
    FILES("By file")
}

/** The progress of a compile of a library: [done] archetypes attempted of [total]. */
data class CompileProgress(val done: Int, val total: Int)

/**
 * The state of a window of the [AwbApp]: the archetype library shown ([libraryName], of the
 * config), its tree ([treeState], in [treeMode]), the archetype selected, the compile of the
 * library in the background ([compileProgress]), and the [console], to which the messages of the
 * library go (see [ArchetypeLibraryInterface.logger]).
 */
class LibraryState(app: AwbApp) {

    val app: AwbApp = app

    val console: ConsoleLog = ConsoleLog()

    /** Where the messages of the library go: the [console] only. */
    private val libraryLogger: Logger = consoleLogger(console)

    var isConsoleExpanded: Boolean by mutableStateOf(true)

    /** True if the console is pinned under the panes, false if it lies over them when expanded. */
    var isConsolePinned: Boolean by mutableStateOf(true)

    /** Name of the library shown (of the config); null if none. */
    var libraryName: String? by mutableStateOf(null)
        private set

    /** True once a library was opened (or tried to be). */
    var hasOpened: Boolean by mutableStateOf(false)
        private set

    var libraryInterface: ArchetypeLibraryInterface? by mutableStateOf(null)
        private set

    var library: ArchetypeLibrary? by mutableStateOf(null)
        private set

    var isLoading: Boolean by mutableStateOf(false)
        private set

    /** The message of the status bar. */
    var status: String by mutableStateOf("")

    /** Why the library chosen to be added to the config could not be (see [AwbApp.addLibrary]), shown until dismissed; null if none. */
    var libraryAdditionError: String? by mutableStateOf(null)

    /** True while the About dialog is shown. */
    var isAboutShown: Boolean by mutableStateOf(false)

    // ---- Tree ----

    var treeMode: LibraryTreeMode by mutableStateOf(LibraryTreeMode.SEMANTIC)
        private set

    /** The kind of the artefacts of the tree shown (its tab). */
    var treeKind: LibraryArtefactKind by mutableStateOf(LibraryArtefactKind.ARCHETYPES)
        private set

    /** The knowledge resources shown in the left panel instead of the tree of the library; null for the library. */
    var knowledgeKind: KnowledgeKind? by mutableStateOf(null)

    /** The knowledge resources (terminologies and units) of the window, opened among the tabs of the archetypes. */
    val knowledge: KnowledgeState = KnowledgeState { it -> openKnowledge(it) }

    /** Select the tab of [resource], opening one if there is none, among those of the archetypes; its texts in the [language]. */
    private fun openKnowledge(resource: KnowledgeResource) {
        val tabs = archetypeTabs.tabs
        val id = knowledgeTabId(resource)
        when {
            tabs.tabs.any { it -> it.id == id } -> tabs.select(id)
            else -> tabs.open(knowledgeTab(knowledge, resource) { language })
        }
    }

    /** The state of the tree of each [LibraryTreeMode] and [LibraryArtefactKind] shown so far, kept when switching. */
    private val treeStates: MutableMap<Pair<LibraryTreeMode, LibraryArtefactKind>, TreeState> = mutableMapOf()

    var treeState: TreeState? by mutableStateOf(null)
        private set

    /** The search of the nodes of the tree shown; null if none. */
    var treeSearch: LibraryTreeSearch? by mutableStateOf(null)
        private set

    /** Id of the node selected in the tree; null if none. */
    var selectedId: String? by mutableStateOf(null)
        private set

    /** The tools of the library, each in a window of its own. */
    val exportTool: LibraryToolState = LibraryToolState(this, LibraryTool.EXPORT)

    val reportsTool: LibraryToolState = LibraryToolState(this, LibraryTool.REPORTS)

    val knowledgeGraphTool: LibraryToolState = LibraryToolState(this, LibraryTool.KNOWLEDGE_GRAPH)

    /** The conversion of the ADL 1.4 sources of the library, if it has any. */
    val adl14Tool: Adl14ToolState = Adl14ToolState(this)

    /** The TODOs and FIXMEs of the comments of the sources of the library. */
    val todoTool: TodoToolState = TodoToolState(this)

    /** The ADL 1.4 codes of the artefact selected. */
    val adl14CodesTool: Adl14CodesToolState = Adl14CodesToolState(this)

    /** The line of the definition of an artefact to go to, once its Definition source is shown; null if none. */
    var definitionGoTo: SourceGoTo? by mutableStateOf(null)

    /** The tabs of the archetypes open (one per archetype). */
    val archetypeTabs: ArchetypeTabs = ArchetypeTabs(this)

    /** The archetype shown (of the tab selected); null if none. */
    val selected: ArchLibArchetype?
        get() = archetypeTabs.selected

    /**
     * The language in which to show archetypes, if they have it (else in their original
     * language); null for the original language of each.
     */
    var language: String? by mutableStateOf(null)

    /** True to show the flat form of archetypes (inheritance-flattened), false for the differential form. */
    var isFlatView: Boolean by mutableStateOf(true)

    // ---- Compile ----

    /** The progress of the compile of the library under way; null if none. */
    var compileProgress: CompileProgress? by mutableStateOf(null)
        private set

    /**
     * Incremented whenever archetypes have been compiled (e.g. while the library is compiled in
     * the background), so that what shows their state is shown afresh.
     */
    var compileRevision: Int by mutableIntStateOf(0)
        private set

    /**
     * Incremented whenever the slot fillers of all the archetypes have been worked out (after a
     * compile of the library; see [indexSlotOwners]), so that the archetypes able to fill the
     * slots of others are shown afresh.
     */
    var slotRevision: Int by mutableIntStateOf(0)
        private set

    /** The compile under way; null if none. */
    private var compileRun: CompileRun? = null

    // ---- Library ----

    /**
     * Open the library [name] of the config (adding it to the libraries of the [ArchetypeEnv] if
     * not there already), once the reference models are loaded; then compile it in the background.
     */
    suspend fun openLibrary(name: String) {
        val path = app.config.libraries[name]
        hasOpened = true
        if (path == null) {
            Logger.warn { "No archetype library $name in the config file ${app.config.file.path}" }
            return
        }
        cancelCompile()
        libraryName = name
        isLoading = true
        status = if (app.referenceModelsLoaded) "Opening $name..." else "Loading the reference models..."
        app.awaitReferenceModels()
        status = "Opening $name..."
        val opened = try {
            app.useCompiler {
                withContext(Dispatchers.IO) {
                    runCatching { openedLibrary(path) }
                }
            }
        } finally {
            isLoading = false
        }
        opened.fold(
            onSuccess = { it ->
                when (it) {
                    null -> {
                        status = "Not an archetype library: $path"
                        libraryLogger.error { "$path is not an archetype library (with a ${ArchetypeLibraryInterface.DEFINITION_FILE_NAME} file), or one of the same key is open" }
                        isConsoleExpanded = true
                    }
                    else -> {
                        libraryInterface = it
                        library = it.library
                        selectedId = null
                        archetypeTabs.closeAll()
                        treeStates.clear()
                        showTree(treeMode)
                        status = libraryStatus()
                        app.config.currentLibrary = name
                        compileLibrary(fromScratch = false)
                    }
                }
            },
            onFailure = { it ->
                status = "Cannot open $name: ${it.message}"
                Logger.error { "Cannot open the archetype library $name ($path): $it" }
                isConsoleExpanded = true
            }
        )
    }

    /**
     * The library at [path] (its legacy files shredded, if new), its messages going to the
     * [console], and its in-memory library built; null if it is not a library that can be opened.
     */
    private fun openedLibrary(path: String): ArchetypeLibraryInterface? {
        val libraries = ArchetypeEnv.libraries
        val libraryInterface = when {
            libraries.hasPath(path) -> libraries.itemAtPath(path)
            libraries.validCandidateLibrary(path) -> {
                libraries.extend(path, libraryLogger)
                libraries.itemAtPath(path)
            }
            else -> null
        }
        libraryInterface?.logger = libraryLogger
        libraryInterface?.library
        return libraryInterface
    }

    private fun libraryStatus(): String {
        val library = library ?: return ""
        return "${libraryName}: ${library.archetypeCount} archetypes, ${library.templateCount} templates - ${libraryInterface?.rootPath}"
    }

    // ---- Compile ----

    /**
     * Compile the library in the background (all of it from scratch if [fromScratch], else the
     * archetypes not compiled already), showing its progress.
     */
    fun compileLibrary(fromScratch: Boolean) {
        val libraryInterface = libraryInterface ?: return
        val total = library?.archetypeCount ?: return
        cancelCompile()
        val run = CompileRun()
        compileRun = run
        val attempted = ConcurrentHashMap.newKeySet<String>()
        compileProgress = CompileProgress(0, total)
        app.scope.launch {
            val progress = launch {
                while (isActive) {
                    delay(PROGRESS_INTERVAL_MS)
                    compileProgress = CompileProgress(attempted.size, total)
                    compileRevision++
                }
            }
            try {
                app.useCompiler {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            libraryInterface.compile(fromScratch, isCancelled = { run.isCancelled }) { it -> attempted.add(it.qualifiedName) }
                            indexSlotOwners(libraryInterface.library)
                        }.onFailure { it -> Logger.error { "Compile of ${libraryName} failed: $it" } }
                    }
                }
            } finally {
                progress.cancel()
                compileRevision++
                slotRevision++
                // unless another compile has started meanwhile
                if (compileRun === run || compileRun == null) {
                    compileProgress = null
                    status = libraryStatus() + if (run.isCancelled) " (compile stopped)" else ""
                }
            }
        }
    }

    /** Stop the compile of the library under way, if any. */
    fun cancelCompile() {
        compileRun?.isCancelled = true
        compileRun = null
    }

    /** Stop what this window is doing, as it closes. */
    fun close() {
        cancelCompile()
    }

    // ---- Tree ----

    /** Show the tree of the artefacts of [kind] of the library in [mode], keeping the node selected if it is in it. */
    fun showTree(mode: LibraryTreeMode, kind: LibraryArtefactKind = treeKind) {
        val library = library ?: return
        treeMode = mode
        treeKind = kind
        val source = LibraryTreeSource(library, mode, kind)
        val state = treeStates.getOrPut(Pair(mode, kind)) {
            TreeState(source).also { it ->
                when (mode) {
                    LibraryTreeMode.SEMANTIC -> expandClassHierarchy(it, source)
                    LibraryTreeMode.FILES -> it.expandLevel()
                }
            }
        }
        treeState = state
        treeSearch = LibraryTreeSearch(source)
        selectedId?.let { id -> state.findPath { it -> it.id == id }?.let { it -> state.reveal(it) } }
    }

    /**
     * Expand the nodes of the tree of [source] (by RM class) down to the classes, so that the
     * hierarchy of the classes is shown but not the archetypes: each node that is not an archetype
     * is expanded, unless it is a leaf class (one with only archetypes under it).
     */
    private fun expandClassHierarchy(state: TreeState, source: TreeSource) {
        fun visit(item: TreeItem) {
            if (item.hasChildren && item.payload !is ArchLibArchetype) {
                val inner = source.children(item).filter { it -> it.payload !is ArchLibArchetype }
                if (inner.isNotEmpty()) {
                    state.expand(item)
                    inner.forEach { it -> visit(it) }
                }
            }
        }
        source.roots().forEach { it -> visit(it) }
    }

    /** Show the trees of the library in the other [LibraryTreeMode]. */
    fun toggleTreeMode() {
        showTree(if (treeMode == LibraryTreeMode.SEMANTIC) LibraryTreeMode.FILES else LibraryTreeMode.SEMANTIC)
    }

    /** Select the last node of [path] (from a root) of the tree shown, expanding the nodes above it, and scroll to it. */
    fun reveal(path: List<TreeItem>) {
        val item = path.lastOrNull() ?: return
        treeState?.reveal(path)
        select(item)
    }

    /**
     * Select [archetype] in the tree shown, of its kind (switching to it if need be), expanding the
     * nodes above it, and scroll to it; false if it is not in it.
     */
    fun showArchetype(archetype: ArchLibArchetype): Boolean {
        LibraryArtefactKind.of(archetype).takeIf { it -> it != treeKind }?.let { it -> showTree(treeMode, it) }
        val id = LibraryTreeSource.archetypeId(archetype)
        val path = treeState?.findPath { it -> it.id == id } ?: return false
        reveal(path)
        return true
    }

    private var codeDisplayCache: CodeDisplay? = null

    /**
     * How codes are shown in this window: in the coding chosen ([AwbConfig.isAdl14IdCoding], the
     * same in all the windows), for the library shown.
     */
    val codeDisplay: CodeDisplay
        get() {
            val current = library
            val isAdl14 = app.config.isAdl14IdCoding
            codeDisplayCache?.takeIf { it -> it.library === current && it.isAdl14 == isAdl14 }?.let { it -> return it }
            return CodeDisplay(current, isAdl14).also { it -> codeDisplayCache = it }
        }

    /**
     * The find bars of the text tabs (Source, Flat, OPT...), by archetype and tab ([findHolder]),
     * kept while the tab is not shown, until the user closes them.
     */
    private val findHolders: MutableMap<String, CodeFindHolder> = mutableMapOf()

    /** Where the find bar of the text tab [tab] (e.g. `SOURCE`, `FLAT/ADL2`) of [archetype] is kept. */
    fun findHolder(archetype: ArchLibArchetype, tab: String): CodeFindHolder =
        findHolders.getOrPut("${archetype.id.physicalId}/$tab") { CodeFindHolder() }

    fun select(item: TreeItem) {
        selectedId = item.id
        (item.payload as? ArchLibArchetype)?.let { it -> archetypeTabs.open(it) }
    }

    /** A compile of the library, which can be stopped ([isCancelled]). */
    private class CompileRun {
        @Volatile
        var isCancelled: Boolean = false
    }

    companion object {
        private const val PROGRESS_INTERVAL_MS: Long = 200
    }
}
