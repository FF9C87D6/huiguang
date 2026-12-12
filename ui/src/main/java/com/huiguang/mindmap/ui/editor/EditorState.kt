package com.huiguang.mindmap.ui.editor

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.huiguang.mindmap.domain.MindNode

/**
 * The editor document: the tree plus bounded undo **and redo** stacks.
 *
 * Every structural edit (add / delete / reorder / rename) goes through [commit],
 * so one user action is exactly one undo step. Snapshots are whole trees — nodes
 * are small and immutable, so copying beats a command log here.
 *
 * Redo is the mirror of undo: [undo] pushes the current tree onto the redo stack,
 * [redo] pushes it back onto the undo stack, and any new [commit] clears redo
 * (standard document-editor semantics — editing after undo forks history).
 */
@Stable
class EditorState(initial: MindNode) {

    var tree by mutableStateOf(initial)
        private set

    /** Snapshot counts; also the recomposition triggers for [canUndo] / [canRedo]. */
    var undoDepth by mutableIntStateOf(0)
        private set
    var redoDepth by mutableIntStateOf(0)
        private set

    private val undoStack = ArrayDeque<MindNode>()
    private val redoStack = ArrayDeque<MindNode>()

    val canUndo: Boolean get() = undoDepth > 0
    val canRedo: Boolean get() = redoDepth > 0

    /** Applies [next] and records the current tree as one undo step (no-op when nothing changes). */
    fun commit(next: MindNode?) {
        if (next == null || next == tree) return
        push(undoStack, tree)
        // A new edit forks history: everything that could have been redone is gone.
        redoStack.clear()
        redoDepth = 0
        undoDepth = undoStack.size
        tree = next
    }

    /**
     * 1.3.40: writes a **live draft** without touching the undo stacks.
     *
     * The inline text field saves what the user typed after a short pause (the same
     * idea as the 1.3.27 table-cell autosave), so a lost tap / dropped focus can no
     * longer eat the draft. The edit session is still one undo step: [startEdit]
     * remembers the pre-edit tree and [commitFrom] pushes that snapshot once, when
     * the field closes.
     */
    fun replace(next: MindNode?) {
        if (next != null) tree = next
    }

    /**
     * 1.3.40: closes an edit session — one undo step whose "before" image is [base]
     * (the tree captured when editing started, not the live draft).
     */
    fun commitFrom(base: MindNode?, next: MindNode?) {
        if (next == null) return
        val previous = base ?: tree
        if (next == previous) {
            // Draft ended up identical to where it started; drop any live draft.
            tree = previous
            return
        }
        push(undoStack, previous)
        redoStack.clear()
        redoDepth = 0
        undoDepth = undoStack.size
        tree = next
    }

    /** Restores the previous snapshot. Returns false when there is nothing to undo. */
    fun undo(): Boolean {
        val previous = undoStack.removeLastOrNull() ?: return false
        push(redoStack, tree)
        undoDepth = undoStack.size
        redoDepth = redoStack.size
        tree = previous
        return true
    }

    /** Re-applies the last undone snapshot. Returns false when there is nothing to redo. */
    fun redo(): Boolean {
        val next = redoStack.removeLastOrNull() ?: return false
        push(undoStack, tree)
        undoDepth = undoStack.size
        redoDepth = redoStack.size
        tree = next
        return true
    }

    private fun push(stack: ArrayDeque<MindNode>, node: MindNode) {
        stack.addLast(node)
        while (stack.size > MAX_STEPS) stack.removeFirst()
    }

    private companion object {
        /**
         * 1.3.22: 20 was shallow for a long editing session (and the plan asks for 50).
         * Snapshots are immutable trees; a 500-node doc is ~150 KB each, so 50 steps
         * stay well under a couple of megabytes.
         */
        const val MAX_STEPS = 50
    }
}
