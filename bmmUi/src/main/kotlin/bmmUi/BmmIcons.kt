package org.splashform.bmmUi

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import org.splashform.bmmModel.metaModel.feature.BmmFeature
import org.splashform.bmmModel.metaModel.metaClass.BmmEntity
import org.splashform.bmmModel.metaModel.model.BmmModel
import org.splashform.bmmModel.metaModel.model.BmmPackage
import org.splashform.workbenchUi.SvgIcons
import java.util.concurrent.ConcurrentHashMap

/**
 * The icons of BMM elements, in resources `icons/bmm`. The icon of a class or feature is named
 * after its `entityCategory`, e.g. "BmmClass-abstract" or "BmmProperty-single_optional": a meta-
 * type, then axes, separated by '-'. As the meta-type is that of the element's class (e.g.
 * BmmSimpleClass, BmmUnitaryProperty), and not all combinations of axes have an icon, the icon
 * used is the first that exists of (see [candidateNames]): the category with its meta-type
 * replaced by each of the meta-type's ancestors in turn, then the same with fewer axes.
 */
object BmmIcons {

    private val icons: SvgIcons = SvgIcons("icons/bmm")

    /** Icon name resolved for each (category, meta-type); "" if none. */
    private val resolved: MutableMap<Pair<String, Class<*>>, String> = ConcurrentHashMap()

    /** The icon of [element] (a model, package, class or feature); null if none. */
    @Composable
    fun painter(element: Any): Painter? = iconName(element)?.let { it -> icons.painter(it) }

    /**
     * The icon of a property that is single or [isMultiple], and [isMandatory] or optional (e.g. of
     * a constraint on a property, in an archetype); null if none.
     */
    @Composable
    fun propertyPainter(isMultiple: Boolean, isMandatory: Boolean): Painter? =
        icons.painter("$PROPERTY_ICON-${if (isMultiple) "multiple" else "single"}_${if (isMandatory) "mandatory" else "optional"}")

    /** The name of the icon of [element]; null if it has none. */
    fun iconName(element: Any): String? =
        when (element) {
            is BmmModel -> MODEL_ICON
            is BmmPackage -> PACKAGE_ICON
            is BmmEntity -> resolve(element.entityCategory, element::class.java)
            is BmmFeature -> resolve(element.entityCategory, element::class.java)
            else -> null
        }

    private fun resolve(category: String, metaType: Class<*>): String? =
        resolved.getOrPut(category to metaType) {
            candidateNames(category, metaType).firstOrNull { it -> icons.has(it) } ?: ""
        }.ifEmpty { null }

    /**
     * Names of icons for [category] of an element of [metaType], best first: with all the axes
     * of [category], the meta-type of [category] then the names of the ancestor classes of
     * [metaType] (only BMM meta-types); then the same with the last axis dropped; and so on.
     */
    fun candidateNames(category: String, metaType: Class<*>): List<String> {
        val parts = category.split(BmmEntity.ENTITY_CATEGORY_AXIS_DELIMITER)
        val axes = parts.drop(1)
        val metaTypeNames = (listOf(parts.first()) +
            generateSequence(metaType) { it -> it.superclass }.map { it -> it.simpleName }.filter { it -> it.startsWith(BMM_PREFIX) })
            .distinct()
        return (axes.size downTo 0).flatMap { count ->
            val suffix = axes.take(count).joinToString("") { it -> "${BmmEntity.ENTITY_CATEGORY_AXIS_DELIMITER}$it" }
            metaTypeNames.map { it -> it + suffix }
        }
    }

    private const val MODEL_ICON: String = "BmmModel"
    private const val PACKAGE_ICON: String = "BmmPackage"
    private const val PROPERTY_ICON: String = "BmmProperty"
    private const val BMM_PREFIX: String = "Bmm"
}
