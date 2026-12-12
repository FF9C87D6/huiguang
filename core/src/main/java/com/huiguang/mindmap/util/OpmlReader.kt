package com.huiguang.mindmap.util

import com.huiguang.mindmap.domain.MindNode

/**
 * 1.3.110: minimal OPML 2.0 **reader** (the project only had a writer).
 *
 * OPML is an `<outline text="…">` nesting — the shape XMind / 幕布 / MindNode / Logseq
 * export — so "导入 opml" is just a tree walk. Only `text` / `title` is read; the
 * format carries no styling, so the node style falls back to the document default.
 *
 * It deliberately avoids an XML library: the tags we care about are a handful of
 * attributes, and a hand parser keeps `:core` free of platform XML.
 */
object OpmlReader {

    fun read(xml: String, fallbackTitle: String = "导入的导图"): MindNode? {
        // (depth, text) in document order. `depth` counts <outline> tags only, so the
        // file's own <opml>/<body> wrapper does not shift anything.
        val flat = ArrayList<Pair<Int, String>>()
        var depth = 0
        var i = 0
        while (i < xml.length) {
            val lt = xml.indexOf('<', i)
            if (lt < 0) break
            val gt = xml.indexOf('>', lt)
            if (gt < 0) break
            val tag = xml.substring(lt + 1, gt).trim()
            val closing = tag.startsWith("/")
            val selfClosing = tag.endsWith("/")
            val name = tag.removePrefix("/").substringBefore(' ').substringBefore('/').trim()
            if (name == "outline") {
                if (closing) {
                    depth = (depth - 1).coerceAtLeast(0)
                } else {
                    val text = attr(tag, "text") ?: attr(tag, "title")
                    if (!text.isNullOrBlank()) flat.add(depth to unescape(text))
                    if (!selfClosing) depth += 1
                }
            }
            i = gt + 1
        }
        if (flat.isEmpty()) return null

        val topLevel = flat.indices.filter { flat[it].first == 0 }
        val counter = intArrayOf(0)
        // A single top-level outline is the document; several become children of a
        // synthetic root so nothing is dropped.
        val root: MindNode
        if (topLevel.size > 1) {
            val children = topLevel.map { attach(flat, it, counter) }
            root = MindNode(id = "opml-root", text = fallbackTitle, children = children)
        } else {
            root = attach(flat, 0, counter)
        }
        return root
    }

    /** Builds the node at [index] plus everything nested under it. */
    private fun attach(flat: List<Pair<Int, String>>, index: Int, counter: IntArray): MindNode {
        val depth = flat[index].first
        val myId = "opml-${counter[0]++}"
        val children = ArrayList<MindNode>()
        var i = index + 1
        while (i < flat.size && flat[i].first > depth) {
            if (flat[i].first == depth + 1) {
                children.add(attach(flat, i, counter))
                // Skip the child's whole subtree; the recursion already consumed it.
                val childDepth = flat[i].first
                var j = i + 1
                while (j < flat.size && flat[j].first > childDepth) j++
                i = j
            } else {
                i += 1
            }
        }
        return MindNode(id = myId, text = flat[index].second, children = children)
    }

    private fun attr(tag: String, name: String): String? {
        val marker = "$name=\""
        var from = 0
        while (true) {
            val at = tag.indexOf(marker, from)
            if (at < 0) return null
            // The attribute name must start at a boundary, otherwise `title=` inside
            // `subtitle=` would match.
            val before = tag.getOrNull(at - 1)
            if (before == null || before == ' ' || before == '\t' || before == '\n' || before == '\r') {
                val valueStart = at + marker.length
                val end = tag.indexOf('"', valueStart)
                if (end < 0) return null
                return tag.substring(valueStart, end)
            }
            from = at + marker.length
        }
    }

    private fun unescape(raw: String): String = raw
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&#39;", "'")
        .replace("&amp;", "&")
}
