package org.splashform.bmmWorkbench

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import org.splashform.workbenchUi.ConsoleLineKind
import org.splashform.workbenchUi.ConsoleLog
import org.splashform.workbenchUi.TreeItem
import org.splashform.workbenchUi.consoleLogger
import org.splashform.workbenchUi.withLoggerTee
import org.splashform.workbenchUi.TreeSource
import org.splashform.workbenchUi.TreeState
import kotlin.time.Duration.Companion.milliseconds

/**
 * UI state of the window of the publishing jobs of the config of the workbench [app]: the tree of the
 * jobs, the job selected, the settings of it being edited ([draft]), and the [console] of the
 * output of the jobs run. Jobs run in [scope] (that of the application), so that closing the
 * window does not stop them.
 */
class PublishState(app: WorkbenchApp, scope: CoroutineScope) {

    val app: WorkbenchApp = app

    private val scope: CoroutineScope = scope

    private val config: WorkbenchConfig
        get() = app.config

    var isOpen: Boolean by mutableStateOf(false)
        private set

    /** Incremented to ask the window to come to the front. */
    var frontRequests: Int by mutableIntStateOf(0)
        private set

    val console: ConsoleLog = ConsoleLog()

    var isConsoleExpanded: Boolean by mutableStateOf(true)

    var treeState: TreeState by mutableStateOf(newTreeState(null))
        private set

    var selectedItem: TreeItem? by mutableStateOf(null)
        private set

    /** The job selected; null if none (e.g. a kind of jobs is). */
    var selectedJob: JobId? by mutableStateOf(null)
        private set

    /** The settings of [selectedJob] as edited, not yet saved. */
    var draft: JobSettings by mutableStateOf(emptyMap())
        private set

    /** The job running; null if none. */
    var runningJob: JobId? by mutableStateOf(null)
        private set

    /** A message about the last action (e.g. a save that failed); null if none. */
    var message: String? by mutableStateOf(null)
        private set

    /** A question to the user, to be answered before going on; null if none. */
    var confirmation: Confirmation? by mutableStateOf(null)
        private set

    /** The kind of the job for which a name is asked (see [newJob]); null if none. */
    var namingKind: PublisherKind? by mutableStateOf(null)
        private set

    /** True if the [draft] differs from the settings saved of the [selectedJob]. */
    val isModified: Boolean
        get() = selectedJob?.let { it -> draft != config.jobSettings(it) } ?: false

    /** True if the [selectedJob] can be run now. */
    val canExecute: Boolean
        get() = selectedJob != null && !app.isBusy

    /** The kind of jobs of the node selected (a kind, or a job of it); null if none. */
    val selectedKind: PublisherKind?
        get() = selectedJob?.kind ?: selectedItem?.payload as? PublisherKind

    // ---- Window ----

    fun open() {
        isOpen = true
        frontRequests++
    }

    /** Close the window; if the [draft] is modified, only once the user has confirmed. */
    fun close() {
        confirmDiscardingDraft("Close") { isOpen = false }
    }

    // ---- Selection ----

    /** Select [item] of the tree (and its job, if one); if the [draft] is modified, only once the user has confirmed. */
    fun select(item: TreeItem) {
        if (item.id == selectedItem?.id)
            return
        confirmDiscardingDraft("Select ${item.label}") { selectItem(item) }
    }

    private fun selectItem(item: TreeItem) {
        selectedItem = item
        val job = item.payload as? JobId
        selectedJob = job
        draft = job?.let { it -> config.jobSettings(it) } ?: emptyMap()
        message = null
    }

    // ---- Editing ----

    /** Set [parameter] of the [draft] to [value]. */
    fun edit(parameter: JobParameter, value: JsonPrimitive) {
        draft = draft + (parameter.key to value)
    }

    /** Save the [draft] as the settings of the [selectedJob], and the config. */
    fun save() {
        val job = selectedJob ?: return
        config.putJob(job, draft)
        saveConfig("Saved ${job.name}")
    }

    /** Ask for the name of a new job of the [selectedKind] (see [namingKind]). */
    fun newJob() {
        val kind = selectedKind ?: return
        confirmDiscardingDraft("New job") { namingKind = kind }
    }

    /** Why [name] cannot be that of a new job of the [namingKind]; null if it can. */
    fun nameError(name: String): String? {
        val kind = namingKind ?: return null
        return when {
            name.isBlank() -> "A name is needed"
            name.trim() in (config.jobs[kind] ?: emptyMap()) -> "There is a ${kind.title} job of that name already"
            else -> null
        }
    }

