package com.huiguang.mindmap.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.net.Uri
import com.huiguang.mindmap.util.AvatarSource
import java.io.File

/**
 * N9 (本地名片): the profile avatar.
 *
 * One JPEG under `filesDir/profile/avatar.jpg` — square, capped at [MAX_SIDE] px, so
 * the settings page decodes a few tens of KB instead of a 12 MP camera shot.
 *
 * 1.3.46 (D4): the square is no longer centre-cropped here. [prepare] decodes the
 * picked image into a cache file and reports its size; the UI shows a crop frame over
 * those bytes and calls [commit] with the rectangle the user chose. Everything
 * Android (ContentResolver, Bitmap, EXIF orientation via [ImageDecoder]) stays in
 * this module; the UI only ever sees [AvatarSource] numbers and encoded bytes.
 */
internal object ProfileStore {
    /** 56 dp on screen is ~150 px at 2.6x; 512 keeps it sharp on any tablet. */
    private const val MAX_SIDE = 512

    /** The crop screen needs pixels to pan around, but a 12 MP source is wasted. */
    private const val SOURCE_MAX = 2048
    private const val QUALITY = 90

    private fun dir(context: Context) = File(context.filesDir, "profile")

    fun file(context: Context): File = File(dir(context), "avatar.jpg")

    private fun sourceFile(context: Context) = File(context.cacheDir, "avatar-source.png")

    /**
     * 1.3.46: decode [uri] (EXIF orientation applied, longest side ≤ [SOURCE_MAX])
     * into `cacheDir/avatar-source.png` and hand the pixel size to the crop screen.
     * Null when the image cannot be opened or decoded.
     */
    fun prepare(context: Context, uri: String): AvatarSource? = runCatching {
        val decoded = ImageDecoder.decodeBitmap(
            ImageDecoder.createSource(context.contentResolver, Uri.parse(uri)),
        ) { decoder, info, _ ->
            val longest = maxOf(info.size.width, info.size.height)
            var sample = 1
            while (longest / sample > SOURCE_MAX) sample *= 2
            if (sample > 1) decoder.setTargetSampleSize(sample)
            // Hardware bitmaps cannot be cropped or re-encoded.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val out = sourceFile(context)
        out.outputStream().use { decoded.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val size = AvatarSource(decoded.width, decoded.height)
        decoded.recycle()
        LogRecorder.i("PROFILE", "avatar source prepared: ${size.width}x${size.height}")
        size
    }.getOrElse { failure ->
        LogRecorder.i("PROFILE", "avatar prepare failed: ${failure.javaClass.simpleName}")
        null
    }

    /** 1.3.46: the prepared source bytes, so the crop screen can draw it. */
    fun sourceBytes(context: Context): ByteArray? = runCatching {
        sourceFile(context).takeIf { it.isFile }?.readBytes()
    }.getOrNull()

    /**
     * 1.3.46: crop the prepared source to `size`×`size` at ([left], [top]), scale it
     * to at most [MAX_SIDE] and write `avatar.jpg` atomically. The rectangle is
     * clamped to the image, so a rounding error at an edge cannot throw.
     */
    fun commit(context: Context, left: Int, top: Int, size: Int): Boolean {
        val written = commitTo(context, left, top, size, file(context))
        if (written) {
            sourceFile(context).delete()
            LogRecorder.i("PROFILE", "avatar saved: ${file(context).length()} B")
        } else {
            LogRecorder.i("PROFILE", "avatar commit failed (rect=($left,$top) size=$size)")
        }
        return written
    }

    /** 1.3.46: crop cancelled — drop the cache copy. */
    fun cancel(context: Context) {
        runCatching { sourceFile(context).delete() }
    }

    /** [commit] with an explicit target file (used by the self-test). */
    private fun commitTo(
        context: Context,
        left: Int,
        top: Int,
        size: Int,
        target: File,
    ): Boolean = runCatching {
        val src = sourceFile(context)
        if (!src.isFile) return false
        val decoded = ImageDecoder.decodeBitmap(ImageDecoder.createSource(src)) { decoder, _, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val side = size.coerceIn(1, minOf(decoded.width, decoded.height))
        val x = left.coerceIn(0, decoded.width - side)
        val y = top.coerceIn(0, decoded.height - side)
        var current = Bitmap.createBitmap(decoded, x, y, side, side)
        if (current !== decoded) decoded.recycle()
        if (maxOf(current.width, current.height) > MAX_SIDE) {
            val scaled = Bitmap.createScaledBitmap(current, MAX_SIDE, MAX_SIDE, true)
            if (scaled !== current) {
                current.recycle()
                current = scaled
            }
        }
        writeJpeg(current, target)
        current.recycle()
        true
    }.getOrElse { false }

    /** Atomic write: `.tmp` → rename, then a delete-and-rename fallback. */
    private fun writeJpeg(bitmap: Bitmap, target: File) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        if (tmp.exists()) tmp.delete()
        tmp.outputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, out)
        }
        if (!tmp.renameTo(target)) {
            // Some filesystems refuse rename-over-an-existing-file.
            target.delete()
            tmp.renameTo(target)
        }
    }

    fun load(context: Context): ByteArray? = runCatching {
        file(context).takeIf { it.isFile }?.readBytes()
    }.getOrNull()

    fun delete(context: Context) {
        runCatching { file(context).delete() }
    }
}
