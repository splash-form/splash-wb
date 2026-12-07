package org.splashform.terminologyUi

import org.splashform.terminology.TerminologyAccess

/**
 * A resource found by a search ([KnowledgeSearch]): [label] what was found (e.g. a code, a
 * concept's rubric, a unit), [detail] where, [resource] the resource it is in, and [rowKey] its
 * row in the view of the resource (see [KnowledgeView]), if any.
 */
class KnowledgeHit(label: String, detail: String, resource: KnowledgeResource, rowKey: String?) {

    val label: String = label

    val detail: String = detail

    val resource: KnowledgeResource = resource

    val rowKey: String? = rowKey

    override fun toString(): String = "$label ($detail)"
}

/**
 * A search of the knowledge resources of [access], ignoring case: the code systems (namespace,
 * description) and their aliases, the code sets (id), their codes (code, description), the
 * concepts of the terminologies (id, rubric in [language], else `en`), the value sets (id), the
 * properties (name) and the units (symbol, name, UCUM code). At most [MAX_HITS] are found.
 */
class KnowledgeSearch(access: TerminologyAccess, language: String?) {

    companion object {
        const val MAX_HITS: Int = 100

        /** The keys of the rows of the views (see [KnowledgeView]). */
        fun propertyRowKey(propertyId: String): String = "property/$propertyId"

        fun unitRowKey(propertyId: String, symbol: String): String = "unit/$propertyId/$symbol"
    }

    val access: TerminologyAccess = access

    val language: String? = language

    /** The resources and rows matching [text], at most [MAX_HITS]. */
    fun find(text: String): List<KnowledgeHit> {
        val query = text.trim()
        if (query.isEmpty())
            return emptyList()
        fun matches(value: String?): Boolean = value != null && value.contains(query, ignoreCase = true)
        val hits = mutableListOf<KnowledgeHit>()
        fun add(hit: KnowledgeHit): Boolean {
            hits.add(hit)
            return hits.size < MAX_HITS
        }
        val repository = access.terminologies
        run search@{
            repository.codeSystems.filter { it -> matches(it.namespace) || matches(it.description) }.forEach { it ->
                if (!add(KnowledgeHit(it.namespace, "code system: ${it.description}", KnowledgeResource.CodeSystems, it.namespace))) return@search
            }
            repository.aliases.filter { it -> matches(it.alias) }.forEach { it ->
                if (!add(KnowledgeHit(it.alias, "alias of ${it.namespace}", KnowledgeResource.CodeSystems, it.namespace))) return@search
            }
            repository.issuers.forEach { issuer ->
                repository.codeSets(issuer).values.forEach { codeSet ->
                    val resource = KnowledgeResource.CodeSet(issuer, codeSet.id)
                    if (matches(codeSet.id) && !add(KnowledgeHit(codeSet.id, "code set of $issuer", resource, null))) return@search
                    codeSet.codes.filter { (code, description) -> matches(code) || matches(description) }.forEach { (code, description) ->
                        if (!add(KnowledgeHit(listOf(code, description).filter { it -> it.isNotEmpty() }.joinToString(" - "), resource.title, resource, code))) return@search
                    }
                }
                val terminology = repository.terminology(issuer) ?: return@forEach
                val shown = KnowledgeState.shownLanguage(terminology, language)
                val terminologyResource = KnowledgeResource.Terminology(issuer)
                terminology.conceptIds.forEach { id ->
                    val rubric = shown?.let { it -> terminology.rubric(id, it) }
                    if ((matches(id) || matches(rubric)) && !add(KnowledgeHit("$id - ${rubric.orEmpty()}", terminologyResource.title, terminologyResource, id))) return@search
                }
                terminology.valueSets.keys.filter { it -> matches(it) }.forEach { it ->
                    if (!add(KnowledgeHit(it, "value set of $issuer", KnowledgeResource.ValueSet(issuer, it), null))) return@search
                }
            }
            val units = access.units
            units.properties.forEach { property ->
                if (matches(property.name) && !add(KnowledgeHit(property.name, "property", KnowledgeResource.PropertyUnits, propertyRowKey(property.id)))) return@search
                units.unitsOf(property).filter { it -> matches(it.symbol) || matches(it.name) || matches(it.ucum) }.forEach { it ->
                    if (!add(KnowledgeHit("${it.symbol} - ${it.name}", "unit of ${property.name}", KnowledgeResource.PropertyUnits, unitRowKey(property.id, it.symbol)))) return@search
                }
            }
        }
        return hits
    }
}
