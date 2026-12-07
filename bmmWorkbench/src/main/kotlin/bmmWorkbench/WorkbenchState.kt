package org.splashform.bmmWorkbench

import org.splashform.bmmModel.definitions.BmmSyntaxDefinitions
import org.splashform.terminologyUi.KnowledgeKind
import org.splashform.terminologyUi.KnowledgeResource
import org.splashform.terminologyUi.KnowledgeState
import org.splashform.terminologyUi.knowledgeTab
import org.splashform.terminologyUi.knowledgeResourceOfTab
import org.splashform.terminologyUi.knowledgeTabId
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.ContextMenuItem
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.splashform.bmmCompiler.BmmEnv
import org.splashform.bmmRepository.BmmRepository
import org.splashform.bmmModel.metaModel.metaClass.BmmClass
import org.splashform.bmmModel.metaModel.model.BmmModel
import org.splashform.bmmModel.metaModel.model.BmmPackage
import org.splashform.bmmModel.metaModel.model.BmmPackageContainer
import org.splashform.bmmUi.BmmIcons
import org.splashform.grammarUtils.Logger
import org.splashform.workbenchUi.CodeEditorPosition
import org.splashform.workbenchUi.ConsoleLog
import org.splashform.workbenchUi.consoleLogger
import org.splashform.workbenchUi.teeLoggerTo
import org.splashform.workbenchUi.IconBadge
import org.splashform.workbenchUi.Tab
import org.splashform.workbenchUi.TabsState
import org.splashform.workbenchUi.TodoRow
import org.splashform.workbenchUi.TreeDragAndDrop
import org.splashform.workbenchUi.TreeItem
import org.splashform.workbenchUi.TreeState

/**
 * UI state of a window of the BMM workbench [app]: the BMM repository shown (one not shown by
 * another window), the tree of its models, the node selected, the tabs open, a status message,
 * and the [console] of the window. A repository is compiled only once shown (see
 * [loadRepository]); what was shown of each one compiled here is kept, to be shown again as it
 * was when it is chosen again. It carries out the [ClassActions] on the class names shown in any
 * view, and the [SourceActions] on the sources edited. Work that outlives the views starting it
 * (e.g. saving a file, then reloading) is done in [scope], that of the application. The
 * repositories that can be loaded, and the one loaded last, are kept in [config].
 */
class WorkbenchState(app: WorkbenchApp) : ClassActions, SourceActions {

    val app: WorkbenchApp = app

    /**
     * Output of the window: the compiler messages of the repositories compiled here, and the
     * process-wide log (see [teeLoggerTo]).
     */
    val console: ConsoleLog = ConsoleLog()

    /** Where the compiler messages of the repositories compiled here go: the [console] only. */
    private val compilerLogger: Logger = consoleLogger(console)

    val config: WorkbenchConfig
        get() = app.config

    var isConsoleExpanded: Boolean by mutableStateOf(false)

    /** The BMM repository shown, if any. */
    var repository: BmmRepository? by mutableStateOf(null)
        private set

    /** Root directory of the [bmmRepository] shown, if any. */
    val repositoryPath: String?
        get() = repository?.absSrcRepoDir?.path

    /** Tag of the reference model of the [config] shown, if any. */
    val referenceModelTag: String?
        get() = repositoryPath?.let { it -> config.tagOf(it) }

    /** State of the tree of the models loaded (a [BmmTreeSource]); null if none. */
    var treeState: TreeState? by mutableStateOf(null)
        private set

    var selectedItem: TreeItem? by mutableStateOf(null)

    /** All the classes of the models loaded, sorted by name. */
    var classes: List<BmmClass> by mutableStateOf(emptyList())
        private set

    /**
     * The badges of the icons of the classes with errors or warnings in the last compilation,
     * by class path (see [classBadges]).
     */
    var classBadges: Map<String, IconBadge> by mutableStateOf(emptyMap())
        private set

    /**
     * The badges of the icons of the models and packages containing classes with badges, the
     * worst of theirs (see [containerBadges]).
     */
    var containerBadges: Map<BmmPackageContainer, IconBadge> by mutableStateOf(emptyMap())
        private set

