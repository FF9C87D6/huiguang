package com.huiguang.mindmap.util

import com.huiguang.mindmap.domain.MindNode

/**
 * P8-lite: the preset text -> Markdown -> tree rules used by the AI page.
 *
 * Deliberately rule-based (no model): OCR output is already line-ordered, and
 * the documents people scan are mostly headings + paragraphs + bullet lists.
 * The rules are intentionally few and predictable; anything they cannot classify
 * stays a plain paragraph.
 */
object MarkdownText {

    private val chapter = Regex("^第[一二三四五六七八九十0-9]+[章节篇部]")
    private val chineseNumber = Regex("^[一二三四五六七八九十]+、")
    private val listMarker = Regex("^([•·▪\\-*]|\\d+[.、)]|[（(]\\d+[）)]|[①-⑳])\\s*")

    /**
     * Applies the preset rules to raw OCR lines: first line becomes the `#`
     * title, headings get `##`, list items get `-`, blank lines are kept.
     * Lines that already look like Markdown are left untouched.
     */
    fun toMarkdown(rawLines: List<String>): String {
        val lines = rawLines.map { it.trim().trim('\u3000') }
        val out = ArrayList<String>(lines.size)
        var titleWritten = false
        for (line in lines) {
            if (line.isEmpty()) {
                if (out.isNotEmpty() && out.last().isNotEmpty()) out.add("")
                continue
            }
            if (line.startsWith("#") || line.startsWith("- ") || line.startsWith("* ")) {
                out.add(line)
                if (line.startsWith("#")) titleWritten = true
                continue
            }
            val marker = listMarker.find(line)
            if (marker != null) {
                val body = line.removeRange(marker.range).trim()
                if (body.isNotEmpty()) out.add("- $body")
                continue
            }
            if (!titleWritten) {
                out.add("# " + line.trimEnd('：', ':'))
                titleWritten = true
                continue
            }
            val heading = chapter.containsMatchIn(line) || chineseNumber.containsMatchIn(line) ||
                line.endsWith("：") || line.endsWith(":")
            out.add(if (heading) "## " + line.trimEnd('：', ':') else line)
        }
        return out.joinToString("\n").trim()
    }

    /**
     * Parses the Markdown produced by [toMarkdown] (or pasted by the user) into a
     * mind-map tree: `#` is the root, `##`/`###` nest, bullets hang under the
     * current heading, plain paragraphs become leaves of it.
     */
    fun toTree(title: String, markdown: String): MindNode {
        var idSeq = 0
        fun nextId(): String = "m${idSeq++}"
        val rootText = title.ifBlank { "未命名导图" }
        // Each entry: (depth, text, isBullet)
        val flat = ArrayList<Triple<Int, String, Boolean>>()
        for (raw in markdown.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("### ") -> flat.add(Triple(3, line.removePrefix("### ").trim(), false))
                line.startsWith("## ") -> flat.add(Triple(2, line.removePrefix("## ").trim(), false))
                line.startsWith("# ") -> flat.add(Triple(1, line.removePrefix("# ").trim(), false))
                line.startsWith("- ") || line.startsWith("* ") ->
                    flat.add(Triple(0, line.drop(2).trim(), true))
                else -> flat.add(Triple(0, line, true))
            }
        }
        // Build: root(0) -> heading(1) -> heading(2) -> bullet(3)
        val root = NodeBuilder(nextId(), rootText)
        val stack = ArrayList<NodeBuilder>()
        stack.add(root)
        var lastHeading: NodeBuilder = root
        var titleLineSeen = false
        for ((depth, text, bullet) in flat) {
            if (text.isEmpty()) continue
            if (depth == 1 && !titleLineSeen) {
                // The first `#` line *is* the document title, already on the root.
                titleLineSeen = true
                continue
            }
            val node = NodeBuilder(nextId(), text)
            when {
                depth >= 2 -> {
                    // Headings nest under the closest heading of a smaller depth.
                    while (stack.size > 1 && stack.last().depth >= depth) stack.removeAt(stack.size - 1)
                    val parent = stack.last()
                    parent.children.add(node)
                    node.depth = depth
                    stack.add(node)
                    lastHeading = node
                }
                depth == 1 -> {
                    while (stack.size > 1) stack.removeAt(stack.size - 1)
                    root.children.add(node)
                    node.depth = 1
                    stack.add(node)
                    lastHeading = node
                }
                else -> {
                    lastHeading.children.add(node)
                }
            }
        }
        if (root.children.isEmpty()) root.children.add(NodeBuilder(nextId(), "（空）"))
        return root.build()
    }

    private class NodeBuilder(val id: String, val text: String) {
        var depth = 1
        val children = ArrayList<NodeBuilder>()
        fun build(): MindNode = MindNode(
            id = id,
            text = text,
            children = children.map { it.build() },
        )
    }
}
