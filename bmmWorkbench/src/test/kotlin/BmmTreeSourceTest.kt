import org.splashform.bmmModel.metaModel.metaClass.BmmClass
import org.splashform.bmmWorkbench.BmmTreeSource
import org.splashform.workbenchUi.TreeItem
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The tree of the models of the `openehr-bmm` repository (a sibling checkout under `~/openEHR`). */
class BmmTreeSourceTest {

    @Test
    fun treeReachesClasses() {
        val repoPath = File(System.getProperty("user.home"), "openEHR/openehr-bmm")
        val bmmModels = compileRepository(repoPath.absolutePath)
        val models = bmmModels.values.toList()
        val source = BmmTreeSource(models)

        val roots = source.roots()
        assertEquals(models.size, roots.size)

        val classItems = mutableListOf<TreeItem>()
        val ids = mutableSetOf<String>()
        fun visit(item: TreeItem) {
            assertTrue(ids.add(item.id), "duplicate tree item id ${item.id}")
            val children = source.children(item)
            assertEquals(item.hasChildren, children.isNotEmpty(), "hasChildren of ${item.id}")
            if (item.payload is BmmClass)
                classItems.add(item)
            children.forEach { it -> visit(it) }
        }
        roots.forEach { it -> visit(it) }

        val healthcare = models.single { it -> it.modelId.endsWith("healthcare") }
        val healthcareClasses = classItems.filter { it -> it.id.startsWith(healthcare.modelId) }
        assertTrue(healthcareClasses.isNotEmpty(), "no classes found under ${healthcare.modelId}")
        assertTrue(healthcareClasses.any { it -> it.label == "COMPOSITION" }, "COMPOSITION not found")
    }
}