    /** True while a repository is loaded in this window (waiting for the compiler, or compiling). */
    var isLoading: Boolean by mutableStateOf(false)
        private set

    /** True while loading, or while the BMM compiler is in use by another window or a publishing job. */
    val isBusy: Boolean
        get() = isLoading || app.isBusy

    var status: String by mutableStateOf("No BMM repository loaded")
        private set

    /** The status after the last load, shown again once a passing message is no longer relevant. */
    private var loadStatus: String = status

    val tabs: TabsState = TabsState()

    /** The tab of the left panel shown: the models, or the knowledge resources of a [KnowledgeKind]. */
    var leftTab: LeftPanelTab by mutableStateOf(LeftPanelTab.MODELS)

    /** The knowledge resources (terminologies and units) of the window, opened in its [tabs]. */
    val knowledge: KnowledgeState = KnowledgeState { it -> openKnowledge(it) }

    /** The language of the texts shown (e.g. of the terminologies), kept in the config; null for the default. */
    val language: String?
        get() = app.config.language

    /** Show texts in [language] (null for the default), saved in the config. */
    fun setLanguage(language: String?) {
        app.reloadConfigIfChanged()
        app.config.language = language
        app.saveConfig()
    }

    /** The languages of the terminologies, in order. */
    val knowledgeLanguages: List<String>
        get() = knowledge.languages

    /** A value constraint (`issuer.id`) of a resource of the terminologies: the Terminology tab of the left panel, with that resource selected. */
    override fun valueConstraintAction(spec: String): (() -> Unit)? {
        val delimiter = spec.lastIndexOf(BmmSyntaxDefinitions.PACKAGE_NAME_DELIMITER)
        if (delimiter <= 0) return null
        val resource = knowledge.resourceOf(spec.substring(0, delimiter), spec.substring(delimiter + 1)) ?: return null
        return { ->
            leftTab = LeftPanelTab.TERMINOLOGY
            knowledge.reveal(resource)
        }
    }

    /** Select the tab of [resource], opening one if there is none. */
    private fun openKnowledge(resource: KnowledgeResource) {
        val id = knowledgeTabId(resource)
        when {
            tabs.tabs.any { it -> it.id == id } -> tabs.select(id)
            else -> tabs.open(knowledgeTab(knowledge, resource) { language })
        }
    }

    /** The edited texts of source files not yet saved, by path. */
    private val unsavedSources: MutableMap<String, String> = mutableStateMapOf()

    /** Where the editor of each source file saved was, by path. */
    private val savedPositions: MutableMap<String, CodeEditorPosition> = mutableMapOf()

    /** A question to the user, to be answered before going on; null if none. */
    var confirmation: Confirmation? by mutableStateOf(null)
        private set

    private val scope: CoroutineScope
        get() = app.scope

    /** What is shown of each repository compiled, the [bmmRepository] shown included. */
    private val loadedRepositories: MutableMap<BmmRepository, LoadedRepository> = mutableMapOf()

    // ---- Repository ----

    /** Show the repository of the reference model [tag] of the [config] (see [loadRepository]). */
    suspend fun loadReferenceModel(tag: String) {
        config.referenceModels[tag]?.let { it -> loadRepository(it) }
    }

    /**
     * Show the BMM repository at [path], which becomes the current reference model of the
     * [config] (added to it if new). If it was compiled before, it is shown as it was left
     * (tabs, selection, and the results of that compilation); else it is compiled first (off
     * the UI thread, once the compiler is free). Edits of sources not saved are dropped. Nothing
     * is done while [isLoading], or if it is the [bmmRepository] shown already; if another window
     * shows it, that window is brought to the front instead.
     */
    suspend fun loadRepository(path: String) {
        if (isLoading)
            return
        val absolutePath = File(path).absolutePath
        val other = BmmEnv.repositoryAt(absolutePath)?.let { it -> app.windowShowing(it, except = this) }
        if (other != null) {
            other.toFront()
            status = "${other.state.referenceModelTag ?: absolutePath} is shown in another window"
            return
        }
        if (config.currentReferenceModelPath?.let { it -> File(it).absolutePath } != absolutePath) {
            config.useReferenceModel(absolutePath)
            saveConfig()
        }
        val target = app.registeredRepository(config.currentReferenceModel ?: File(absolutePath).name, absolutePath)
        when {
            target == null -> status = "Cannot load $path: not a directory"
            target === repository -> {}
            else -> {
                keepView()
                unsavedSources.clear()
                savedPositions.clear()
                // as shown last, unless compiled again since (e.g. by a publishing job)
                when (val loaded = loadedRepositories[target]?.takeIf { it -> it.models == target.bmmModels.values.toList() }) {
                    null -> compile(target, keepView = false, fromScratch = false)
                    else -> show(loaded)
                }
                app.saveWindows()
            }
        }
    }

