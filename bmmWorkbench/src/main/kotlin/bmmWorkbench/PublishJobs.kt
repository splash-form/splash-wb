package org.splashform.bmmWorkbench

import org.splashform.grammarUtils.config.SplashConfig
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import org.splashform.publisher.writer.BmmPublisherSettings
import org.splashform.bmmCompiler.BmmEnv
import org.splashform.bmmRepository.BmmRepository
import org.splashform.grammarUtils.LogLevel
import org.splashform.grammarUtils.Logger
import org.splashform.grammarUtils.toClickableReport
import org.splashform.publisher.writer.AntoraPublisher
import org.splashform.publisher.writer.IkmPublisher

/**
 * The settings of a publishing job, by key (that of a [JobParameter], or any other key found in
 * the config file, kept as it is).
 */
typealias JobSettings = Map<String, JsonElement>

// ---- Parameters ----

/** [REPOSITORY]: the tag of a reference model of the config (see [WorkbenchConfig.referenceModels]). */
enum class JobParameterType { REPOSITORY, DIRECTORY, BOOLEAN, CHOICE }

/**
 * A parameter of publishing jobs: [key] is its key in the config file (the same as the long
 * option of the `BmmPublisher` command line), [label] its name in the UI; [default] its value
 * when not set; [choices] the values it may have, if a [JobParameterType.CHOICE].
 */
enum class JobParameter(key: String, label: String, type: JobParameterType, default: JsonPrimitive, choices: List<String> = emptyList()) {
    SOURCE(SplashConfig.Publishing.SOURCE, "BMM repository", JobParameterType.REPOSITORY, JsonPrimitive("")),
    OUTPUT(SplashConfig.Publishing.OUTPUT, "Output directory", JobParameterType.DIRECTORY, JsonPrimitive("")),
    NAV_GEN(SplashConfig.Publishing.NAV_GEN, "Generate navigation files", JobParameterType.BOOLEAN, JsonPrimitive(false)),
    BMML_GEN(SplashConfig.Publishing.BMML_GEN, "Generate BMML files", JobParameterType.BOOLEAN, JsonPrimitive(false)),
    COMPILER_REPORTING_LEVEL(SplashConfig.Publishing.COMPILER_REPORTING_LEVEL, "Compiler reporting level", JobParameterType.CHOICE, JsonPrimitive("warn"), listOf("warn", "error"));

    val key: String = key

    val label: String = label

    val type: JobParameterType = type

    val default: JsonPrimitive = default

    val choices: List<String> = choices

    /** The value of this parameter in [settings], as a string; [default] if not set. */
    fun stringIn(settings: JobSettings): String = ((settings[key] as? JsonPrimitive) ?: default).content

    /** The value of this parameter in [settings], as a boolean; [default] if not set, or not a boolean. */
    fun booleanIn(settings: JobSettings): Boolean =
        (settings[key] as? JsonPrimitive)?.booleanOrNull ?: default.booleanOrNull ?: false

    companion object {
        /**
         * Keys of the config file standing for those of parameters, after `_` is replaced by
         * `-` (so that e.g. `nav_gen` stands for `nav-gen`).
         */
        private val aliases: Map<String, String> = mapOf("source-dir" to SOURCE.key, "output-dir" to OUTPUT.key)

        /** The key of the parameter that [key] of the config file stands for; [key] itself if none. */
        fun canonicalKey(key: String): String {
            val hyphenated = key.replace('_', '-')
            return aliases[hyphenated] ?: entries.firstOrNull { it -> it.key == hyphenated }?.key ?: key
        }
    }
}

// ---- Publishers ----

/**
 * A kind of publishing job: [key] is that of its jobs in the `publishing_profiles` of the config
 * file; [title] its name in the UI; [parameters] those of its jobs.
 */
enum class PublisherKind(key: String, title: String, parameters: List<JobParameter>) {
    ANTORA(
        SplashConfig.Publishing.ANTORA_PUBLISHER, "Antora",
        listOf(JobParameter.SOURCE, JobParameter.OUTPUT, JobParameter.NAV_GEN, JobParameter.BMML_GEN, JobParameter.COMPILER_REPORTING_LEVEL)
    ),
    IKM(
        SplashConfig.Publishing.IKM_PUBLISHER, "IKM",
        listOf(JobParameter.SOURCE, JobParameter.OUTPUT, JobParameter.COMPILER_REPORTING_LEVEL)
    );

