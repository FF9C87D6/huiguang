package com.huiguang.mindmap.util

import com.huiguang.mindmap.domain.MindNode

/**
 * Writes a tree as Markdown that survives a round trip through XMind / 幕布:
 * the root becomes a `#` heading, its direct children become `##` sections, and
 * everything deeper is a nested `-` list. Pure Kotlin, so it lives in `:core`.
 */
object OutlineWriter {

    fun markdown(root: MindNode): String = markdown(root.text, root)

    /** Same as [markdown], with an explicit document heading (e.g. the card title). */
    fun markdown(heading: String, root: MindNode): String {
        val out = StringBuilder()
        out.append("# ").append(label(heading)).append('\n')
        root.children.forEach { writeChild(it, depth = 1, out) }
        return out.toString().trimEnd() + "\n"
    }

    /** Joins several documents into one file, separated by a horizontal rule. */
    fun markdown(documents: List<Pair<String, MindNode>>): String =
        documents.joinToString("\n---\n\n") { (heading, tree) -> markdown(heading, tree) }

    private fun writeChild(node: MindNode, depth: Int, out: StringBuilder) {
        if (depth == 1) {
            out.append("\n## ").append(label(node.text)).append('\n')
        } else {
            out.append("  ".repeat(depth - 1)).append("- ").append(label(node.text)).append('\n')
        }
        node.children.forEach { writeChild(it, depth + 1, out) }
    }

    private fun label(text: String): String = text.ifBlank { "（空白节点）" }
}