    /**
     * Compile the [bmmRepository] shown again (off the UI thread), and show the result, keeping the
     * tabs open (on the classes of the same paths) and the node selected.
     */
    suspend fun reloadRepository() {
        if (isLoading)
            return
        repository?.let { it -> compile(it, keepView = true) }
    }

    /**
     * Compile [target] (off the UI thread), from scratch, and show it; if not [fromScratch], only
     * if not compiled yet (e.g. by a publishing job). If [keepView] ([target] being the
     * [bmmRepository] shown), the class tabs open are opened again on the classes of the same paths,
     * and the node selected in the tree is selected again.
     */
    private suspend fun compile(target: BmmRepository, keepView: Boolean, fromScratch: Boolean = true) {
        isLoading = true
        val path = target.absSrcRepoDir.path
        status = if (app.isBusy) "Waiting for the compiler to load $path ..." else "Loading $path ..."
        val view = currentView().takeIf { it -> keepView }
        val previousTree = treeState.takeIf { it -> keepView }
        tabs.closeAll()
        selectedItem = null
        val (models, classes, badges) = try {
            app.useCompiler {
                status = "Loading $path ..."
                withContext(Dispatchers.IO) {
                    if (fromScratch || target.items.isEmpty()) {
                        target.logger = compilerLogger
                        target.clear()
                        target.bmmCompiler.loadRepository()
                    }
                    val models = target.bmmModels.values.toList()
                    val classes = allClasses(models)
                    Triple(models, classes, classBadges(classes))
                }
            }
        } finally {
            isLoading = false
        }
        val failed = target.bmmCompiler.phaseFailed
        val loaded = LoadedRepository(
            target,
            models,
            classes,
            badges,
            containerBadges(models, badges),
            when {
                failed -> "Failed to load $path (see the console)"
                else -> "Loaded ${models.size} models from $path"
            },
            TreeState(BmmTreeSource(models), previousTree)
        )
        view?.let { it -> loaded.view = it }
        loadedRepositories[target] = loaded
        show(loaded)
        if (failed)
            isConsoleExpanded = true
    }

    /** Show the repository [loaded], as it was left. */
    private fun show(loaded: LoadedRepository) {
        tabs.closeAll()
        selectedItem = null
        repository = loaded.repository
        treeState = loaded.treeState
        classes = loaded.classes
        classBadges = loaded.classBadges
        containerBadges = loaded.containerBadges
        status = loaded.status
        loadStatus = status
        val view = loaded.view
        reopenTabs(view.openTabs, view.selectedTabId, view.selectedItemId)
    }

    /** Keep what is shown of the [bmmRepository] shown, to show it again so later. */
    private fun keepView() {
        repository?.let { it -> loadedRepositories[it] }?.let { it ->
            it.treeState = treeState ?: it.treeState
            it.view = currentView()
        }
    }

    /** The tabs open, the tab selected, and the node of the tree selected. */
    private fun currentView(): RepositoryView =
        RepositoryView(tabs.tabs.map { it -> it.id to (it.payload as? TabsState)?.selectedId }, tabs.selectedId, selectedItem?.id)

    /**
     * Open the config file in the editor of the platform (creating it first if there is none
     * yet); if it cannot be, say why in the status and the log. The edits saved there are read
     * again when a window of the workbench is next focused (see [WorkbenchApp.reloadConfigIfChanged]).
     */
    fun editConfig() {
        val file = config.file
        if (!file.isFile)
            saveConfig()
        scope.launch {
            val error = withContext(Dispatchers.IO) { openInEditor(file) }
            error?.let { it ->
                status = "Cannot open ${file.path}: $it"
                Logger.warn { "Cannot open ${file.path}: $it" }
            }
        }
    }

