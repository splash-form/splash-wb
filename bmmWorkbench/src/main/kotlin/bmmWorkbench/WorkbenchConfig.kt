package org.splashform.bmmWorkbench

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.splashform.appUtils.JsonConfigFile
import org.splashform.appUtils.WindowConfig
import org.splashform.appUtils.windowConfigs
import org.splashform.appUtils.windowConfigsJson
import org.splashform.bmmCompiler.BmmEnv

/** A publishing job of the config: the job [name] of [kind]. */
data class JobId(val kind: PublisherKind, val name: String)

/**
 * The config of the workbench, kept over sessions in the JSON [file] (see [DEFAULT_FILE]):
 * the logging level; the BMM repositories ("reference models") that can be loaded, by tag, and
 * the one loaded last; and the publishing jobs, by kind and name, each publishing one of those
 * repositories, by tag (its `source`); and the windows open when the workbench last ended (each
 * by the tag of its reference model). Other contents of the file (other keys, kinds of jobs not
 * known) are kept as they are when it is saved (see [JsonConfigFile]).
 */
class WorkbenchConfig(file: File) : JsonConfigFile(file) {

    /** Root directories of the BMM repositories that can be loaded, by tag, in order. */
    var referenceModels: Map<String, String> by mutableStateOf(emptyMap())
        private set

    /** Tag of the repository of [referenceModels] loaded last; null if none. */
    var currentReferenceModel: String? by mutableStateOf(null)
        private set

    /** The language of the texts shown (e.g. of the terminologies); null for the default (`en`). */
    var language: String? by mutableStateOf(null)

    /** The settings of the publishing jobs, by kind, then by name (in order). */
    var jobs: Map<PublisherKind, Map<String, JobSettings>> by mutableStateOf(emptyMap())
        private set

    /** The windows open when the workbench last ended, in order. */
    var windows: List<WindowConfig> = emptyList()

    /** Path of the repository [currentReferenceModel]; null if none. */
    val currentReferenceModelPath: String?
        get() = currentReferenceModel?.let { it -> referenceModels[it] }

    override val knownMembers: Set<String> = setOf(REFERENCE_MODELS, CURRENT_REFERENCE_MODEL, LANGUAGE, PUBLISHING_PROFILES, WINDOWS)

    /** Members of the publishing profiles of the file that are not of a known [PublisherKind], kept as they are. */
    private var otherProfiles: Map<String, JsonElement> = emptyMap()

    init {
        load()
    }

    // ---- Reference models ----

    /**
     * Make the repository at [path] the [currentReferenceModel], adding it to the
     * [referenceModels] (tagged with the name of its directory) if not there already.
     */
    fun useReferenceModel(path: String) {
        val absolutePath = File(path).absolutePath
        val tag = referenceModels.entries.firstOrNull { it -> File(it.value).absolutePath == absolutePath }?.key
            ?: newTag(File(absolutePath).name.ifEmpty { "bmm" }).also { it -> referenceModels = referenceModels + (it to absolutePath) }
        currentReferenceModel = tag
    }

    /** The tag of the reference model whose root directory is [path]; null if none. */
    fun tagOf(path: String): String? {
        val directory = File(path).absoluteFile
        return referenceModels.entries.firstOrNull { it -> File(it.value).absoluteFile == directory }?.key
    }

    /** [base], or if a tag already, [base] with the first number from 2 not making it one. */
    private fun newTag(base: String): String =
        when {
            base !in referenceModels -> base
            else -> generateSequence(2) { it -> it + 1 }.map { it -> "$base-$it" }.first { it -> it !in referenceModels }
        }

    // ---- Jobs ----

    fun jobSettings(job: JobId): JobSettings? = jobs[job.kind]?.get(job.name)

    /** Set the settings of [job] to [settings], adding it if new (after the other jobs of its kind). */
    fun putJob(job: JobId, settings: JobSettings) {
        jobs = jobs + (job.kind to ((jobs[job.kind] ?: emptyMap()) + (job.name to settings)))
    }