    /**
     * Answer the question of [namingKind] with [name] (null if cancelled): if valid, add a job
     * [name], publishing the reference model shown in the window of the workbench focused last
     * (else the current reference model), and select it.
     */
    fun answerName(name: String?) {
        val kind = namingKind ?: return
        namingKind = null
        if (name == null || nameError(name) != null)
            return
        val job = JobId(kind, name.trim())
        config.putJob(job, kind.newSettings(app.focusedWindow?.state?.referenceModelTag ?: config.currentReferenceModel ?: ""))
        rebuildTree()
        treeState.findPath { it -> it.payload == job }?.let { it ->
            treeState.reveal(it)
            selectItem(it.last())
        }
        saveConfig("Added ${job.name}")
    }

    /** Delete the [selectedJob], once the user has confirmed. */
    fun deleteJob() {
        val job = selectedJob ?: return
        confirmation = Confirmation("Delete the ${job.kind.title} job ${job.name}?", "Delete", action = {
            config.removeJob(job)
            rebuildTree()
            treeState.findPath { it -> it.payload == job.kind }?.let { it -> selectItem(it.last()) }
            saveConfig("Deleted ${job.name}")
        })
    }

    /** Close the [confirmation], having confirmed it if [confirmed]. */
    fun answerConfirmation(confirmed: Boolean) {
        val current = confirmation
        confirmation = null
        if (confirmed)
            current?.action?.invoke()
    }

    // ---- Execution ----

    /**
     * Run the [selectedJob] with the settings of the [draft] (saved or not), showing its output
     * in the [console] (see [WorkbenchApp.publish]).
     */
    fun execute() {
        val job = selectedJob ?: return
        if (!canExecute)
            return
        val settings = draft
        val referenceModels = config.referenceModels
        runningJob = job
        message = null
        isConsoleExpanded = true
        scope.launch {
            console.append(ConsoleLineKind.INFO, "---- ${job.kind.title} job ${job.name}: ${JobParameter.SOURCE.stringIn(settings)} -> ${JobParameter.OUTPUT.stringIn(settings)} ----")
            val start = System.currentTimeMillis()
            val succeeded = try {
                app.publish { withLoggerTee(console) { runPublishJob(job.kind, settings, referenceModels, consoleLogger(console)) } }
            } finally {
                runningJob = null
            }
            val time = (System.currentTimeMillis() - start).milliseconds
            when {
                succeeded -> console.append(ConsoleLineKind.INFO, "${job.name} done in $time")
                else -> console.append(ConsoleLineKind.ERROR, "${job.name} failed after $time")
            }
            message = if (succeeded) "${job.name} done" else "${job.name} failed (see the console)"
        }
    }

    // ---- Implementation ----

    private fun saveConfig(done: String) {
        message = config.save()?.let { it -> "Cannot save the config: $it" } ?: done
    }

    /** Do [action], which would drop the [draft]; if it is modified, only once the user has confirmed. */
    private fun confirmDiscardingDraft(actionName: String, action: () -> Unit) {
        val job = selectedJob
        when {
            job == null || !isModified -> action()
            else -> confirmation = Confirmation("The settings of ${job.name} are not saved.\n\n$actionName, and drop the changes?", actionName, action)
        }
    }

    /**
     * Show the jobs of the config again, once it has been read again (e.g. after the user edited
     * it); the job selected stays so if still there, with its [draft] if modified.
     */
    fun configReloaded() {
        rebuildTree()
        val job = selectedJob ?: return
        when (val settings = config.jobSettings(job)) {
            null -> {
                selectedItem = null
                selectedJob = null
                draft = emptyMap()
            }
            else -> if (!isModified) draft = settings
        }
    }

    private fun rebuildTree() {
        treeState = newTreeState(treeState)
    }

    /** A tree of the jobs, with the kinds expanded, keeping the nodes expanded in [previous] if any. */
    private fun newTreeState(previous: TreeState?): TreeState =
        TreeState(JobTreeSource(config), previous).also { it -> it.roots.forEach { root -> it.expand(root) } }
}

/** Tree of the publishing jobs of [config]: each kind of job, and its jobs. */
class JobTreeSource(config: WorkbenchConfig) : TreeSource {

    val config: WorkbenchConfig = config

    override fun roots(): List<TreeItem> =
        PublisherKind.entries.map { it ->
            TreeItem(id = it.key, label = it.title, hasChildren = !config.jobs[it].isNullOrEmpty(), payload = it)
        }

    override fun children(item: TreeItem): List<TreeItem> =
        when (val kind = item.payload) {
            is PublisherKind -> (config.jobs[kind] ?: emptyMap()).keys.map { it ->
                TreeItem(id = "${kind.key}/$it", label = it, payload = JobId(kind, it))
            }
            else -> emptyList()
        }
}