    /**
     * The context menu of the node of [element] in the tree of the models: for a class, that of
     * [classContextMenu], Open in file system (selecting its source file), and Move to package
     * (see [startMove]); for a package, Open in file system (its directory).
     */
    fun treeContextMenu(element: Any?): List<ContextMenuItem> = when (element) {
        is BmmClass -> classContextMenu(element) +
            listOfNotNull(File(element.sourceDescriptor.filePath).takeIf { it -> it.isFile }?.let { it -> ContextMenuItem(OPEN_IN_FILE_SYSTEM) { showInFileSystem(it) } }) +
            listOfNotNull(ContextMenuItem(MOVE_TO_PACKAGE) { startMove(element) }.takeIf { File(element.sourceDescriptor.filePath).isFile && !isBusy })
        is BmmPackage ->
            listOfNotNull(File(element.sourceDescriptor.filePath).takeIf { it -> it.isDirectory }?.let { it -> ContextMenuItem(OPEN_IN_FILE_SYSTEM) { showInFileSystem(it) } })
        else -> emptyList()
    }

    /** Show [file] in the file manager of the platform; if it cannot be, say why in the status and the log. */
    fun showInFileSystem(file: File) {
        scope.launch {
            val error = withContext(Dispatchers.IO) { showInFileManager(file) }
            error?.let { it ->
                status = "Cannot show ${file.path}: $it"
                Logger.warn { "Cannot show ${file.path}: $it" }
            }
        }
    }

    /** Drop what is kept of [bmmRepository] (e.g. replaced by another of its tag in the config). */
    fun forget(repository: BmmRepository) {
        loadedRepositories.remove(repository)
    }

    /** Say that the config file was read again; or why it could not be ([error]). */
    fun configReloaded(error: String?) {
        status = when (error) {
            null -> "Read the config file ${config.file.path} again"
            else -> "Cannot read the config file (see the console)"
        }
    }

    /** Save the [config]; if it cannot be, say why in the status and the log. */
    fun saveConfig() {
        app.saveConfig()?.let { it -> status = "Cannot save the config: $it" }
    }

    /**
     * Open again the class tabs [openTabs] (class path, and view selected), on the classes of
     * the same paths if still there, and the tabs of knowledge resources; select the tab [selectedTabId], and the node of the tree
     * [selectedItemId] if still there.
     */
    private fun reopenTabs(openTabs: List<Pair<String, String?>>, selectedTabId: String?, selectedItemId: String?) {
        val classesByPath = classes.associateBy { it -> it.classPath }
        // a class just moved (see [moveClass]): its tabs, on the class compiled from its new file
        val move = pendingMove
        pendingMove = null
        val moved = move?.let { (_, path) -> classes.firstOrNull { it -> File(it.sourceDescriptor.filePath).canonicalPath == path } }
        val pathNow = { classPath: String -> if (moved != null && classPath == move.first) moved.classPath else classPath }
        openTabs.forEach { (tabId, viewId) ->
            when (val resource = knowledgeResourceOfTab(tabId)) {
                // the tab of a knowledge resource (see openKnowledge)
                null -> classesByPath[pathNow(tabId)]?.let { it -> tabs.open(classTab(it, viewId)) }
                else -> tabs.open(knowledgeTab(knowledge, resource) { language })
            }
        }
        val selectedTab = selectedTabId?.let { it -> pathNow(it) }
        if (selectedTab != null && tabs.tabs.any { it -> it.id == selectedTab })
            tabs.select(selectedTab)
        if (moved != null) {
            select(moved)
            return
        }
        val treeState = treeState
        if (selectedItemId != null && treeState != null)
            treeState.findPath { it -> it.id == selectedItemId }?.let { path ->
                treeState.reveal(path, scroll = false)
                selectedItem = path.last()
            }
    }

    // ---- Sources ----

    /** True if there are edits of sources not yet saved. */
    val hasUnsavedSources: Boolean
        get() = unsavedSources.isNotEmpty()

