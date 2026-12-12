package com.huiguang.mindmap.util

import com.huiguang.mindmap.domain.MindNode
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * XMind export (A2). An `.xmind` file is simply a zip holding `content.json`
 * (plus `metadata.json`), as used by XMind Zen / 2020+.
 *
 * Shape of `content.json`:
 * ```
 * [ { "id": "sheet-1", "class": "sheet", "title": "Sheet 1",
 *     "rootTopic": { "id": "...", "class": "topic", "title": "…",
 *                    "children": { "attached": [ … ] } } } ]
 * ```
 * Only the fields XMind needs are emitted; extra styling is left out on purpose so
 * the import can never fail on a field we got wrong. Tables are not representable
 * (`MindNode.table` is a card decoration, not part of the topic tree).
 *
 * The zip is built here (`java.util.zip`, not `android.*`) and handed to the holder
 * of `Platform.exportBytes`; `:ui` still touches no Android API.
 */
object XmindWriter {

    fun xmind(
        root: MindNode,
        title: String,
        structure: com.huiguang.mindmap.domain.Structure = com.huiguang.mindmap.domain.Structure.MIND,
    ): ByteArray {
        val sheetId = "sheet-1"
        val content = buildString {
            append("[\n")
            append("  {\n")
            append("    \"id\": \"").append(sheetId).append("\",\n")
            append("    \"class\": \"sheet\",\n")
            append("    \"title\": \"").append(escape(title)).append("\",\n")
            append("    \"rootTopic\": ")
            append(appendTopic(root, indent = "    ", structure = structure))
            append(",\n")
            append("    \"topicPositioning\": \"fixed\",\n")
            append("    \"extensions\": []\n")
            append("  }\n")
            append("]\n")
        }
        val metadata = """
            {
              "creator": { "name": "绘光", "version": "1.3.5" },
              "activeSheetId": "$sheetId"
            }
        """.trimIndent()
        // XMind Zen / 2020+ requires manifest.json; without it XMind falls back to the
        // XMind 8 legacy path and shows "该文件是旧版文件" even though content.json is
        // valid (user report, 2026-12-06).
        val manifest = """
            {
              "file-entries": {
                "content.json": {},
                "metadata.json": {}
              }
            }
        """.trimIndent()

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putEntry("content.json", content.toByteArray(Charsets.UTF_8))
            zip.putEntry("metadata.json", metadata.toByteArray(Charsets.UTF_8))
            zip.putEntry("manifest.json", manifest.toByteArray(Charsets.UTF_8))
        }
        return out.toByteArray()
    }

    private fun ZipOutputStream.putEntry(name: String, bytes: ByteArray) {
        val entry = ZipEntry(name)
        // Fixed timestamp: the same document always produces the same archive, so an
        // exported file can be compared byte-for-byte when testing.
        entry.time = 0L
        putNextEntry(entry)
        write(bytes)
        closeEntry()
    }

    /** One `{ id, class, title, children }` object, pretty-printed at [indent]. */
    private fun appendTopic(
        node: MindNode,
        indent: String,
        structure: com.huiguang.mindmap.domain.Structure,
        isRoot: Boolean = true,
    ): String = buildString {
        val pad = indent
        append("{\n")
        append(pad).append("  \"id\": \"").append(escape(node.id)).append("\",\n")
        append(pad).append("  \"class\": \"topic\",\n")
        if (isRoot) {
            append(pad).append("  \"structureClass\": \"")
                .append(structureClass(structure)).append("\",\n")
        }
        append(pad).append("  \"title\": \"").append(escape(node.text)).append("\"")
        val kids = if (node.collapsed) emptyList() else node.children
        if (kids.isNotEmpty()) {
            append(",\n")
            append(pad).append("  \"children\": {\n")
            append(pad).append("    \"attached\": [\n")
            kids.forEachIndexed { i, child ->
                append(pad).append("      ")
                append(appendTopic(child, "$pad      ", structure, isRoot = false).trimStart())
                if (i != kids.lastIndex) append(",")
                append("\n")
            }
            append(pad).append("    ]\n")
            append(pad).append("  }\n")
        } else {
            append("\n")
        }
        append(pad).append("}")
    }

    /** Our 结构 → the XMind structure id, so the exported map keeps its shape. */
    private fun structureClass(structure: com.huiguang.mindmap.domain.Structure): String =
        when (structure) {
            com.huiguang.mindmap.domain.Structure.MIND -> "org.xmind.ui.map.unbalanced"
            com.huiguang.mindmap.domain.Structure.TREE -> "org.xmind.ui.logic.right"
            com.huiguang.mindmap.domain.Structure.ORG -> "org.xmind.ui.org-chart.down"
            com.huiguang.mindmap.domain.Structure.TIMELINE -> "org.xmind.ui.timeline.horizontal"
        }

    /** JSON string escaping (quotes, backslashes, control chars). */
    private fun escape(value: String): String = buildString(value.length + 8) {
        value.forEach { c ->
            when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c == '\n' -> append("\\n")
                c == '\r' -> append("\\r")
                c == '\t' -> append("\\t")
                c < ' ' -> append("\\u").append(c.code.toString(16).padStart(4, '0'))
                else -> append(c)
            }
        }
    }
}
