package org.splashform.bmmUi

import org.splashform.bmmModel.definitions.BmmSyntaxDefinitions
import org.splashform.bmmModel.metaModel.feature.BmmProperty
import org.splashform.bmmModel.metaModel.metaClass.BmmClass
import org.splashform.bmmModel.metaModel.type.BmmModelType
import org.splashform.bmmModel.metaModel.type.BmmType
import org.splashform.workbenchUi.TreeItem
import org.splashform.workbenchUi.TreeSource

// ---- Closure ----

/**
 * A node of the closure tree of a class (see [ClosureTreeSource]). [branch] is the classes from
 * the root down to the node, and [depth] the number of properties on the way.
 */
sealed class ClosureNode {
    abstract val branch: List<BmmClass>
    abstract val depth: Int
}

/**
 * A class of the closure: the root class, or the class of the type [bmmType] of the property
 * above, i.e. the class of its effective type (e.g. ITEM for List<ITEM>); null if that type has
 * no class (e.g. a formal generic parameter). [isRepeat] is true if [bmmClass] is already above
 * it on its branch, which is then not followed further.
 */
data class ClosureClass(
    val bmmClass: BmmClass?,
    val bmmType: BmmType?,
    val isRepeat: Boolean,
    override val branch: List<BmmClass>,
    override val depth: Int
) : ClosureNode()

/** A property of the flat form of the class above. */
data class ClosureProperty(
    val property: BmmProperty,
    override val branch: List<BmmClass>,
    override val depth: Int
) : ClosureNode()

/**
 * The closure of a class under its properties, as a tree: the class at the root; under each
 * class, the properties of its flat form; under each property, its type (as the class of its
 * effective type); and so on, down to [maxDepth] properties. A branch ends at a class already
 * on it (e.g. ITEM_TREE.items -> ITEM -> ... -> CLUSTER.items -> ITEM), shown as a repeat.
 * The tree can be very large, so is only built as it is expanded.
 */
class ClosureTreeSource(bmmClass: BmmClass, maxDepth: Int = MAX_CLOSURE_DEPTH) : TreeSource {

    val bmmClass: BmmClass = bmmClass

    val maxDepth: Int = maxDepth

    override fun roots(): List<TreeItem> =
        listOf(classItem("", ClosureClass(bmmClass, null, false, listOf(bmmClass), 0)))

    override fun children(item: TreeItem): List<TreeItem> =
        when (val node = item.payload) {
            is ClosureClass -> node.bmmClass?.let { it -> properties(it) }.orEmpty().map { it ->
                propertyItem(item.id, ClosureProperty(it, node.branch, node.depth + 1))
            }
            is ClosureProperty -> {
                val cls = (node.property.bmmType.effectiveType as? BmmModelType)?.definingClass
                val isRepeat = cls != null && node.branch.any { it -> it.classPath == cls.classPath }
                val branch = if (cls == null || isRepeat) node.branch else node.branch + cls
                listOf(classItem(item.id, ClosureClass(cls, node.property.bmmType, isRepeat, branch, node.depth)))
            }
            else -> emptyList()
        }

    // ---- Implementation ----

    private fun properties(cls: BmmClass): List<BmmProperty> =
        cls.asFlatProperties().features.values.filterIsInstance<BmmProperty>()

    private fun classItem(parentId: String, node: ClosureClass): TreeItem {
        val cls = node.bmmClass
        val label = (node.bmmType?.typeSignature ?: cls?.name.orEmpty()) + if (node.isRepeat) REPEAT_MARK else ""
        val hasChildren = cls != null && !node.isRepeat && node.depth < maxDepth && properties(cls).isNotEmpty()
        return TreeItem("$parentId$ID_SEPARATOR${CLASS_ID_PREFIX}${cls?.name ?: label}", label, cls?.let { it -> classKind(it) }.orEmpty(), hasChildren, node)
    }

    private fun propertyItem(parentId: String, node: ClosureProperty): TreeItem =
        TreeItem("$parentId$ID_SEPARATOR${node.property.name}", node.property.name, "", true, node)

    companion object {
        const val MAX_CLOSURE_DEPTH: Int = 5
        private const val ID_SEPARATOR: String = "/"
        private const val CLASS_ID_PREFIX: String = ":"
        /** Appended to the label of a class already on its branch. */
        const val REPEAT_MARK: String = "  \u21BA"
    }
}

/** Kind of [bmmClass] shown in trees: "abstract", or its meta-type (e.g. "class", "enumeration"). */
fun classKind(bmmClass: BmmClass): String =
    when {
        bmmClass.isAbstract -> BmmSyntaxDefinitions.SYM_ABSTRACT
        else -> bmmClass.metaTypeName
    }