    override fun unsavedSource(path: String): String? = unsavedSources[path]

    override fun setUnsavedSource(path: String, text: String?) {
        when (text) {
            null -> unsavedSources.remove(path)
            else -> unsavedSources[path] = text
        }
    }

    /**
     * Write [text] to the file [path] (off the UI thread), then reload the repository, keeping
     * the tabs open, so that the classes shown are those compiled from it; its editor opens
     * again at [position]. If the file cannot be
     * written, the edits are kept, and the status says why.
     */
    override fun saveSource(path: String, text: String, position: CodeEditorPosition) {
        if (isLoading)
            return
        savedPositions[path] = position
        scope.launch {
            val error = withContext(Dispatchers.IO) {
                try {
                    File(path).writeText(text)
                    null
                } catch (e: IOException) {
                    e.message ?: e.toString()
                }
            }
            when (error) {
                null -> {
                    unsavedSources.remove(path)
                    reloadRepository()
                    status = "Saved ${File(path).name}; " + status.replaceFirstChar { it -> it.lowercase() }
                    loadStatus = status
                }
                else -> status = "Cannot save $path: $error"
            }
        }
    }

    override fun savedPosition(path: String): CodeEditorPosition? = savedPositions[path]

    override var goTo: SourceGoTo? by mutableStateOf(null)
        private set

    override fun goToDone() {
        goTo = null
    }

    // ---- TODOs ----

    /** True while the window of the TODOs and FIXMEs of the classes is open (see [TodoWindow]). */
    var isTodoOpen: Boolean by mutableStateOf(false)

    /** Incremented to bring the window of the TODOs to the front. */
    var todoFrontRequests: Int by mutableStateOf(0)
        private set

    /** Open the window of the TODOs and FIXMEs, or bring it to the front. */
    fun openTodos() {
        isTodoOpen = true
        todoFrontRequests++
    }

    /**
     * Open the source of the class of [row] (selected in the tree, its tab showing its source),
     * at the line of its TODO or FIXME, in the text as edited if not saved, and bring the window to the front.
     */
    fun openTodo(row: TodoRow<BmmTodoTarget>) {
        val target = row.target
        val path = File(target.bmmClass.sourceDescriptor.filePath).path
        val text = unsavedSources[path] ?: (classSource(target.bmmClass) as? ClassSource.Text)?.text ?: return
        val line = todoSourceLine(text, target.feature?.sourceLine ?: target.bmmClass.sourceLine, row.mark)
        select(target.bmmClass)
        (tabs.tabs.firstOrNull { it -> it.id == classTabId(target.bmmClass) }?.payload as? TabsState)?.select(SOURCE_TAB)
        goTo = SourceGoTo(path, line)
        app.windows.firstOrNull { it -> it.state === this }?.toFront()
    }

    /**
     * Do [action] (e.g. exit, or open another repository), which would drop the edits of sources
     * not saved; if there are any, only once the user has confirmed (see [confirmation]).
     */
    fun confirmDiscardingEdits(actionName: String, action: () -> Unit) {
        when {
            unsavedSources.isEmpty() -> action()
            else -> confirmation = Confirmation(
                "${unsavedSources.size} edited source file(s) not saved:\n" +
                    unsavedSources.keys.sorted().joinToString("\n") { it -> File(it).name } +
                    "\n\n$actionName, and drop the edits?",
                actionName,
                action
            )
        }
    }

    /** Ask [confirmation] of the user, in this window. */
    fun ask(confirmation: Confirmation) {
        this.confirmation = confirmation
    }

    /** Close the [confirmation], having confirmed it if [confirmed]. */
    fun answerConfirmation(confirmed: Boolean) {
        val current = confirmation
        confirmation = null
        if (confirmed)
            current?.action?.invoke()
    }

    /** Close the [confirmation], having chosen its alternative. */
    fun answerAlternative() {
        val current = confirmation
        confirmation = null
        current?.alternativeAction?.invoke()
    }

    // ---- Moving classes ----

    /** The class to move, while the dialog choosing its package is shown; null if none. */
    var movingClass: BmmClass? by mutableStateOf(null)
        private set

