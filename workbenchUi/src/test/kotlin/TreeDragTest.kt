import androidx.compose.ui.geometry.Offset
import org.splashform.workbenchUi.TreeDrag
import org.splashform.workbenchUi.TreeDragAndDrop
import org.splashform.workbenchUi.TreeItem
import org.splashform.workbenchUi.TreeSource
import org.splashform.workbenchUi.TreeState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The drag of a node of a tree ([TreeDrag]): files dragged onto folders (not onto files), each
 * folder but the one of the file.
 */
class TreeDragTest {

    private val docs = TreeItem("docs", "docs", hasChildren = true)
    private val src = TreeItem("src", "src", hasChildren = true)
    private val readme = TreeItem("docs/readme", "readme", payload = "docs")
    private val main = TreeItem("src/main", "main", payload = "src")

    private val source = object : TreeSource {
        override fun roots(): List<TreeItem> = listOf(docs, src)
        override fun children(item: TreeItem): List<TreeItem> = if (item == docs) listOf(readme) else listOf(main)
    }

    private val drops = mutableListOf<Pair<String, String>>()
    private var refusalsAsked = 0

    private val dragAndDrop = object : TreeDragAndDrop {
        override fun canDrag(item: TreeItem): Boolean = !item.hasChildren
        override fun dropRefusal(item: TreeItem, target: TreeItem): String? {
            refusalsAsked++
            return when {
                !target.hasChildren -> "Not a folder"
                item.payload == target.id -> "In ${target.label} already"
                else -> null
            }
        }
        override fun dropLabel(item: TreeItem, target: TreeItem): String = "Move ${item.label} to ${target.label}"
        override fun drop(item: TreeItem, target: TreeItem) {
            drops.add(item.id to target.id)
        }
    }

    @Test
    fun onlyTheNodesThatCanBeDraggedAre() {
        val drag = TreeDrag(dragAndDrop)
        assertFalse(drag.start(docs, Offset.Zero))
        assertFalse(drag.isDragging)
        assertTrue(drag.start(readme, Offset.Zero))
        assertTrue(drag.isDragging)
        // over no node: its label
        assertEquals("readme", drag.label)
    }

    @Test
    fun dropOnANodeItCanBeDroppedOn() {
        val drag = TreeDrag(dragAndDrop)
        drag.start(readme, Offset.Zero)
        drag.moveTo(Offset(0f, 10f), src, 0)
        assertTrue(drag.canDrop)
        assertEquals("Move readme to src", drag.label)
        assertTrue(drag.drop())
        assertEquals(listOf("docs/readme" to "src"), drops)
        assertFalse(drag.isDragging)
    }

    @Test
    fun noDropOnANodeItCannotBeDroppedOn() {
        val drag = TreeDrag(dragAndDrop)
        drag.start(readme, Offset.Zero)
        drag.moveTo(Offset(0f, 10f), docs, 0)
        assertFalse(drag.canDrop)
        assertEquals("In docs already", drag.label)
        drag.moveTo(Offset(0f, 20f), main, 0)
        assertEquals("Not a folder", drag.label)
        assertFalse(drag.drop())
        assertTrue(drops.isEmpty())
    }

    @Test
    fun theNodeDraggedIsNotATarget() {
        val drag = TreeDrag(dragAndDrop)
        drag.start(readme, Offset.Zero)
        drag.moveTo(Offset(0f, 10f), readme, 0)
        assertNull(drag.target)
        assertFalse(drag.drop())
    }

    @Test
    fun theRefusalIsAskedOnlyWhenTheTargetChanges() {
        val drag = TreeDrag(dragAndDrop)
        drag.start(readme, Offset.Zero)
        drag.moveTo(Offset(0f, 10f), src, 0)
        drag.moveTo(Offset(0f, 11f), src, 10)
        drag.moveTo(Offset(0f, 12f), src, 20)
        assertEquals(1, refusalsAsked)
        drag.moveTo(Offset(0f, 30f), docs, 30)
        assertEquals(2, refusalsAsked)
        assertEquals(Offset(0f, 30f), drag.position)
    }

    @Test
    fun aCollapsedNodeIsExpandedOnceHoveredLongEnough() {
        val state = TreeState(source)
        val drag = TreeDrag(dragAndDrop)
        drag.start(readme, Offset.Zero)
        drag.moveTo(Offset(0f, 10f), src, 1000)
        assertFalse(drag.shouldExpand(state, 1000 + TreeDrag.HOVER_EXPAND_MS - 1))
        assertTrue(drag.shouldExpand(state, 1000 + TreeDrag.HOVER_EXPAND_MS))
        state.expand(src)
        assertFalse(drag.shouldExpand(state, 1000 + TreeDrag.HOVER_EXPAND_MS))
        // staying over it does not restart the time
        drag.moveTo(Offset(0f, 11f), docs, 5000)
        drag.moveTo(Offset(0f, 12f), docs, 5000 + TreeDrag.HOVER_EXPAND_MS)
        assertTrue(drag.shouldExpand(state, 5000 + TreeDrag.HOVER_EXPAND_MS))
    }

    @Test
    fun aCancelledDragDropsNothing() {
        val drag = TreeDrag(dragAndDrop)
        drag.start(readme, Offset.Zero)
        drag.moveTo(Offset(0f, 10f), src, 0)
        drag.cancel()
        assertFalse(drag.isDragging)
        assertNull(drag.label)
        assertFalse(drag.drop())
        assertTrue(drops.isEmpty())
    }
}
