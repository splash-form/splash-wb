package org.splashform.bmmUi

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import org.splashform.bmmModel.metaModel.metaClass.BmmClass
import org.splashform.workbenchUi.SvgIcons

/**
 * The icons of a reference model (e.g. of openEHR), whose BMM repository has the key [key] (e.g.
 * "openehr", "splash"; see `splash-wb.cfg.json`), published in [directory]
 * (`<repository>/resources/icons`, see [RmIcons.PUBLISHED_ICONS_PATH]), if it publishes some.
 */
data class RmIconSource(val key: String, val directory: File)

/**
 * The icons of the classes of reference models (e.g. OBSERVATION, DV_QUANTITY), as published
 * with each model in its BMM repository (see [RmIconSource]): SVGs named by class, in lower case,
 * in `light` (e.g. `light/observation.svg`), and their variants for dark themes in `dark` (e.g.
 * `dark/observation_dark.svg`; see [SvgIcons]). There are none in the tools: a model that
 * publishes none has the generic icons of the tools.
 *
 * A class with no icon of its own has that of its nearest ancestor that has one (e.g. ITEM_TREE
 * that of ITEM_STRUCTURE), other than Any. An icon can have a variant, e.g. for a slot or a
 * reference to an archetype (`cluster-slot.svg`; else `slot.svg`), or for the type of a generic
 * parameter (`dv_interval-dv_quantity.svg`); see [candidateNames].
 */
object RmIcons {

    /** Where a BMM repository publishes the icons of its models, relative to its root. */
    const val PUBLISHED_ICONS_PATH: String = "resources/icons"

    private val published: MutableMap<File, SvgIcons> = ConcurrentHashMap()

    /** The name of the icon resolved for each (source, class, parameter, variant); "" if none. */
    private val resolved: MutableMap<List<Any?>, Pair<SvgIcons?, String>> = ConcurrentHashMap()

    /**
     * The icon of [bmmClass] of the RM of [source], for an instance of type [typeName] if given
     * (e.g. DV_INTERVAL<DV_QUANTITY>), in [variant] if given (e.g. "slot", "reference"); null if
     * none.
     */
    @Composable
    fun painter(source: RmIconSource, bmmClass: BmmClass, typeName: String? = null, variant: String? = null): Painter? {
        val (icons, name) = resolved.getOrPut(listOf(source, bmmClass.name, typeName, variant)) {
            val icons = publishedIcons(source.directory)
            candidateNames(lineage(bmmClass), genericParameter(typeName), variant)
                .firstOrNull { it -> icons.has(it) }
                ?.let { it -> icons to it }
                ?: (null to "")
        }
        return icons?.painter(name)
    }

    /**
     * The names of the icons for a class with [lineage] (its name, then those of its ancestors,
     * nearest first), best first: with [variant], those of the classes with it (e.g.
     * `cluster-slot`), then [variant] alone, then as without it; else with the [parameter] of a
     * generic type for the class itself (e.g. `dv_interval-dv_quantity`), then those of the classes.
     */
    fun candidateNames(lineage: List<String>, parameter: String?, variant: String?): List<String> {
        val names = lineage.map { it -> it.lowercase() }
        val plain = listOfNotNull(parameter?.let { it -> "${names.first()}$VARIANT_DELIMITER${it.lowercase()}" }) + names
        return when (variant) {
            null -> plain
            else -> names.map { it -> "$it$VARIANT_DELIMITER$variant" } + variant + plain
        }
    }

    /** The name of [bmmClass], then those of its ancestors, nearest first (breadth first), other than Any. */
    fun lineage(bmmClass: BmmClass): List<String> {
        val result = linkedSetOf<String>()
        var level = listOf(bmmClass)
        while (level.isNotEmpty()) {
            level.forEach { it -> result.add(it.name) }
            level = level.flatMap { it -> it.inheritanceParents.values.map { type -> type.definingClass } }
                .filter { it -> it.name !in result && !it.name.equals(ANY_CLASS, ignoreCase = true) }
        }
        return result.toList()
    }

    /** The (first) generic parameter of [typeName], e.g. DV_QUANTITY of DV_INTERVAL<DV_QUANTITY>; null if none. */
    fun genericParameter(typeName: String?): String? =
        typeName?.substringAfter('<', "")?.substringBefore('>')?.substringBefore(',')?.trim()?.takeIf { it -> it.isNotEmpty() }

    private fun publishedIcons(directory: File): SvgIcons =
        published.getOrPut(directory) { SvgIcons("", File(directory, LIGHT_DIRECTORY), File(directory, DARK_DIRECTORY)) }

    private const val LIGHT_DIRECTORY: String = "light"
    private const val DARK_DIRECTORY: String = "dark"
    private const val VARIANT_DELIMITER: String = "-"
    private const val ANY_CLASS: String = "Any"
}