    /**
     * The class path of a class moved, and the canonical path of its new file, until the classes
     * compiled after the move are shown (see [reopenTabs]).
     */
    private var pendingMove: Pair<String, String>? = null

    /** Ask the package to move [bmmClass] to (see [movingClass]). */
    fun startMove(bmmClass: BmmClass) {
        if (!isBusy)
            movingClass = bmmClass
    }

    /** Close the dialog choosing the package of the [movingClass], without moving it. */
    fun cancelMove() {
        movingClass = null
    }

    /** The packages of the repository shown a class can be moved to, each with its label (its path). */
    fun moveTargets(): List<Pair<File, String>> =
        repository?.let { target -> moveTargets(target).map { it -> it to targetLabel(target, it) } } ?: emptyList()

    /**
     * The drag and drop of the tree of the models: a class can be dragged onto a package it can be
     * moved to (see [moveTargets]), or onto a class of one (meaning its package), but its own; the
     * drop moves it there (see [moveClass]: the full checks of the move are done then).
     */
    val treeDragAndDrop: TreeDragAndDrop = object : TreeDragAndDrop {

        override fun canDrag(item: TreeItem): Boolean =
            !isBusy && (item.payload as? BmmClass)?.let { it -> File(it.sourceDescriptor.filePath).isFile } == true

        override fun dropRefusal(item: TreeItem, target: TreeItem): String? {
            val bmmClass = item.payload as? BmmClass ?: return "Not a class"
            val dir = dropDirectory(target.payload) ?: return "Not a package ${bmmClass.name} can be moved to"
            return when (dir) {
                File(bmmClass.sourceDescriptor.filePath).canonicalFile.parentFile -> "${bmmClass.name} is in ${targetLabel(dir)} already"
                else -> null
            }
        }

        override fun dropLabel(item: TreeItem, target: TreeItem): String =
            "Move ${item.label} to ${dropDirectory(target.payload)?.let { it -> targetLabel(it) } ?: ""}"

        override fun drop(item: TreeItem, target: TreeItem) {
            val bmmClass = item.payload as? BmmClass ?: return
            dropDirectory(target.payload)?.let { it -> moveClass(bmmClass, it) }
        }
    }

    /**
     * The package directory a class dropped on the node of [element] would be moved to: that of a
     * package, or of the package of a class; null if not one of the [moveTargets].
     */
    private fun dropDirectory(element: Any?): File? {
        val dir = when (element) {
            is BmmPackage -> File(element.sourceDescriptor.filePath)
            is BmmClass -> File(element.sourceDescriptor.filePath).parentFile
            else -> null
        }?.canonicalFile ?: return null
        return dir.takeIf { it -> it in moveTargetDirectories() }
    }

    /** The label of the package directory [dir] of the repository shown (see [targetLabel]). */
    private fun targetLabel(dir: File): String = repository?.let { it -> targetLabel(it, dir) } ?: dir.name

    /** The canonical directories of the [moveTargets], for the classes shown (read again once compiled again). */
    private fun moveTargetDirectories(): Set<File> {
        val cached = moveTargetCache
        if (cached != null && cached.first === classes)
            return cached.second
        val dirs = repository?.let { target -> moveTargets(target).map { it -> it.canonicalFile }.toSet() } ?: emptySet()
        moveTargetCache = classes to dirs
        return dirs
    }

    private var moveTargetCache: Pair<List<BmmClass>, Set<File>>? = null

