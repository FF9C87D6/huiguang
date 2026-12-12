package com.huiguang.mindmap.domain

/**
 * Pure tree edits for drag & drop. Every function returns a **new** tree.
 *
 * Dragging never positions a node freely: it only changes *where in the tree* the
 * node sits, so [MindLayout] keeps re-flowing with fixed gaps and the connectors
 * can never be stretched into long straight lines. Same behaviour as XMind etc.
 */
object MindTree {

    /** Total nodes in the subtree, root included. */
    fun count(node: MindNode): Int = 1 + node.children.sumOf { count(it) }

    /** A node table caps at four columns (no horizontal scrolling inside a node). */
    const val MAX_TABLE_COLUMNS = 4

    fun find(root: MindNode, id: String): MindNode? {
        if (root.id == id) return root
        root.children.forEach { child -> find(child, id)?.let { return it } }
        return null
    }

    /** Parent of [id], or null for the root / not found. */
    fun findParent(root: MindNode, id: String): MindNode? {
        if (root.id == id) return null
        if (root.children.any { it.id == id }) return root
        root.children.forEach { child -> findParent(child, id)?.let { return it } }
        return null
    }

    fun isDescendant(node: MindNode, id: String): Boolean =
        node.children.any { it.id == id || isDescendant(it, id) }

    /**
     * Reorder [id] inside its own parent to [index], counted *after* the node has
     * been taken out. Returns null when that would not change anything.
     */
    fun moveSibling(root: MindNode, id: String, index: Int): MindNode? {
        val parent = findParent(root, id) ?: return null
        val from = parent.children.indexOfFirst { it.id == id }
        if (from < 0) return null
        val moved = parent.children[from]
        val rest = parent.children.toMutableList().apply { removeAt(from) }
        val slot = index.coerceIn(0, rest.size)
        if (slot == from) return null
        rest.add(slot, moved)
        return withChildren(root, parent.id, rest)
    }

    /**
     * Re-parent [id] so it becomes the **last** child of [newParentId] (drop-on-node).
     *
     * Returns null when the move is illegal or pointless:
     *  - unknown ids, or the root cannot be moved;
     *  - a node can never become its own parent;
     *  - a node can never be dropped inside its own subtree (that would cut the tree);
     *  - already the last child of that parent (nothing would change).
     */
    fun moveInto(root: MindNode, id: String, newParentId: String): MindNode? {
        if (id == root.id || id == newParentId) return null
        val node = find(root, id) ?: return null
        find(root, newParentId) ?: return null
        if (isDescendant(node, newParentId)) return null
        val oldParent = findParent(root, id) ?: return null
        if (oldParent.id == newParentId && oldParent.children.lastOrNull()?.id == id) return null

        // Detach first, then look the new parent up again: it may live inside the
        // moved subtree's former ancestors and the tree object has been rebuilt.
        val detached = withChildren(root, oldParent.id, oldParent.children.filterNot { it.id == id })
        val target = find(detached, newParentId) ?: return null
        return withChildren(detached, newParentId, target.children + node)
    }

    /**
     * Insert [node] as a child of [parentId]; appended when [index] is null.
     * Returns null when the parent does not exist.
     */
    fun insertChild(
        root: MindNode,
        parentId: String,
        node: MindNode,
        index: Int? = null,
    ): MindNode? {
        val parent = find(root, parentId) ?: return null
        val children = parent.children.toMutableList()
        children.add(index?.coerceIn(0, children.size) ?: children.size, node)
        return withChildren(root, parentId, children)
    }

    /**
     * Insert [node] as a sibling of [id], directly above or below it.
     * Returns null for the root (it has no parent), so callers cannot create a
     * second root by accident.
     */
    fun insertSibling(
        root: MindNode,
        id: String,
        node: MindNode,
        above: Boolean,
    ): MindNode? {
        val parent = findParent(root, id) ?: return null
        val at = parent.children.indexOfFirst { it.id == id }
        if (at < 0) return null
        val children = parent.children.toMutableList()
        children.add(if (above) at else at + 1, node)
        return withChildren(root, parent.id, children)
    }

    /** Remove [id] together with its subtree. The root cannot be removed. */
    fun remove(root: MindNode, id: String): MindNode? {
        if (root.id == id) return null
        val parent = findParent(root, id) ?: return null
        val children = parent.children.filterNot { it.id == id }
        if (children.size == parent.children.size) return null
        return withChildren(root, parent.id, children)
    }

    /** Replace the text of [id]. Returns null when the node does not exist. */
    fun rename(root: MindNode, id: String, text: String): MindNode? {
        if (find(root, id) == null) return null
        return withText(root, id, text)
    }

    /** Replace the look of [id]. Returns null when the node does not exist. */
    fun setStyle(root: MindNode, id: String, style: NodeStyle): MindNode? =
        if (find(root, id) == null) null else mapNode(root, id) { it.copy(style = style) }

