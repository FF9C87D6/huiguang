package com.huiguang.mindmap.util

import com.huiguang.mindmap.domain.MindNode
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * 1.3.110: XMind **reader** (XMind Zen / 2020+). An `.xmind` file is a zip whose
 * `content.json` holds a list of sheets; each sheet's `rootTopic` is the tree.
 *
 * XMind 8's XML-based `.xmind` is not handled — this project's writer emits the Zen
 * format, so that is what the picker sees in practice.
 */
object XmindReader {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun read(bytes: ByteArray, fallbackTitle: String = "导入的导图"): MindNode? {
        val raw = contentJson(bytes) ?: return null
        val element = runCatching { json.parseToJsonElement(raw) }.getOrNull() ?: return null
        val first = (element as? JsonArray)?.firstOrNull() ?: element
        val sheet = first as? JsonObject ?: return null
        val topic = (sheet["rootTopic"] as? JsonObject) ?: sheet
        return toNode(topic, intArrayOf(0), fallbackTitle)
    }

    private fun contentJson(bytes: ByteArray): String? = runCatching {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            var found: String? = null
            while (entry != null) {
                if (entry.name == "content.json") {
                    found = zip.readBytes().toString(Charsets.UTF_8)
                    break
                }
                entry = zip.nextEntry
            }
            found
        }
    }.getOrNull()

    private fun toNode(topic: JsonObject, counter: IntArray, fallbackTitle: String): MindNode {
        val title = (topic["title"] as? JsonPrimitive)?.contentOrNull
        val text = title?.takeIf { it.isNotBlank() }
            ?: if (counter[0] == 0) fallbackTitle else "分支"
        val id = "xmind-${counter[0]++}"
        val attached = (topic["children"] as? JsonObject)?.get("attached") as? JsonArray
        val children = attached
            ?.mapNotNull { (it as? JsonObject)?.let { child -> toNode(child, counter, fallbackTitle) } }
            .orEmpty()
        return MindNode(id = id, text = text, children = children)
    }
}
