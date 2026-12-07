package org.splashform.bmmWorkbench

import org.splashform.bmmCompiler.BmmEnv
import org.splashform.bmmRepository.BmmRepositoryModelDescriptor
import org.splashform.bmmModel.definitions.BmmSyntaxDefinitions
import org.splashform.bmmModel.metaModel.feature.BmmAbstractProperty
import org.splashform.bmmModel.metaModel.feature.BmmFeature
import org.splashform.bmmModel.metaModel.feature.BmmProcedure
import org.splashform.bmmModel.metaModel.feature.BmmProperty
import org.splashform.bmmModel.metaModel.feature.BmmRoutine
import org.splashform.bmmModel.metaModel.feature.BmmTaggedExpression
import org.splashform.bmmModel.metaModel.metaClass.BmmClass
import org.splashform.bmmModel.metaModel.metaClass.BmmEnumeration
import org.splashform.bmmModel.metaModel.model.BmmModel
import org.splashform.bmmModel.metaModel.model.BmmPackage
import org.splashform.bmmModel.metaModel.model.BmmPackageContainer
import org.splashform.bmmModel.metaModel.type.BmmModelType
import org.splashform.bmmModel.metaModel.type.BmmType
import org.splashform.bmmUi.classKind
import org.splashform.grammarUtils.LogLevel
import org.splashform.grammarUtils.logger.CompileStatus
import org.splashform.workbenchUi.IconBadge
import org.splashform.workbenchUi.TreeItem
import org.splashform.workbenchUi.TreeSource
import java.io.File
import java.io.IOException

/**
 * The data shown in the views of a class (see [ClassPage]), independent of the UI: the features
 * of its flat form with the class each comes from, its closure under its properties, and its
 * ancestor and descendant trees.
 */

// ---- Flat features and properties ----

/** A feature of the flat form of a class, and the class (itself or an ancestor) it is declared in. */
data class FlatFeatureRow(val fromClass: BmmClass, val feature: BmmFeature)

/** The features of the flat form of [bmmClass], in the order of the flat form, with the class each is declared in. */
fun flatFeatureRows(bmmClass: BmmClass): List<FlatFeatureRow> =
    withDeclaringClasses(bmmClass, bmmClass.asFlat().features.values)

/** The properties of the flat form of [bmmClass], with the class each is declared in. */
fun flatPropertyRows(bmmClass: BmmClass): List<FlatFeatureRow> =
    withDeclaringClasses(bmmClass, bmmClass.asFlatProperties().features.values.filterIsInstance<BmmProperty>())

/**
 * [features] (of the flat form of [bmmClass]), each with the class declaring it: the flat form
 * holds the very feature objects of the classes declaring them, so that class is the one among
 * [bmmClass] and its ancestors whose own features include the object; [bmmClass] if none does.
 */
private fun withDeclaringClasses(bmmClass: BmmClass, features: Collection<BmmFeature>): List<FlatFeatureRow> {
    val candidates = listOf(bmmClass) + bmmClass.ancestorsGraph().allAncestors
    val ownFeatures = candidates.associateWith { it -> it.features.values.toList() }
    return features.map { feature ->
        val declaring = candidates.firstOrNull { it -> ownFeatures.getValue(it).any { own -> own === feature } } ?: bmmClass
        FlatFeatureRow(declaring, feature)
    }
}

// ---- Invariants ----

/** An [invariant] of a class, and the class (itself or an ancestor) it is declared in. */
data class InvariantRow(val fromClass: BmmClass, val invariant: BmmTaggedExpression) {

    /** The expression of [invariant] as written (on one line), else as built. */
    val expressionText: String
        get() = invariant.sourceText.ifEmpty { invariant.expression.toString() }.split(WHITESPACE).joinToString(" ")
}

/** The invariants declared in [bmmClass]. */
fun ownInvariantRows(bmmClass: BmmClass): List<InvariantRow> =
    bmmClass.invariants.values.map { it -> InvariantRow(bmmClass, it) }

/**
 * The invariants of the flat form of [bmmClass]: its own, then those of its ancestors, nearest
 * first. An invariant redeclared (with the same name) in a descendant appears once, from the
 * descendant.
 */
fun flatInvariantRows(bmmClass: BmmClass): List<InvariantRow> =
    (listOf(bmmClass) + bmmClass.ancestorsGraph().allAncestors)
        .flatMap { it -> ownInvariantRows(it) }
        .distinctBy { it -> it.invariant.name }

private val WHITESPACE: Regex = Regex("\\s+")

// ---- Enumeration values ----

/**
 * An item of an enumeration: its symbolic [name], its [value] (literal form), the [type] of the
 * value, and its [description].
 */
