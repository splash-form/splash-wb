package org.splashform.bmmWorkbench

import org.splashform.bmmModel.metaModel.metaClass.BmmClass
import org.splashform.bmmModel.metaModel.model.BmmModel

/**
 * Search of the classes of BMM models by name, ignoring case.
 */

/** The classes of [models], each once (a class can be in more than one model), sorted by name (ignoring case). */
fun allClasses(models: Collection<BmmModel>): List<BmmClass> =
    models.flatMap { it -> it.classDefinitions.values }
        .distinctBy { it -> it.classPath }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it -> it.name })

/**
 * The classes of [classes] (sorted by name) whose names contain [text]: first those starting
 * with it, then the others; at most [limit]. None if [text] is blank.
 */
fun matchingClasses(classes: List<BmmClass>, text: String, limit: Int = MAX_MATCHES): List<BmmClass> {
    val key = text.trim()
    return when {
        key.isEmpty() -> emptyList()
        else -> {
            val (starting, containing) = classes
                .filter { it -> it.name.contains(key, ignoreCase = true) }
                .partition { it -> it.name.startsWith(key, ignoreCase = true) }
            (starting + containing).take(limit)
        }
    }
}

/** The (first) class of [classes] named [text]; null if none. */
fun classNamed(classes: List<BmmClass>, text: String): BmmClass? =
    classes.firstOrNull { it -> it.name.equals(text.trim(), ignoreCase = true) }

private const val MAX_MATCHES: Int = 200
