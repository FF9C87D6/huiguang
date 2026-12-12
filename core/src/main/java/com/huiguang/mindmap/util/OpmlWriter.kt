package com.huiguang.mindmap.util

import com.huiguang.mindmap.domain.MindNode

/**
 * OPML 2.0 export — the interchange format every outline/mind-map app reads
 * (XMind, MindNode, 幕布, OmniOutliner, Logseq…). One `<outline text="…">` per node,
 * children nested inside, so the tree survives the round trip.
 *
 * Node tables are not representable in OPML: only the node's title goes out (a
 * table is a card-level decoration, not part of the outline).
 */
object OpmlWriter {

    fun opml(root: MindNode, title: String): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<opml version=\"2.0\">\n")
        append("  <head>\n")
        append("    <title>").append(escape(title)).append("</title>\n")
        append("  </head>\n")
        append("  <body>\n")
        appendOutline(root, depth = 2)
        append("  </body>\n")
        append("</opml>\n")
    }

    private fun StringBuilder.appendOutline(node: MindNode, depth: Int) {
        val pad = "  ".repeat(depth)
        val collapsed = if (node.collapsed) " _collapsed=\"true\"" else ""
        if (node.children.isEmpty() || node.collapsed) {
            append(pad).append("<outline text=\"").append(escape(node.text)).append("\"")
                .append(collapsed).append(" />\n")
            return
        }
        append(pad).append("<outline text=\"").append(escape(node.text)).append("\"")
            .append(collapsed).append(">\n")
        node.children.forEach { appendOutline(it, depth + 1) }
        append(pad).append("</outline>\n")
    }

    /** XML text/attribute escaping: & < > " ' */
    private fun escape(value: String): String = buildString(value.length + 8) {
        value.forEach { c ->
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(c)
            }
        }
    }
}
