import org.splashform.workbenchUi.TreeItem
import org.splashform.workbenchUi.TreeSource
import org.splashform.workbenchUi.TreeState
import kotlin.test.Test
import kotlin.test.assertEquals

/** A [TreeState] made from an earlier one keeps the nodes expanded that are still there. */
class TreeStateTest {

    @Test
    fun expansionIsKept() {
        val before = TreeState(PathSource(setOf("a", "a/x", "a/x/1", "b", "b/y")))
        before.expand(item("a"))
        before.expand(item("a/x"))
        before.expand(item("b"))
        before.expand(item("b/y"))

        // "b/y" is gone; "a/x" expanded again, below "a"
        val after = TreeState(PathSource(setOf("a", "a/x", "a/x/1", "b", "b/z")), before)
        assertEquals(setOf("a", "a/x", "b"), after.expanded.keys.toSet())
    }

    @Test
    fun expandAndCollapseByLevel() {
        val state = TreeState(PathSource(setOf("a", "a/x", "a/x/1", "a/x/1/i", "a/y", "b", "b/z")))
        assertEquals(listOf("a", "b"), shown(state))

        state.expandLevel()
        assertEquals(setOf("a", "b"), state.expanded.keys.toSet())
        state.expandLevel()
        assertEquals(setOf("a", "a/x", "b"), state.expanded.keys.toSet())

        // the deepest expanded nodes are collapsed first
        state.collapseLevel()
        assertEquals(setOf("a", "b"), state.expanded.keys.toSet())
        state.collapseLevel()
        assertEquals(emptySet(), state.expanded.keys.toSet())
    }

    @Test
    fun expandAndCollapseAll() {
        val state = TreeState(PathSource(setOf("a", "a/x", "a/x/1", "a/x/1/i", "a/y", "b", "b/z")))
        state.expandAll()
        assertEquals(listOf("a", "a/x", "a/x/1", "a/x/1/i", "a/y", "b", "b/z"), shown(state))
        state.collapseAll()
        assertEquals(listOf("a", "b"), shown(state))

        // a large tree is expanded only until it has more than the rows asked for
        state.expandAll(maxRows = 3)
        assertEquals(setOf("a"), state.expanded.keys.toSet())
    }

    @Test
    fun expandAndCollapseASubtree() {
        val state = TreeState(PathSource(setOf("a", "a/x", "a/x/1", "a/x/1/i", "a/y", "b", "b/z")))
        state.expandSubtree(item("a"))
        assertEquals(listOf("a", "a/x", "a/x/1", "a/x/1/i", "a/y", "b"), shown(state))

        // the nodes below are collapsed too: expanding it again shows its children only
        state.collapseSubtree(item("a"))
        assertEquals(listOf("a", "b"), shown(state))
        state.expand(item("a"))
        assertEquals(listOf("a", "a/x", "a/y", "b"), shown(state))
    }

    private fun shown(state: TreeState): List<String> {
        val result = mutableListOf<String>()
        fun add(items: List<TreeItem>) {
            items.forEach { it ->
                result.add(it.id)
                state.expanded[it.id]?.let { children -> add(children) }
            }
        }
        add(state.roots)
        return result
    }

    // ---- Fakes ----

    /** Nodes named by paths ("a/x" is a child of "a"). */
    private class PathSource(paths: Set<String>) : TreeSource {

        private val paths: Set<String> = paths

        override fun roots(): List<TreeItem> = itemsUnder(null)

        override fun children(item: TreeItem): List<TreeItem> = itemsUnder(item.id)

        private fun itemsUnder(parent: String?): List<TreeItem> =
            paths.filter { it -> it.substringBeforeLast('/', "").ifEmpty { null } == parent }.sorted()
                .map { it -> TreeItem(it, it, hasChildren = paths.any { other -> other.startsWith("$it/") }) }
    }

    private fun item(id: String): TreeItem = TreeItem(id, id, hasChildren = true)
}