    val key: String = key

    val title: String = title

    val parameters: List<JobParameter> = parameters

    /** The settings of a new job of this kind, publishing the reference model [source] (its tag). */
    fun newSettings(source: String): JobSettings =
        parameters.associate { it -> it.key to (if (it == JobParameter.SOURCE) JsonPrimitive(source) else it.default) }

    companion object {
        fun withKey(key: String): PublisherKind? = entries.firstOrNull { it -> it.key == key }
    }
}

// ---- Execution ----

/**
 * Run a publishing job of [kind] with [settings]: publish the repository of its source (the tag
 * of one of the [referenceModels], by tag the root directories of the BMM repositories) to its
 * output. Only a repository registered in the [BmmEnv] can be published: it is published as
 * compiled (e.g. as shown in the workbench); compiled first if not yet, and then left compiled,
 * its compiler messages (of the compiler reporting level of the job) then going to [logger],
 * as do the problems of the job. The publishers report their progress to the process-wide
 * [Logger]. Returns true if the job succeeded.
 */
fun runPublishJob(kind: PublisherKind, settings: JobSettings, referenceModels: Map<String, String>, logger: Logger = Logger): Boolean {
    val source = JobParameter.SOURCE.stringIn(settings).trim()
    val output = JobParameter.OUTPUT.stringIn(settings).trim()
    val path = referenceModels[source]
    val repository = path?.let { it -> BmmEnv.repositoryAt(it) }
    return try {
        when {
            path == null -> {
                logger.error { "'$source' is not a reference model of the config (${JobParameter.SOURCE.label})" }
                false
            }
            repository == null -> {
                logger.error { "The reference model $source is not a BMM repository: $path is not a directory" }
                false
            }
            output.isEmpty() -> {
                logger.error { "No ${JobParameter.OUTPUT.label.lowercase()}" }
                false
            }
            else -> publish(kind, settings, repository, output, logger)
        }
    } catch (e: Exception) {
        Logger.error { "${kind.title} publishing failed: ${e.toClickableReport()}" }
        logger.error { "${kind.title} publishing failed: ${e.message ?: e.toString()}" }
        false
    }
}

/**
 * Publish [bmmRepository] to [output]; if not compiled yet, compile it first, its compiler messages
 * going to [logger]. False if it cannot be published (see [BmmRepository.publishingProblem]), or
 * does not compile.
 */
private fun publish(kind: PublisherKind, settings: JobSettings, repository: BmmRepository, output: String, logger: Logger): Boolean {
    repository.publishingProblem?.let { it ->
        logger.error { it }
        return false
    }
    val source = repository.absSrcRepoDir.path
    BmmPublisherSettings.source = source
    BmmPublisherSettings.output = output
    BmmPublisherSettings.navGen = kind.parameters.contains(JobParameter.NAV_GEN) && JobParameter.NAV_GEN.booleanIn(settings)
    BmmPublisherSettings.bmmlGen = kind.parameters.contains(JobParameter.BMML_GEN) && JobParameter.BMML_GEN.booleanIn(settings)
    if (repository.items.isEmpty())
        compile(repository, logger, logLevel(JobParameter.COMPILER_REPORTING_LEVEL.stringIn(settings)))
    if (repository.bmmCompiler.phaseFailed || repository.items.isEmpty()) {
        logger.error { "The BMM repository $source does not compile" }
        return false
    }
    when (kind) {
        PublisherKind.ANTORA -> AntoraPublisher.publishBmmModels(repository.bmmModels)
        PublisherKind.IKM -> IkmPublisher.publishBmmModels(repository.bmmModels)
    }
    return true
}

/** Compile [bmmRepository], its compiler messages of [reportingLevel] going to [logger] meanwhile. */
private fun compile(repository: BmmRepository, logger: Logger, reportingLevel: LogLevel) {
    val savedLogger = repository.logger
    val savedReportingLevel = repository.reportingLevel
    repository.logger = logger
    repository.reportingLevel = reportingLevel
    try {
        repository.bmmCompiler.loadRepository()
    } finally {
        repository.logger = savedLogger
        repository.reportingLevel = savedReportingLevel
    }
}

/** The log level named [name] (ignoring case); [LogLevel.WARN] if none. */
fun logLevel(name: String): LogLevel =
    LogLevel.entries.firstOrNull { it -> it.name.equals(name.trim(), ignoreCase = true) } ?: LogLevel.WARN