    /**
     * 1.3.48 (D5): paint (or un-paint) `[start, end)` with [argb].
     *
     * - No highlight in that range → one span covering the range (touching/overlapping
     *   spans are merged, so repeated highlights don't stack).
     * - The range is already fully highlighted → those spans are removed (toggle off).
     *
     * Offsets are clamped to the text, so a stale selection can never produce a span
     * past the end.
     */
    fun toggleHighlight(root: MindNode, id: String, start: Int, end: Int, argb: Int): MindNode? {
        val node = find(root, id) ?: return null
        val text = node.text
        val from = minOf(start, end).coerceIn(0, text.length)
        val to = maxOf(start, end).coerceIn(0, text.length)
        if (to <= from) {
            // No selection: treat it as "the whole label", which is what the toolbar
            // falls back to when the caret is collapsed.
            if (text.isEmpty()) return null
            return toggleHighlight(root, id, 0, text.length, argb)
        }
        val touched = node.spans.filter { it.start < to && from < it.end }
        val already = touched.isNotEmpty() &&
            touched.minOf { it.start } <= from && touched.maxOf { it.end } >= to
        val next = if (already) {
            node.spans - touched.toSet()
        } else {
            val merged = TextSpan(
                start = minOf(from, touched.minOfOrNull { it.start } ?: from),
                end = maxOf(to, touched.maxOfOrNull { it.end } ?: to),
                argb = argb,
            )
            (node.spans - touched.toSet() + merged).sortedBy { it.start }
        }
        return mapNode(root, id) { it.copy(spans = next) }
    }

    /** 1.3.48: drop every highlight on [id]. */
    fun clearHighlights(root: MindNode, id: String): MindNode? =
        if (find(root, id) == null) null else mapNode(root, id) { it.copy(spans = emptyList()) }

    /**
     * D6 (1.3.51): attach (or replace) the image of [id]. Only the file name and the
     * pixel size live in the tree — the bytes stay in the platform's node-image store.
     * Returns null when the node does not exist.
     */
    fun setImage(root: MindNode, id: String, image: NodeImage?): MindNode? =
        if (find(root, id) == null) null else mapNode(root, id) { it.copy(image = image) }

    /** D6: detach the image; the file is swept when the document is closed (undo). */
    fun clearImage(root: MindNode, id: String): MindNode? = setImage(root, id, null)

    /** Collapse / expand [id]. Layout already treats a collapsed node as a leaf. */
    fun setCollapsed(root: MindNode, id: String, collapsed: Boolean): MindNode? =
        if (find(root, id) == null) null else mapNode(root, id) { it.copy(collapsed = collapsed) }

    // ---------- node table ----------

    /** Attach (or remove, with null) the grid inside a node. */
    fun setTable(root: MindNode, id: String, table: NodeTable?): MindNode? =
        if (find(root, id) == null) null else mapNode(root, id) { it.copy(table = table) }

    fun editCell(root: MindNode, id: String, row: Int, col: Int, text: String): MindNode? {
        val node = find(root, id) ?: return null
        val t = node.table ?: return null
        val rows = t.rows.mapIndexed { r, cells ->
            if (r == row) cells.mapIndexed { c, s -> if (c == col) text else s } else cells
        }
        return mapNode(root, id) { it.copy(table = NodeTable(rows)) }
    }

    fun addTableRow(root: MindNode, id: String, index: Int): MindNode? {
        val node = find(root, id) ?: return null
        val t = node.table ?: return null
        val rows = t.rows.toMutableList().apply {
            add(index.coerceIn(0, size), List(t.colCount) { "" })
        }
        return mapNode(root, id) { it.copy(table = NodeTable(rows)) }
    }

    fun addTableColumn(root: MindNode, id: String, index: Int): MindNode? {
        val node = find(root, id) ?: return null
        val t = node.table ?: return null
        if (t.colCount >= MAX_TABLE_COLUMNS) return null
        val rows = t.rows.map { cells ->
            cells.toMutableList().apply { add(index.coerceIn(0, cells.size), "") }
        }
        return mapNode(root, id) { it.copy(table = NodeTable(rows)) }
    }

    fun removeTableRow(root: MindNode, id: String, index: Int): MindNode? {
        val node = find(root, id) ?: return null
        val t = node.table ?: return null
        if (t.rowCount <= 1) return null
        val rows = t.rows.filterIndexed { r, _ -> r != index }
        return mapNode(root, id) { it.copy(table = NodeTable(rows)) }
    }

    fun removeTableColumn(root: MindNode, id: String, index: Int): MindNode? {
        val node = find(root, id) ?: return null
        val t = node.table ?: return null
        if (t.colCount <= 1) return null
        val rows = t.rows.map { cells -> cells.filterIndexed { c, _ -> c != index } }
        return mapNode(root, id) { it.copy(table = NodeTable(rows)) }
    }

    /** Children, grandchildren, … — used to decide whether deleting needs a confirm. */
    fun descendantCount(node: MindNode): Int =
        node.children.size + node.children.sumOf { descendantCount(it) }

    private fun withChildren(
        node: MindNode,
        parentId: String,
        children: List<MindNode>,
    ): MindNode = if (node.id == parentId) {
        node.copy(children = children)
    } else {
        node.copy(children = node.children.map { withChildren(it, parentId, children) })
    }

    private fun withText(node: MindNode, id: String, text: String): MindNode = if (node.id == id) {
        // 1.3.48 (D5): after an edit the old offsets no longer line up, so clamp them to
        // the new length and drop the ones that became empty — a stale range would paint
        // the wrong characters instead of failing loudly.
        val clamped = node.spans.mapNotNull { span ->
            val start = span.start.coerceIn(0, text.length)
            val end = span.end.coerceIn(0, text.length)
            if (end > start) span.copy(start = start, end = end) else null
        }
        node.copy(text = text, spans = clamped)
    } else {
        node.copy(children = node.children.map { withText(it, id, text) })
    }

    /** Rebuild the tree with [edit] applied to [id] (guarded by the public callers). */
    private fun mapNode(node: MindNode, id: String, edit: (MindNode) -> MindNode): MindNode =
        if (node.id == id) edit(node) else node.copy(children = node.children.map { mapNode(it, id, edit) })
}