data class EnumerationValueRow(val name: String, val value: String, val type: String, val description: String) {

    /** [value] as shown: quoted if a string. */
    val displayValue: String
        get() = if (type == STRING_TYPE_NAME) "\"$value\"" else value
}

/** The values of [enumeration], in declaration order. */
fun enumerationValueRows(enumeration: BmmEnumeration): List<EnumerationValueRow> =
    enumeration.values.mapNotNull { it ->
        enumeration.primitiveValue(it)?.let { value ->
            EnumerationValueRow(it.name, value.valueLiteral, value.bmmType.typeName, displayText(it.documentation))
        }
    }

private const val STRING_TYPE_NAME: String = "String"

// ---- Feature signatures ----

/** True if [feature] is abstract: an abstract property, or an abstract routine (shown in italics). */
fun isAbstractFeature(feature: BmmFeature): Boolean =
    feature is BmmAbstractProperty || feature is BmmRoutine && feature.isAbstract

/** The name of [feature], with its parameters if a routine with any: 'name' or 'name(p: T, ...)'. */
fun featureName(feature: BmmFeature): String =
    when {
        feature is BmmRoutine && feature.parameters.isNotEmpty() ->
            "${feature.name}(${feature.parameters.values.joinToString(", ") { it -> "${it.name}${BmmSyntaxDefinitions.TYPE_DELIMITER} ${typeText(it.bmmType)}" }})"
        else -> feature.name
    }

/**
 * [featureName] in parts: the names of the parameters of a routine as argument names, their
 * types in [classNameParts], the rest as plain parts.
 */
fun featureNameParts(feature: BmmFeature): List<ClassNamePart> =
    when {
        feature is BmmRoutine && feature.parameters.isNotEmpty() -> {
            val parameters = feature.parameters.values.toList()
            listOf(ClassNamePart("${feature.name}(")) +
                parameters.flatMapIndexed { index, parameter ->
                    val separator = if (index > 0) listOf(ClassNamePart(", ")) else emptyList()
                    separator +
                        ClassNamePart(parameter.name, isArgumentName = true) +
                        ClassNamePart("${BmmSyntaxDefinitions.TYPE_DELIMITER} ") +
                        typeParts(parameter.bmmType)
                } +
                ClassNamePart(")")
        }
        else -> listOf(ClassNamePart(feature.name))
    }

/** The type of [feature] (see [typeText]), e.g. 'List<ITEM>' or 'T'; empty for a procedure. */
fun featureType(feature: BmmFeature): String =
    when (feature) {
        is BmmProcedure -> ""
        else -> typeText(feature.bmmType)
    }

/** The object multiplicity of [feature], e.g. '0..*'; empty for a procedure. */
fun featureMultiplicity(feature: BmmFeature): String =
    when (feature) {
        is BmmProcedure -> ""
        else -> feature.objectMultiplicity.toString()
    }

/** [featureType] in [classNameParts]; none for a procedure. */
fun featureTypeParts(feature: BmmFeature): List<ClassNamePart> =
    when (feature) {
        is BmmProcedure -> emptyList()
        else -> typeParts(feature.bmmType)
    }

/**
 * The signature of [bmmType] as declared, e.g. 'List<ITEM>': a generic parameter by its name only,
 * e.g. 'T', not 'T:Ordered' (its constraint is part of the class declaration). The same text as
 * [typeParts].
 */
fun typeText(bmmType: BmmType): String = bmmType.typeSignatureAssociatedClass { it -> it.name }

/** The signature of [bmmType] (e.g. 'List<ITEM>') in [classNameParts]. */
fun typeParts(bmmType: BmmType): List<ClassNamePart> =
    classNameParts { format -> bmmType.typeSignatureAssociatedClass(format) }

/**
 * A part of a text naming classes: [text], which names [bmmClass] if it is set, or is the name
 * of an argument of a routine if [isArgumentName].
 */
data class ClassNamePart(val text: String, val bmmClass: BmmClass? = null, val isArgumentName: Boolean = false)

/**
 * The text made by [signature] (e.g. [BmmType.typeSignatureAssociatedClass]), given the function
 * formatting a class it names, as parts: each class named in it, and the plain text between.
 */
fun classNameParts(signature: ((BmmClass) -> String) -> String): List<ClassNamePart> {
    val classes = mutableListOf<BmmClass>()
    val text = signature { it ->
        classes.add(it)
        "$PART_MARK${classes.size - 1}$PART_MARK"
    }
    // the text between marks alternates: plain text, then the index of a class
    return text.split(PART_MARK).mapIndexedNotNull { index, piece ->
        when {
            index % 2 == 1 -> classes[piece.toInt()].let { it -> ClassNamePart(it.name, it) }
            piece.isEmpty() -> null
            else -> ClassNamePart(piece)
        }
    }
}

