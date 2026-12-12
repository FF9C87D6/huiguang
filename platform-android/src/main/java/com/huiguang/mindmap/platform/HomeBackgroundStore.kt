package com.huiguang.mindmap.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.File

/**
 * U3 (N3): the home page's custom backdrop.
 *
 * One JPEG under `filesDir/home/background.jpg`, long edge ≤ [MAX_SIDE] px. The image
 * is drawn **opaque** on purpose: the user plan says the background must not carry an
 * alpha channel (a transparent PNG would let the mesh show through in patches and make
 * the glass cards sample something unpredictable), so every source is flattened onto
 * white first.
 *
 * Decoding/EXIF stays in this module; `:ui` only ever sees encoded bytes and decodes
 * them with Compose's own `decodeToImageBitmap`.
 */
internal object HomeBackgroundStore {
    /**
     * 2048 px covers a 3048 px-wide tablet at 0.67x — the layer is drawn with
     * `ContentScale.Crop`, so anything larger is wasted memory on every recomposition.
     */
    private const val MAX_SIDE = 2048
    private const val QUALITY = 88

    private fun dir(context: Context) = File(context.filesDir, "home")

    fun file(context: Context): File = File(dir(context), "background.jpg")

    /** Reads [uri], flattens alpha onto white, scales it down and stores it. */
    fun save(context: Context, uri: String): Boolean = runCatching {
        val decoded = ImageDecoder.decodeBitmap(
            ImageDecoder.createSource(context.contentResolver, Uri.parse(uri)),
        ) { decoder, info, _ ->
            val longest = maxOf(info.size.width, info.size.height)
            var sample = 1
            while (longest / sample > MAX_SIDE) sample *= 2
            if (sample > 1) decoder.setTargetSampleSize(sample)
            // Hardware bitmaps cannot be drawn onto the flattening canvas.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val flat = flattenOnWhite(decoded)
        if (flat !== decoded) decoded.recycle()
        val target = file(context)
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        if (tmp.exists()) tmp.delete()
        tmp.outputStream().use { out ->
            flat.compress(Bitmap.CompressFormat.JPEG, QUALITY, out)
        }
        val size = "${flat.width}x${flat.height}"
        flat.recycle()
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
        LogRecorder.i("HOME_BG", "saved $size ${target.length()} B")
        true
    }.getOrElse { failure ->
        LogRecorder.i("HOME_BG", "save failed: ${failure.javaClass.simpleName}: ${failure.message}")
        false
    }

    /**
     * Draws [source] onto an opaque white bitmap. A no-op when the source is already
     * opaque and within [MAX_SIDE] (the bitmap is then returned as-is).
     */
    private fun flattenOnWhite(source: Bitmap): Bitmap {
        val needsScale = maxOf(source.width, source.height) > MAX_SIDE
        if (!source.hasAlpha() && !needsScale) return source
        val scale = if (needsScale) {
            MAX_SIDE.toFloat() / maxOf(source.width, source.height)
        } else {
            1f
        }
        val w = (source.width * scale).toInt().coerceAtLeast(1)
        val h = (source.height * scale).toInt().coerceAtLeast(1)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(
            source,
            android.graphics.Rect(0, 0, source.width, source.height),
            android.graphics.RectF(0f, 0f, w.toFloat(), h.toFloat()),
            android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG),
        )
        return out
    }

    fun load(context: Context): ByteArray? = runCatching {
        file(context).takeIf { it.isFile }?.readBytes()
    }.getOrNull()

    fun delete(context: Context) {
        runCatching { file(context).delete() }
    }
}
