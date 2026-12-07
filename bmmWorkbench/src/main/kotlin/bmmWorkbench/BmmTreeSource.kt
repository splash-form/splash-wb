package org.splashform.bmmWorkbench

import org.splashform.bmmModel.metaModel.metaClass.BmmClass
import org.splashform.bmmModel.metaModel.model.BmmModel
import org.splashform.bmmModel.metaModel.model.BmmPackage
import org.splashform.bmmModel.metaModel.model.BmmPackageContainer
import org.splashform.workbenchUi.TreeItem
import org.splashform.workbenchUi.TreeSource

/** Tree of the BMM [models] loaded: each model, its packages (nested), and their classes. */
class BmmTreeSource(models: List<BmmModel>) : TreeSource {

    val models: List<BmmModel> = models

    override fun roots(): List<TreeItem> =
        models.sortedBy { it -> it.modelId }.map { it ->
            TreeItem(id = it.modelId, label = it.modelId, kind = MODEL_KIND, hasChildren = it.packages.isNotEmpty(), payload = it)
        }

    override fun children(item: TreeItem): List<TreeItem> =
        when (val payload = item.payload) {
            is BmmModel -> packageItems(item.id, payload)
            is BmmPackage -> packageItems(item.id, payload) + classItems(item.id, payload)
            else -> emptyList()
        }

    // ---- Implementation ----

    private fun packageItems(parentId: String, container: BmmPackageContainer): List<TreeItem> =
        container.packages.values.sortedBy { it -> it.name }.map { it ->
            TreeItem(
                id = "$parentId$ID_SEPARATOR${it.name}",
                label = it.name,
                kind = PACKAGE_KIND,
                hasChildren = it.packages.isNotEmpty() || it.classes.isNotEmpty(),
                payload = it
            )
        }

    private fun classItems(parentId: String, bmmPackage: BmmPackage): List<TreeItem> =
        bmmPackage.classes.sortedBy { it -> it.name }.map { it ->
            TreeItem(id = "$parentId$ID_SEPARATOR${it.name}", label = it.name, kind = classKind(it), payload = it)
        }

    private fun classKind(bmmClass: BmmClass): String =
        when {
            bmmClass.isAbstract -> ABSTRACT_CLASS_KIND
            else -> CLASS_KIND
        }

    companion object {
        const val ID_SEPARATOR: String = "/"
        private const val MODEL_KIND: String = "model"
        private const val PACKAGE_KIND: String = "pkg"
        private const val CLASS_KIND: String = "class"
        private const val ABSTRACT_CLASS_KIND: String = "abstract"
    }
}