private const val PART_MARK: Char = '\u0000'

/**
 * The classes named in [bmmType], in the order they appear, without duplicates: e.g. List and
 * DV_TEXT for List<DV_TEXT>. Formal generic parameters and built-in types name none.
 */
fun typeClasses(bmmType: BmmType): List<BmmClass> {
    val result = mutableListOf<BmmClass>()
    bmmType.typeSignatureAssociatedClass { it ->
        result.add(it)
        it.name
    }
    return result.distinctBy { it -> it.classPath }
}

// ---- Inheritance ----

/**
 * Tree of the ancestors of a class: the class at the root, and the parents of each class as its
 * children, up to Any. A class inherited by more than one route appears under each.
 */
class AncestorsTreeSource(bmmClass: BmmClass) : TreeSource {

    val bmmClass: BmmClass = bmmClass

    /** The type through which the class of each node below the root is inherited, by node id. */
    private val types: MutableMap<String, BmmModelType> = mutableMapOf()

    /** The type through which the class of [item] is inherited (e.g. 'CLUSTER<ITEM>'); null for the root. */
    fun type(item: TreeItem): BmmModelType? = types[item.id]

    override fun roots(): List<TreeItem> = listOf(classItem("", bmmClass.name, bmmClass))

    override fun children(item: TreeItem): List<TreeItem> =
        when (val payload = item.payload) {
            is BmmClass -> payload.inheritanceParents.entries.sortedBy { it -> it.key }.map { (typeName, type) ->
                classItem(item.id, typeName, type.definingClass).also { it -> types[it.id] = type }
            }
            else -> emptyList()
        }

    private fun classItem(parentId: String, label: String, cls: BmmClass): TreeItem =
        TreeItem("$parentId/$label", label, classKind(cls), cls.inheritanceParents.isNotEmpty(), cls)
}

/**
 * Tree of the descendants of a class: the class at the root, and the immediate descendants of
 * each class as its children. A class inheriting by more than one route appears under each.
 */
class DescendantsTreeSource(bmmClass: BmmClass) : TreeSource {

    val bmmClass: BmmClass = bmmClass

    override fun roots(): List<TreeItem> = listOf(classItem("", bmmClass))

    override fun children(item: TreeItem): List<TreeItem> =
        when (val payload = item.payload) {
            is BmmClass -> payload.immediateDescendants.sortedBy { it -> it.name }.map { it -> classItem(item.id, it) }
            else -> emptyList()
        }

    private fun classItem(parentId: String, cls: BmmClass): TreeItem =
        TreeItem("$parentId/${cls.name}", cls.name, classKind(cls), cls.immediateDescendants.isNotEmpty(), cls)
}

/**
 * [documentation] as text to display: without the block comment markers the BMML parser puts in
 * (see [BmmSyntaxDefinitions.BLOCK_COMMENT_MARKER]), and without leading and trailing blank lines.
 */
fun displayText(documentation: String): String =
    documentation.replace(BmmSyntaxDefinitions.BLOCK_COMMENT_MARKER, "").trim()

/** The first paragraph of [text] (Markdown), i.e. up to the first blank line. */
fun firstParagraph(text: String): String =
    text.lineSequence().takeWhile { it -> it.isNotBlank() }.joinToString("\n") { it -> it.trim() }

// ---- Source ----

/** The BMML source of a class: its text, or why there is none. */
sealed class ClassSource {

    data class Text(val path: String, val text: String) : ClassSource()

    data class None(val reason: String) : ClassSource()
}

/**
 * The BMML source of [bmmClass]: the text of the file it was read from (whole, as a file declares
 * one class). Built-in classes (e.g. Boolean) are declared in BMML like any other.
 */
fun classSource(bmmClass: BmmClass): ClassSource {
    val file = File(bmmClass.sourceDescriptor.filePath)
    return when {
        !file.isFile -> ClassSource.None("Source file not found: ${file.path}")
        else -> try {
            ClassSource.Text(file.path, file.readText())
        } catch (e: IOException) {
            ClassSource.None("Cannot read ${file.path}: ${e.message}")
        }
    }
}

/**
 * The models of all the repositories of the [BmmEnv] (those compiled; a class is in those of its
 * own repository only, so finding it there finds its repository).
 */
private fun repositoryModels(): List<BmmRepositoryModelDescriptor> =
    BmmEnv.bmmRepositories.values.flatMap { it -> it.items.values }

