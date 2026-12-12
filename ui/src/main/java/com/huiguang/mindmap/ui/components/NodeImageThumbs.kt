package com.huiguang.mindmap.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.decodeToImageBitmap
import com.huiguang.mindmap.domain.MindNode
import com.huiguang.mindmap.util.AppPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * D6 (1.3.52): small node-image previews for the library cards and the minimap.
 *
 * The canvas decodes full-size images (up to 1280 px) because it shows them at
 * 240 dp. A thumbnail is a few dozen pixels, so decoding the full JPEG per card
 * would be pure waste while the library scrolls. The platform hands back a cached
 * 192 px JPEG ([AppPlatform.current.loadNodeImageThumbnail]), and this file keeps the
 * decoded bitmaps in one LRU shared by both call sites.
 */
internal object NodeThumbCache {
    /** 192 px JPEG ≈ 80 KB decoded; 64 entries stay in the low single-digit MB. */
    private const val MAX_ENTRIES = 64

    private val entries = object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, ImageBitmap>,
        ): Boolean = size > MAX_ENTRIES
    }

    @Synchronized
    fun peek(key: String): ImageBitmap? = entries[key]

    @Synchronized
    fun put(key: String, bitmap: ImageBitmap) {
        entries[key] = bitmap
    }
}

/** File names of the node images under [root], in tree order, distinct. */
internal fun nodeImageFiles(root: MindNode): List<String> {
    val out = LinkedHashSet<String>()
    fun walk(node: MindNode) {
        node.image?.let { out += it.file }
        node.children.forEach(::walk)
    }
    walk(root)
    return out.toList()
}

/**
 * Loads the previews of [files] for one document and returns them by file name.
 *
 * Decoding happens on `Dispatchers.IO`, at most once per file per composition; the
 * returned map is observable, so a Canvas redraws as soon as a preview arrives.
 * [docId] empty (template previews) or a missing source file simply yields no entry.
 */
@Composable
internal fun rememberNodeThumbs(docId: String, files: List<String>): Map<String, ImageBitmap> {
    val loaded = remember(docId, files) { mutableStateMapOf<String, ImageBitmap>() }
    LaunchedEffect(docId, files) {
        if (docId.isEmpty()) return@LaunchedEffect
        files.forEach { file ->
            if (loaded.containsKey(file)) return@forEach
            val key = "$docId/$file"
            val bitmap = withContext(Dispatchers.IO) {
                NodeThumbCache.peek(key) ?: runCatching {
                    AppPlatform.current.loadNodeImageThumbnail(docId, file)?.decodeToImageBitmap()
                }.getOrNull()?.also { NodeThumbCache.put(key, it) }
            }
            if (bitmap != null) loaded[file] = bitmap
        }
    }
    return loaded
}