    fun removeJob(job: JobId) {
        jobs[job.kind]?.let { it -> jobs = jobs + (job.kind to (it - job.name)) }
    }

    // ---- File ----

    override fun readMembers(root: JsonObject) {
        referenceModels = (root[REFERENCE_MODELS] as? JsonObject)
            ?.mapNotNull { (tag, path) -> (path as? JsonPrimitive)?.let { it -> tag to it.content } }?.toMap()
            ?: emptyMap()
        currentReferenceModel = (root[CURRENT_REFERENCE_MODEL] as? JsonPrimitive)?.content?.takeIf { it -> it in referenceModels }
        language = (root[LANGUAGE] as? JsonPrimitive)?.content?.takeIf { it -> it.isNotBlank() }
        windows = windowConfigs(root[WINDOWS], REFERENCE_MODEL, WorkbenchApp.DEFAULT_WIDTH, WorkbenchApp.DEFAULT_HEIGHT)
        val profiles = root[PUBLISHING_PROFILES] as? JsonObject ?: JsonObject(emptyMap())
        jobs = profiles.mapNotNull { (key, value) ->
            val kind = PublisherKind.withKey(key)
            val kindJobs = value as? JsonObject
            when {
                kind == null || kindJobs == null -> null
                else -> kind to kindJobs.mapNotNull { (name, settings) -> (settings as? JsonObject)?.let { it -> name to canonicalSettings(it) } }.toMap()
            }
        }.toMap()
        otherProfiles = profiles.filterKeys { it -> PublisherKind.withKey(it) == null || profiles[it] !is JsonObject }
    }

    /**
     * [settings] with their keys made those of the [JobParameter]s they stand for, and their
     * source a tag of the [referenceModels]: if the root directory of one (as in earlier
     * versions of the file), its tag.
     */
    private fun canonicalSettings(settings: JsonObject): JobSettings {
        val canonical = settings.entries.associate { it -> JobParameter.canonicalKey(it.key) to it.value }
        val source = JobParameter.SOURCE.stringIn(canonical).trim()
        val tag = when {
            source.isEmpty() || source in referenceModels -> null
            else -> referenceModels.entries.firstOrNull { it -> File(it.value).absoluteFile == File(source).absoluteFile }?.key
        }
        return when (tag) {
            null -> canonical
            else -> canonical + (JobParameter.SOURCE.key to JsonPrimitive(tag))
        }
    }

    override fun writeMembers(members: MutableMap<String, JsonElement>) {
        members[REFERENCE_MODELS] = JsonObject(referenceModels.mapValues { it -> JsonPrimitive(it.value) })
        currentReferenceModel?.let { it -> members[CURRENT_REFERENCE_MODEL] = JsonPrimitive(it) }
        language?.let { it -> members[LANGUAGE] = JsonPrimitive(it) }
        if (windows.isNotEmpty())
            members[WINDOWS] = windowConfigsJson(windows, REFERENCE_MODEL)
        val profiles = linkedMapOf<String, JsonElement>()
        PublisherKind.entries.forEach { kind ->
            jobs[kind]?.let { it -> profiles[kind.key] = JsonObject(it.mapValues { job -> JsonObject(job.value) }) }
        }
        profiles.putAll(otherProfiles)
        members[PUBLISHING_PROFILES] = JsonObject(profiles)
    }

    companion object {
        /** The config file of the workbench: that of the BMM tools, `~/.config/splash/bmmwb.cfg.json`. */
        val DEFAULT_FILE: File = BmmEnv.DEFAULT_CONFIG_FILE

        const val REFERENCE_MODELS: String = BmmEnv.REFERENCE_MODELS
        const val CURRENT_REFERENCE_MODEL: String = "current_reference_model"
        const val LANGUAGE: String = "language"
        const val PUBLISHING_PROFILES: String = "publishing_profiles"
        const val WINDOWS: String = "windows"

        private const val REFERENCE_MODEL: String = "reference_model"
    }
}
