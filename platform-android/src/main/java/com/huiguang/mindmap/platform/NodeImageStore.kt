package com.huiguang.mindmap.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import com.huiguang.mindmap.domain.NodeImage
import java.io.File
import java.util.UUID

/**
 * D6 (1.3.51): per-document node image storage.
 *
 * Layout: `filesDir/node-images/<docId>/<uuid>.jpg`. Scoping by document means a
 * permanent document delete can drop one folder, and a sweep never has to scan the
 * whole app. The tree only stores the file **name** plus the pixel size (see
 * [NodeImage]); this object is the only code that sees the bytes.
 *
 * Why a UUID and not `<nodeId>.jpg`: replacing an image and undo both need the old
 * file to stay alive until the editor closes. A per-node name would overwrite the
 * file that undo wants to restore.
 *
 * Decoding runs on the caller's thread (the editor calls it from `Dispatchers.IO`):
 * a 12 MP photo would otherwise jank the canvas. Longest side is capped at
 * [MAX_SIDE] px — enough for 240 dp on a 3× tablet, small enough to decode fast.
 */
internal object NodeImageStore {
    private const val MAX_SIDE = 1280

    /** Decode at most ~2× the target, then scale exactly; a 12 MP source is never held. */
    private const val DECODE_MAX = 2560
    private const val QUALITY = 88

    /**
     * Library / minimap preview: longest side 192 px, cached under
     * `<node-images>/<docId>/.thumbs/<file>`. Generated on first use, so documents
     * that already have images get previews without a migration.
     */
    private const val THUMB_SIDE = 192
    private const val THUMB_QUALITY = 82
    private const val THUMB_DIR = ".thumbs"

    private fun root(context: Context) = File(context.filesDir, "node-images")

    /**
     * Per-document folder. Only letters/digits/-/_ are kept from the id, so a weird
     * id can never escape `node-images/`.
     */
    private fun dir(context: Context, docId: String): File {
        val safe = docId.map { ch ->
            if (ch.isLetterOrDigit() || ch == '-' || ch == '_' || ch == '.') ch else '_'
        }.joinToString("")
        return File(root(context), safe.ifBlank { "default" })
    }

    /** True for a plain file name this store could have written (no path traversal). */
    private fun isSafeName(name: String): Boolean =
        name.isNotEmpty() && name != "." && name != ".." &&
            name.none { it == '/' || it == '\\' }

    /** Imports a picked `content://` image; null on any failure (bad URI, OOM, disk). */
    fun importImage(context: Context, docId: String, uri: String): NodeImage? = runCatching {
        val decoded = ImageDecoder.decodeBitmap(
            ImageDecoder.createSource(context.contentResolver, Uri.parse(uri)),
        ) { decoder, info, _ ->
            val longest = maxOf(info.size.width, info.size.height)
            var sample = 1
            while (longest / sample > DECODE_MAX) sample *= 2
            if (sample > 1) decoder.setTargetSampleSize(sample)
            // Hardware bitmaps cannot be re-encoded to JPEG.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val scaled = scaleDown(decoded, MAX_SIDE)
        if (scaled !== decoded) decoded.recycle()
        val image = store(context, docId, scaled)
        scaled.recycle()
        LogRecorder.i("NODEIMG", "import ok doc=$docId ${image.width}x${image.height}")
        image
    }.getOrElse { failure ->
        LogRecorder.i("NODEIMG", "import failed doc=$docId ${failure.javaClass.simpleName}")
        null
    }

    /** Encodes [bitmap] as `node-images/<docId>/<uuid>.jpg`; caller recycles the bitmap. */
    private fun store(context: Context, docId: String, bitmap: Bitmap): NodeImage {
        val name = "${UUID.randomUUID()}.jpg"
        writeJpeg(bitmap, File(dir(context, docId), name))
        return NodeImage(file = name, width = bitmap.width, height = bitmap.height)
    }

    fun load(context: Context, docId: String, fileName: String): ByteArray? = runCatching {
        if (!isSafeName(fileName)) return null
        File(dir(context, docId), fileName).takeIf { it.isFile }?.readBytes()
    }.getOrNull()

    /**
     * 1.3.52: small cached preview for the home cards and the minimap. A full-size
     * decode per card would show up as jank while scrolling the library, so the
     * longest side is capped at [THUMB_SIDE] and the JPEG is kept next to the source.
     */
    fun loadThumbnail(context: Context, docId: String, fileName: String): ByteArray? = runCatching {
        if (!isSafeName(fileName)) return null
        val folder = dir(context, docId)
        val thumb = File(File(folder, THUMB_DIR), fileName)
        if (thumb.isFile && thumb.length() > 0L) return thumb.readBytes()
        val source = File(folder, fileName)
        if (!source.isFile) return null

        val decoded = ImageDecoder.decodeBitmap(ImageDecoder.createSource(source)) { decoder, info, _ ->
            val longest = maxOf(info.size.width, info.size.height)
            var sample = 1
            while (longest / sample > THUMB_SIDE * 2) sample *= 2
            if (sample > 1) decoder.setTargetSampleSize(sample)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val scaled = scaleDown(decoded, THUMB_SIDE)
        if (scaled !== decoded) decoded.recycle()
        thumb.parentFile?.mkdirs()
        val tmp = File(thumb.parentFile, "${thumb.name}.tmp")
        if (tmp.exists()) tmp.delete()
        tmp.outputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, THUMB_QUALITY, out)
        }
        if (!tmp.renameTo(thumb)) {
            thumb.delete()
            tmp.renameTo(thumb)
        }
        scaled.recycle()
        thumb.readBytes()
    }.getOrNull()

    /** Deletes node-image files the document no longer references (undo-safe: on exit). */
    fun sweep(context: Context, docId: String, used: Set<String>) {
        runCatching {
            val folder = dir(context, docId)
            val files = folder.listFiles() ?: return
            var removed = 0
            files.forEach { file ->
                if (file.isFile && file.name !in used && file.delete()) removed++
            }
            // 1.3.52: the cached previews follow the same rule, or replacing an image
            // would leave its thumbnail behind forever.
            File(folder, THUMB_DIR).listFiles()?.forEach { thumb ->
                if (thumb.isFile && thumb.name !in used && thumb.delete()) removed++
            }
            if (removed > 0) LogRecorder.i("NODEIMG", "sweep doc=$docId removed=$removed")
        }
    }

    /** Drops the whole document folder (permanent delete). */
    fun clear(context: Context, docId: String) {
        runCatching {
            val dir = dir(context, docId)
            if (dir.exists()) {
                val gone = dir.deleteRecursively()
                LogRecorder.i("NODEIMG", "clear doc=$docId ok=$gone")
            }
        }
    }

    /** Scales the longest side down to [max] (never up). Returns the same bitmap if it fits. */
    private fun scaleDown(bitmap: Bitmap, max: Int): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= max) return bitmap
        val ratio = max.toFloat() / longest
        val w = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val h = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }

    /** Atomic write: `.tmp` → rename, then a delete-and-rename fallback. */
    private fun writeJpeg(bitmap: Bitmap, target: File) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        if (tmp.exists()) tmp.delete()
        tmp.outputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, out)
        }
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }
}