/**
 * The models of the repository of [bmmClass] (the one whose models have it): other repositories
 * may have classes of the same paths (e.g. models of the same issuer).
 */
private fun ownRepositoryModels(bmmClass: BmmClass): List<BmmRepositoryModelDescriptor> =
    BmmEnv.bmmRepositories.values
        .firstOrNull { repository -> repository.items.values.any { item -> item.model.classDefinitions.values.any { it -> it === bmmClass } } }
        ?.items?.values?.toList()
        ?: emptyList()

/**
 * The clients of [bmmClass]: the features of other classes (and its own) whose types refer to it
 * (see [BmmModel.clients]), each with its class, in the models that have [bmmClass], each once;
 * only properties if [propertiesOnly], and those of built-in classes only if [includeBuiltin].
 */
fun clientRows(bmmClass: BmmClass, propertiesOnly: Boolean, includeBuiltin: Boolean): List<FlatFeatureRow> =
    repositoryModels()
        .filter { item -> item.model.classDefinitions.values.any { it -> it === bmmClass } }
        .flatMap { item -> item.model.clients(bmmClass.name, propertiesOnly, includeBuiltin) }
        .distinctBy { it -> it.client.classPath to it.feature.name }
        .map { it -> FlatFeatureRow(it.client, it.feature) }

/**
 * The classes visible from [bmmClass]: those of the models that have it (their own classes, and
 * those they import), sorted by name.
 */
fun visibleClasses(bmmClass: BmmClass): List<BmmClass> =
    repositoryModels()
        .filter { item -> item.model.classDefinitions.values.any { it -> it === bmmClass } }
        .flatMap { item -> item.model.classDefinitions.values }
        .distinctBy { it -> it.name }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it -> it.name })

// ---- Validity ----

/**
 * A [status] reported by the compiler for a class, with the ids of the [models] whose compilation
 * reported it, in the order of the models.
 */
data class ClassStatus(val status: CompileStatus, val models: List<String>) {
    val level: LogLevel
        get() = status.level

    /** The models, as a suffix of the text of the status. */
    val modelsText: String
        get() = "[${if (models.size == 1) "model" else "models"} ${models.joinToString(", ")}]"

    override fun toString(): String = "[${level.name}] $status $modelsText"
}

/**
 * The errors and warnings reported by the compiler for [bmmClass], in the order reported, each
 * once, with the models that reported it: those recorded under its name by the error reporter of
 * each model of its repository that has a class of its path. Each model compiles its own instance of each class it
 * includes, and a class may be in error in some models only (e.g. a type it refers to is not in
 * all the models that include it), while the class shown is the instance of one of them.
 */
fun classStatuses(bmmClass: BmmClass): List<ClassStatus> =
    ownRepositoryModels(bmmClass)
        .filter { item -> item.model.classDefinitions.values.any { it -> it.classPath == bmmClass.classPath } }
        .flatMap { item -> item.errorReporter.statusListForPath(bmmClass.name).map { it -> it to item.model.modelId } }
        .groupBy({ it -> it.first }, { it -> it.second })
        .map { (status, models) -> ClassStatus(status, models.distinct()) }

/**
 * The badge of the icon of each of [classes] that has errors or warnings (see [classStatuses]),
 * by class path: [IconBadge.ERROR] if it has any error, else [IconBadge.WARNING].
 */
fun classBadges(classes: List<BmmClass>): Map<String, IconBadge> =
    classes.mapNotNull { bmmClass ->
        val levels = classStatuses(bmmClass).map { it -> it.level }
        when {
            LogLevel.ERROR in levels -> bmmClass.classPath to IconBadge.ERROR
            LogLevel.WARN in levels -> bmmClass.classPath to IconBadge.WARNING
            else -> null
        }
    }.toMap()

/**
 * The badge of each package of [models], and of each model, that contains (at any depth) a class
 * with a badge in [classBadges]: the worst of the badges of those classes.
 */
fun containerBadges(models: List<BmmModel>, classBadges: Map<String, IconBadge>): Map<BmmPackageContainer, IconBadge> {
    val result = mutableMapOf<BmmPackageContainer, IconBadge>()
    fun badgeOf(container: BmmPackageContainer): IconBadge? {
        val classes = (container as? BmmPackage)?.classes.orEmpty().mapNotNull { it -> classBadges[it.classPath] }
        val packages = container.packages.values.mapNotNull { it -> badgeOf(it) }
        val badge = (classes + packages).minOrNull()
        badge?.let { it -> result[container] = it }
        return badge
    }
    models.forEach { it -> badgeOf(it) }
    return result
}