    /**
     * Move [bmmClass] to the package directory [targetDir] (see [planClassMove]), then compile the
     * repository again. If the move is refused, or a file it would change has edits not saved,
     * the status says why, and nothing is done. If the files of clients of the class need imports
     * added, the user is asked whether to add them, or not (the compilation then shows the errors
     * to fix in the clients), the class being moved either way; or to cancel the move.
     */
    fun moveClass(bmmClass: BmmClass, targetDir: File) {
        movingClass = null
        val target = repository ?: return
        if (isBusy)
            return
        when (val check = planClassMove(target, bmmClass, targetDir)) {
            is ClassMoveCheck.Refused -> status = "Cannot move ${bmmClass.name}: ${check.reason}"
            is ClassMoveCheck.Possible -> {
                val plan = check.plan
                val edited = unsavedSources.keys.map { it -> File(it).canonicalFile }.toSet()
                val unsaved = (listOf(plan.source) + plan.clientFiles).filter { it -> it in edited }
                when {
                    unsaved.isNotEmpty() ->
                        status = "Cannot move ${bmmClass.name}: save or revert the edits of ${unsaved.joinToString(", ") { it -> it.name }} first"
                    plan.clientEdits.isEmpty() -> applyMove(target, plan, updateClients = false)
                    else -> confirmation = Confirmation(
                        "These client files need imports updated. Proceed?\n\n" +
                            plan.clientEdits.joinToString("\n") { it -> "${targetLabel(target, it.file)}: ${it.component.importStatement}" },
                        "Proceed",
                        { applyMove(target, plan, updateClients = true) },
                        "Don't update",
                        { applyMove(target, plan, updateClients = false) }
                    )
                }
            }
        }
    }

    /**
     * Do the move [plan] (off the UI thread), adding the imports of the client files if
     * [updateClients]; then compile [target] again, showing the class moved.
     */
    private fun applyMove(target: BmmRepository, plan: ClassMovePlan, updateClients: Boolean) {
        scope.launch {
            val problems = withContext(Dispatchers.IO) { plan.apply(updateClients) }
            plan.warnings.forEach { it -> compilerLogger.warn { it } }
            problems.forEach { it -> compilerLogger.error { it } }
            if (plan.target.isFile) {
                pendingMove = plan.bmmClass.classPath to plan.target.canonicalPath
                savedPositions.remove(plan.source.path)
            }
            reloadRepository()
            // not shown if the repository was being compiled already
            pendingMove = null
            val label = targetLabel(target, plan.target.parentFile)
            val notUpdated = if (!updateClients && plan.clientEdits.isNotEmpty()) " (client files not updated)" else ""
            status = when {
                problems.isNotEmpty() -> "Failed to move ${plan.bmmClass.name} to $label (see the console); "
                else -> "Moved ${plan.bmmClass.name} to $label$notUpdated; "
            } + status.replaceFirstChar { it -> it.lowercase() }
            loadStatus = status
            if (problems.isNotEmpty() || plan.warnings.isNotEmpty())
                isConsoleExpanded = true
        }
    }

    // ---- Class search ----

    /** The classes whose names contain [text] (ignoring case), those starting with it first. */
    fun searchClasses(text: String): List<BmmClass> = matchingClasses(classes, text)

    /** [select] [bmmClass], found by a search; clears any message of an earlier search. */
    fun selectFound(bmmClass: BmmClass) {
        status = loadStatus
        select(bmmClass)
    }

    /** [selectFound] the class named [text] (ignoring case), if there is one; true if so. */
    fun selectClassNamed(text: String): Boolean =
        when (val bmmClass = classNamed(classes, text)) {
            null -> {
                status = "No class named '${text.trim()}'"
                false
            }
            else -> {
                selectFound(bmmClass)
                true
            }
        }

    // ---- Class actions ----

    /** Open a tab for [item], if it stands for something with a page (a class); true if one was opened. */
    fun openItem(item: TreeItem): Boolean =
        when (val payload = item.payload) {
            is BmmClass -> {
                open(payload)
                true
            }
            else -> false
        }

    /**
     * Open the tab of [bmmClass] as in [ClassActions.open], showing the same view as the class
     * tab selected before, if the class has it (so that the view stays the same while moving
     * from class to class).
     */
    override fun open(bmmClass: BmmClass) {
        val tabId = classTabId(bmmClass)
        val viewId = (tabs.selected?.payload as? TabsState)?.selectedId
        when (val existing = tabs.tabs.firstOrNull { it -> it.id == tabId }) {
            null -> tabs.open(classTab(bmmClass, viewId))
            else -> {
                val views = existing.payload as? TabsState
                if (viewId != null && views != null && views.tabs.any { it -> it.id == viewId })
                    views.select(viewId)
                tabs.select(tabId)
            }
        }
    }

    override fun select(bmmClass: BmmClass) {
        reveal(bmmClass)
        open(bmmClass)
    }

