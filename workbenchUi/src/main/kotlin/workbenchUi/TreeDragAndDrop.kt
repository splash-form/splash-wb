package org.splashform.workbenchUi

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset

/**
 * The drag and drop of the nodes of a [TreeView] onto others (e.g. to move an element to another
 * container), given by its owner: which nodes can be dragged, whether one can be dropped on
 * another, what dropping it does, and the drop itself.
 */
interface TreeDragAndDrop {

    /** True if [item] can be dragged. */
    fun canDrag(item: TreeItem): Boolean

    /**
     * Why [item] cannot be dropped on [target], shown while it is dragged over it; null if it can.
     * Asked each time the node under the pointer changes, so it should be quick.
     */
    fun dropRefusal(item: TreeItem, target: TreeItem): String?

    /** What dropping [item] on [target] does (e.g. "Move X to Y"), shown while it is dragged over it. */
    fun dropLabel(item: TreeItem, target: TreeItem): String

    /** Drop [item] on [target] (one on which it can be dropped). */
    fun drop(item: TreeItem, target: TreeItem)
}

/**
 * The state of the drag of a node of a [TreeView], by [dragAndDrop]: the [item] dragged, if any;
 * the [position] of the pointer (in the coordinates of the rows of the tree); the node under it,
 * the [target] (not the item itself), with the [refusal] of a drop on it, if any.
 */
class TreeDrag(val dragAndDrop: TreeDragAndDrop) {

    var item: TreeItem? by mutableStateOf(null)
        private set

    var position: Offset by mutableStateOf(Offset.Zero)
        private set

    var target: TreeItem? by mutableStateOf(null)
        private set

    var refusal: String? by mutableStateOf(null)
        private set

    /** When the pointer came over the [target], in milliseconds (see [shouldExpand]). */
    private var targetSince: Long = 0

    val isDragging: Boolean
        get() = item != null

    /** True if the [item] can be dropped on the [target]. */
    val canDrop: Boolean
        get() = item != null && target != null && refusal == null

    /**
     * What is shown by the pointer: the [refusal] of a drop on the [target], or what the drop
     * does; or, if there is no target, the label of the [item]; null if not dragging.
     */
    val label: String?
        get() {
            val dragged = item ?: return null
            val over = target ?: return dragged.label
            return refusal ?: dragAndDrop.dropLabel(dragged, over)
        }

    /** Start dragging [item], the pointer at [position]; false (not dragging) if it cannot be dragged. */
    fun start(item: TreeItem, position: Offset): Boolean {
        if (!dragAndDrop.canDrag(item))
            return false
        this.item = item
        this.position = position
        target = null
        refusal = null
        return true
    }

    /**
     * The pointer moved to [position], over [over] (null if over no node) at [now] (in
     * milliseconds); the refusal of a drop is asked again only if the target changed.
     */
    fun moveTo(position: Offset, over: TreeItem?, now: Long) {
        val dragged = item ?: return
        this.position = position
        val newTarget = over?.takeIf { it -> it.id != dragged.id }
        if (newTarget?.id != target?.id) {
            target = newTarget
            targetSince = now
            refusal = newTarget?.let { it -> dragAndDrop.dropRefusal(dragged, it) }
        }
    }

    /**
     * True if the [target] is collapsed, has children, and has been under the pointer for
     * [HOVER_EXPAND_MS] at [now]: to be expanded, so that the nodes below it can be reached.
     */
    fun shouldExpand(state: TreeState, now: Long): Boolean {
        val over = target ?: return false
        return over.hasChildren && !state.isExpanded(over) && now - targetSince >= HOVER_EXPAND_MS
    }

    /** End the drag, dropping the [item] on the [target] if it can be; true if it was dropped. */
    fun drop(): Boolean {
        val dragged = item
        val over = target
        val dropped = canDrop
        cancel()
        if (dropped)
            dragAndDrop.drop(dragged!!, over!!)
        return dropped
    }

    /** End the drag without dropping. */
    fun cancel() {
        item = null
        target = null
        refusal = null
    }

    companion object {
        /** How long the pointer stays over a collapsed node, while dragging, before it is expanded. */
        const val HOVER_EXPAND_MS: Long = 800
    }
}
