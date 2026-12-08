package org.splashform.awbGui

import org.splashform.grammarUtils.config.SplashConfig
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import org.splashform.archetypeCompiler.ExportOutput
import org.splashform.archetypeGraph.KgSourceForm
import org.splashform.archetypeLibrary.IdCoding
import org.splashform.archetypeReporting.ReportOutput
import org.splashform.swt.SwtRmAttributes

/** The coding of the ids of an export: the library's own (original), or ADL 2 ([IdCoding]). */
enum class ExportCoding(val title: String, val idCoding: IdCoding?) {
    ORIGINAL("Original", null),
    ADL2("ADL 2", IdCoding.ADL2)
}

/**
 * The settings of the outputs of the tools of the workbench, the same for all libraries, kept in
 * the config file ([AwbConfig.outputs]): the [exports] and their [exportCoding], the [reports],
 * and the knowledge graph: the simple one if [isSimpleKg], the IKM ontologies if [isIkm], from
 * [kgForm], the latter in [ikmLanguages] (e.g. "en, sv"; blank for the original language of each
 * archetype), with the definitions of OPTs if [isIkmOptDefinitions]; the RM attributes not
 * constrained generated in the SPLASH web templates ([swtRmAttributes]). The defaults are those of
 * the outputs ([ExportOutput.defaults], [ReportOutput.defaults]).
 */
data class OutputSettings(
    val exports: Set<ExportOutput> = ExportOutput.defaults,
    val exportCoding: ExportCoding = ExportCoding.ORIGINAL,
    val reports: Set<ReportOutput> = ReportOutput.defaults,
    val isSimpleKg: Boolean = true,
    val isIkm: Boolean = false,
    val kgForm: KgSourceForm = KgSourceForm.DIFFERENTIAL,
    val ikmLanguages: String = "",
    val isIkmOptDefinitions: Boolean = false,
    val swtRmAttributes: SwtRmAttributes = SwtRmAttributes.MANDATORY
) {
    /** These settings as the JSON of the config file. */
    fun toJson(): JsonObject = JsonObject(linkedMapOf(
        EXPORTS to JsonArray(ExportOutput.entries.filter { it -> it in exports }.map { it -> JsonPrimitive(jsonName(it)) }),
        EXPORT_CODING to JsonPrimitive(jsonName(exportCoding)),
        REPORTS to JsonArray(ReportOutput.entries.filter { it -> it in reports }.map { it -> JsonPrimitive(jsonName(it)) }),
        KG_SIMPLE to JsonPrimitive(isSimpleKg),
        KG_IKM to JsonPrimitive(isIkm),
        KG_FORM to JsonPrimitive(jsonName(kgForm)),
        IKM_LANGUAGES to JsonPrimitive(ikmLanguages),
        IKM_OPT_DEFINITIONS to JsonPrimitive(isIkmOptDefinitions),
        SWT_RM_ATTRIBUTES to JsonPrimitive(jsonName(swtRmAttributes))
    ))

    companion object {
        const val EXPORTS: String = SplashConfig.Outputs.EXPORTS
        const val EXPORT_CODING: String = SplashConfig.Outputs.EXPORT_CODING
        const val REPORTS: String = SplashConfig.Outputs.REPORTS
        const val KG_SIMPLE: String = SplashConfig.Outputs.KG_SIMPLE
        const val KG_IKM: String = SplashConfig.Outputs.KG_IKM
        const val KG_FORM: String = SplashConfig.Outputs.KG_FORM
        const val IKM_LANGUAGES: String = SplashConfig.Outputs.IKM_LANGUAGES
        const val IKM_OPT_DEFINITIONS: String = SplashConfig.Outputs.IKM_OPT_DEFINITIONS
        const val SWT_RM_ATTRIBUTES: String = SplashConfig.Outputs.SWT_RM_ATTRIBUTES

        /**
         * The settings of the JSON [json] of the config file, leniently: the members missing or
         * not valid have their defaults, and the names of outputs not known are ignored.
         */
        fun fromJson(json: JsonObject): OutputSettings {
            val defaults = OutputSettings()
            fun string(key: String): String? = (json[key] as? JsonPrimitive)?.takeIf { it -> it.isString }?.content
            fun boolean(key: String): Boolean? = (json[key] as? JsonPrimitive)?.booleanOrNull
            fun names(key: String): List<String>? = (json[key] as? JsonArray)?.mapNotNull { it -> (it as? JsonPrimitive)?.content }
            fun <T : Enum<T>> valueOf(values: List<T>, name: String?): T? = values.firstOrNull { it -> jsonName(it) == name }
            return OutputSettings(
                exports = names(EXPORTS)?.mapNotNull { it -> valueOf(ExportOutput.entries, it) }?.toSet() ?: defaults.exports,
                exportCoding = valueOf(ExportCoding.entries, string(EXPORT_CODING)) ?: defaults.exportCoding,
                reports = names(REPORTS)?.mapNotNull { it -> valueOf(ReportOutput.entries, it) }?.toSet() ?: defaults.reports,
                isSimpleKg = boolean(KG_SIMPLE) ?: defaults.isSimpleKg,
                isIkm = boolean(KG_IKM) ?: defaults.isIkm,
                kgForm = valueOf(KgSourceForm.entries, string(KG_FORM)) ?: defaults.kgForm,
                ikmLanguages = string(IKM_LANGUAGES) ?: defaults.ikmLanguages,
                isIkmOptDefinitions = boolean(IKM_OPT_DEFINITIONS) ?: defaults.isIkmOptDefinitions,
                swtRmAttributes = valueOf(SwtRmAttributes.entries, string(SWT_RM_ATTRIBUTES)) ?: defaults.swtRmAttributes
            )
        }

        /** The name of [value] in the config file, e.g. `json_opt_rm`. */
        fun jsonName(value: Enum<*>): String = value.name.lowercase()
    }
}