    override fun retarget(bmmClass: BmmClass) {
        reveal(bmmClass)
        val current = tabs.selected
        when {
            current == null -> open(bmmClass)
            current.id == classTabId(bmmClass) -> {}
            else -> tabs.replace(current.id, classTab(bmmClass, (current.payload as? TabsState)?.selectedId))
        }
    }

    /** Select the class of [tab] (a class tab) in the tree, expanding the nodes above it, and scroll it into view. */
    fun revealTab(tab: Tab) {
        classes.firstOrNull { it -> classTabId(it) == tab.id }?.let { it -> reveal(it) }
    }

    /** Tab of [bmmClass], showing its view [subTabId] at first if not null, else its source. */
    private fun classTab(bmmClass: BmmClass, subTabId: String?): Tab {
        val subTabs = classViewTabs(bmmClass, this, this, subTabId)
        return Tab(classTabId(bmmClass), bmmClass.name, subTabs, icon = { BmmIcons.painter(bmmClass) }) { ClassPage(bmmClass, subTabs) }
    }

    private fun classTabId(bmmClass: BmmClass): String = bmmClass.classPath

    // ---- Tree ----

    /**
     * Select the node of [bmmClass] in the tree, expanding the nodes above it, and scroll it
     * into view. If the class is in more than one model, prefer the model of the node selected.
     */
    private fun reveal(bmmClass: BmmClass) {
        val treeState = treeState ?: return
        val selectedModelId = selectedItem?.id?.substringBefore(BmmTreeSource.ID_SEPARATOR)
        val path = treeState.findPath(rootOrder = { roots -> roots.sortedBy { it -> it.id != selectedModelId } }) { it ->
            (it.payload as? BmmClass)?.classPath == bmmClass.classPath
        }
        if (path != null) {
            treeState.reveal(path)
            selectedItem = path.last()
        }
    }
}

/**
 * What the workbench shows of the compiled [bmmRepository]: its [models], their [classes], their
 * badges, the status of the compilation, the tree of the models, and the [view] left.
 */
private class LoadedRepository(
    repository: BmmRepository,
    models: List<BmmModel>,
    classes: List<BmmClass>,
    classBadges: Map<String, IconBadge>,
    containerBadges: Map<BmmPackageContainer, IconBadge>,
    status: String,
    treeState: TreeState
) {
    val repository: BmmRepository = repository

    val models: List<BmmModel> = models

    val classes: List<BmmClass> = classes

    val classBadges: Map<String, IconBadge> = classBadges

    val containerBadges: Map<BmmPackageContainer, IconBadge> = containerBadges

    val status: String = status

    var treeState: TreeState = treeState

    var view: RepositoryView = RepositoryView(emptyList(), null, null)
}

/** The tabs open (class path, and view selected), the tab selected, and the node of the tree selected. */
private class RepositoryView(openTabs: List<Pair<String, String?>>, selectedTabId: String?, selectedItemId: String?) {

    val openTabs: List<Pair<String, String?>> = openTabs

    val selectedTabId: String? = selectedTabId

    val selectedItemId: String? = selectedItemId
}

/**
 * A question to the user: [message], to which [confirmLabel] does [action]; or, if there is one,
 * [alternativeLabel], which does [alternativeAction]; or cancel (or closing the dialog), which
 * does nothing.
 */
class Confirmation(message: String, confirmLabel: String, action: () -> Unit, alternativeLabel: String? = null, alternativeAction: () -> Unit = {}) {

    val message: String = message

    val confirmLabel: String = confirmLabel

    val action: () -> Unit = action

    val alternativeLabel: String? = alternativeLabel

    val alternativeAction: () -> Unit = alternativeAction
}

private const val OPEN_IN_FILE_SYSTEM: String = "Open in file system"
private const val MOVE_TO_PACKAGE: String = "Move to package..."

/** The tabs of the left panel of the workbench: the models, then the knowledge resources. */
enum class LeftPanelTab(val title: String, val knowledgeKind: KnowledgeKind?) {
    MODELS("Models", null),
    TERMINOLOGY(KnowledgeKind.TERMINOLOGY.title, KnowledgeKind.TERMINOLOGY),
    UNITS(KnowledgeKind.UNITS.title, KnowledgeKind.UNITS)
}
