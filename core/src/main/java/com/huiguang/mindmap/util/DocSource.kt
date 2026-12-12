package com.huiguang.mindmap.util

import com.huiguang.mindmap.domain.MindNode
import com.huiguang.mindmap.domain.Structure
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/**
 * `.hgmind` source export (P9-4 / A2): the document **as data**, not as a picture.
 *
 * It carries the tree plus the per-document settings that the library would have
 * stored (`structure`, `canvasPattern`, `canvasPaper`), so a file is self-contained:
 * a future "import source" can rebuild the exact document without the app's private
 * `library.json`. `schema` is bumped if the shape ever changes.
 */
@Serializable
data class DocSource(
    val schema: Int = 1,
    val title: String,
    val structure: Structure = Structure.MIND,
    val canvasPattern: Int = 0,
    val canvasPaper: Int? = null,
    val root: MindNode,
    /** Epoch millis, informational only. */
    val exportedAt: Long = 0L,
)

/**
 * 1.3.6: "导出全部（.hgmind）" packs the whole library into **one** file.
 *
 * The wrapper exists so the multi-document file still ends in `.hgmind` and still
 * opens from a file manager: a single document stays a bare [DocSource] (every file
 * exported before this version keeps importing), a bundle is recognised by the
 * `docs` array. Each entry is the same schema-1 [DocSource], so nothing new has to
 * be decoded per document.
 */
@Serializable
data class DocBundle(
    val schema: Int = 1,
    val kind: String = "bundle",
    val docs: List<DocSource> = emptyList(),
    val exportedAt: Long = 0L,
)

object DocSourceCodec {
    /**
     * MIME 绘光 declares for `.hgmind`: on export, on the share intent, and in the
     * manifest's VIEW filter.
     *
     * Measured on the tablet (1.3.6): MediaProvider rewrites an unknown type to
     * `application/octet-stream` in the Downloads row, so tapping an exported file
     * arrives as octet-stream — the manifest therefore registers both this type and
     * octet-stream/json. Declaring our own type still matters for shares and for
     * transports that keep the type.
     */
    const val MIME = "application/vnd.huiguang.mindmap"

    /** `kind` marker of a multi-document `.hgmind`. */
    const val KIND_BUNDLE = "bundle"

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    fun encode(source: DocSource): String = json.encodeToString(source)

    /** "导出全部（.hgmind）": every document in one bundle payload. */
    fun encodeBundle(docs: List<DocSource>, exportedAt: Long = 0L): String =
        json.encodeToString(DocBundle(docs = docs, exportedAt = exportedAt))

    /**
     * Parses either shape — a single document or a bundle — into the documents it
     * holds. Empty for anything that is not a `.hgmind` this build understands
     * (wrong schema, broken JSON, missing root), so the caller shows "文件格式不对"
     * instead of crashing.
     */
    fun decodeAll(text: String): List<DocSource> {
        val element = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return emptyList()
        val obj = element as? JsonObject ?: return emptyList()
        val docs = runCatching {
            if (obj["docs"] is JsonArray) {
                json.decodeFromJsonElement(DocBundle.serializer(), element).docs
            } else {
                listOf(json.decodeFromJsonElement(DocSource.serializer(), element))
            }
        }.getOrNull().orEmpty()
        return docs.filter { it.schema in 1..SUPPORTED_SCHEMA && it.root.id.isNotEmpty() }
    }

    /** Highest `.hgmind` schema this build understands. */
    const val SUPPORTED_SCHEMA = 1
}
