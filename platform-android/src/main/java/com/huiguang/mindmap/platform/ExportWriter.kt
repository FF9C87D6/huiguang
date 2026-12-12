package com.huiguang.mindmap.platform

import android.content.ClipData
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.text.TextPaint
import android.text.TextUtils
import com.huiguang.mindmap.util.ExportResult
import com.huiguang.mindmap.util.PdfPage
import java.io.ByteArrayOutputStream
import java.io.OutputStream

/**
 * P5-4 / P9-4 exports. Everything lands in the public `Download/绘光/` folder through
 * MediaStore, so no storage permission is needed on any supported Android (33+).
 *
 * The UI hands over plain ARGB pixels; PNG encoding and PDF pagination stay here,
 * on the platform side, so `:ui` never sees an `android.graphics.Bitmap`.
 *
 * P9-4 additions: unique names (`_20261205 (1).md`), specific failure messages, and
 * a share sheet that reuses the MediaStore content URI.
 */
object ExportWriter {

    private const val FOLDER = "绘光"
    private const val SHARE_TITLE = "分享导图"

    // A4 landscape in PostScript points (1/72 inch).
    private const val PAGE_W = 842f
    private const val PAGE_H = 595f
    private const val MARGIN = 28f

    /**
     * D12: the header band reserved for the document title, and the footer band for
     * the date. The map is scaled into what is left, so a captioned sheet never
     * pushes the drawing off the page.
     */
    private const val HEADER_H = 28f
    private const val FOOTER_H = 20f
    private const val TITLE_SIZE = 12f
    private const val FOOTER_SIZE = 8.5f
    private const val INK = 0xFF2B3036.toInt()
    private const val INK_SOFT = 0xFF8A9099.toInt()

    fun saveText(context: Context, fileName: String, mimeType: String, text: String): ExportResult =
        save(context, fileName, mimeType) { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
        }

    /** D13 (N22): text into a subfolder of Download/绘光/ (e.g. "全部导出/md"). */
    fun saveTextInFolder(context: Context, folder: String, fileName: String, mimeType: String, text: String): ExportResult =
        save(context, fileName, mimeType, folder) { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
        }

    /** A2: `.xmind` and other binary payloads (the writer above already takes bytes). */
    fun saveBytes(context: Context, fileName: String, mimeType: String, bytes: ByteArray): ExportResult =
        save(context, fileName, mimeType) { out -> out.write(bytes) }

    fun savePng(context: Context, fileName: String, width: Int, height: Int, argb: IntArray): ExportResult {
        val bitmap = bitmapOf(width, height, argb)
            ?: return ExportResult.fail("图片尺寸无效或内存不足")
        return try {
            save(context, fileName, "image/png") { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    error("PNG compression failed")
                }
            }
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * A4 landscape, **one page** — the whole map always lands on page 1.
     *
     * The scale is the tighter of width/height, so nothing is cropped and the aspect
     * ratio is kept; the drawing is centred inside the margins and the leftover space
     * just stays blank. Upscaling is capped at 2x so a tiny map does not become
     * blurry blocks, and a very tall map shrinks instead of being sliced across pages.
     *
     * D12: [title] prints as a header line and [date] as a footer, and the drawing is
     * fitted into the space between them.
     */
    fun savePdf(
        context: Context,
        fileName: String,
        width: Int,
        height: Int,
        argb: IntArray,
        title: String = "",
        date: String = "",
    ): ExportResult = savePdfTo(context, "", fileName, width, height, argb, title, date)

    /** D13 (N22): one A4-landscape PDF into a subfolder of Download/绘光/. */
    fun savePdfInFolder(
        context: Context,
        folder: String,
        fileName: String,
        width: Int,
        height: Int,
        argb: IntArray,
        title: String = "",
        date: String = "",
    ): ExportResult = savePdfTo(context, folder, fileName, width, height, argb, title, date)

    private fun savePdfTo(
        context: Context,
        subfolder: String,
        fileName: String,
        width: Int,
        height: Int,
        argb: IntArray,
        title: String = "",
        date: String = "",
    ): ExportResult {
        val bitmap = bitmapOf(width, height, argb)
            ?: return ExportResult.fail("图片尺寸无效或内存不足")
        return try {
            val document = PdfDocument()
            val bytes = ByteArrayOutputStream()
            try {
                val hasTitle = title.isNotBlank()
                val headerH = if (hasTitle) HEADER_H else 0f
                val contentW = PAGE_W - MARGIN * 2f
                val contentTop = MARGIN + headerH
                val contentH = PAGE_H - contentTop - MARGIN - FOOTER_H
                val scale = minOf(contentW / width, contentH / height).coerceIn(0.02f, 2f)
                val drawW = width * scale
                val drawH = height * scale
                // Centre the drawing in the printable area; leftover is margin.
                val left = MARGIN + (contentW - drawW) / 2f
                val top = contentTop + (contentH - drawH) / 2f
                val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
                val page = document.startPage(
                    PdfDocument.PageInfo.Builder(PAGE_W.toInt(), PAGE_H.toInt(), 1).create(),
                )
                page.canvas.drawBitmap(
                    bitmap,
                    Rect(0, 0, width, height),
                    RectF(left, top, left + drawW, top + drawH),
                    paint,
                )
                drawCaptions(page.canvas, title, date, contentW)
                document.finishPage(page)
                document.writeTo(bytes)
            } finally {
                document.close()
            }
            save(context, fileName, "application/pdf", subfolder) { out ->
                bytes.writeTo(out)
            }
        } catch (e: Exception) {
            LogRecorder.i("EXPORT", "pdf failed ${e.javaClass.simpleName}: ${e.message}")
            ExportResult.fail("PDF 生成失败：${e.message ?: e.javaClass.simpleName}")
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * D12: title + hairline at the top, brand + date at the bottom. The title is
     * ellipsised instead of wrapped — one line keeps the reserved band exact, so the
     * map's scale does not depend on the title's length.
     */
    private fun drawCaptions(canvas: android.graphics.Canvas, title: String, date: String, contentW: Float) {
        if (title.isNotBlank()) {
            // TextPaint (not Paint) because TextUtils.ellipsize needs one; the title is
            // clipped to one line so the reserved header band stays exact.
            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = INK
                textSize = TITLE_SIZE
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val text = TextUtils.ellipsize(title, titlePaint, contentW, TextUtils.TruncateAt.END)
            canvas.drawText(text, 0, text.length, MARGIN, MARGIN + 14f, titlePaint)
            val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x1F000000
                strokeWidth = 0.8f
            }
            canvas.drawLine(
                MARGIN, MARGIN + HEADER_H - 8f,
                MARGIN + contentW, MARGIN + HEADER_H - 8f,
                rule,
            )
        }
        val footerTop = PAGE_H - MARGIN - FOOTER_H
        if (date.isNotBlank()) {
            val footer = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = INK_SOFT
                textSize = FOOTER_SIZE
            }
            canvas.drawText("绘光 · 本地导出", MARGIN, footerTop + 12f, footer)
            val width = footer.measureText(date)
            canvas.drawText(date, MARGIN + contentW - width, footerTop + 12f, footer)
        }
    }

    /**
     * A2: one document per page, same A4-landscape page/scale rules as [savePdf].
     * Used by 设置 → 导出全部（PDF）; the caller has already rendered the images.
     */
    fun savePdfPages(context: Context, fileName: String, pages: List<PdfPage>): ExportResult {
        if (pages.isEmpty()) return ExportResult.fail("没有可导出的文档")
        val document = PdfDocument()
        val bytes = ByteArrayOutputStream()
        try {
            val contentW = PAGE_W - MARGIN * 2f
            val contentH = PAGE_H - MARGIN * 2f
            val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            pages.forEachIndexed { index, pdfPage ->
                val bitmap = bitmapOf(pdfPage.width, pdfPage.height, pdfPage.argb)
                    ?: return ExportResult.fail("第 ${index + 1} 页尺寸无效或内存不足")
                try {
                    val scale = minOf(
                        contentW / pdfPage.width,
                        contentH / pdfPage.height,
                    ).coerceIn(0.02f, 2f)
                    val drawW = pdfPage.width * scale
                    val drawH = pdfPage.height * scale
                    val left = MARGIN + (contentW - drawW) / 2f
                    val top = MARGIN + (contentH - drawH) / 2f
                    val page = document.startPage(
                        PdfDocument.PageInfo.Builder(PAGE_W.toInt(), PAGE_H.toInt(), index + 1).create(),
                    )
                    page.canvas.drawBitmap(
                        bitmap,
                        Rect(0, 0, pdfPage.width, pdfPage.height),
                        RectF(left, top, left + drawW, top + drawH),
                        paint,
                    )
                    document.finishPage(page)
                } finally {
                    bitmap.recycle()
                }
            }
            document.writeTo(bytes)
        } catch (e: Exception) {
            LogRecorder.i("EXPORT", "pdf batch failed ${e.javaClass.simpleName}: ${e.message}")
            return ExportResult.fail("PDF 生成失败：${e.message ?: e.javaClass.simpleName}")
        } finally {
            document.close()
        }
        return save(context, fileName, "application/pdf") { out -> bytes.writeTo(out) }
    }

    /**
     * Opens the system share sheet for a file already written by [save]. The
     * MediaStore URI grants read access to the chosen app, so no FileProvider and no
     * extra dependency are needed.
     */
    fun share(context: Context, fileName: String, mimeType: String): Boolean {
        val uri = findUri(context, fileName)
        if (uri == null) {
            LogRecorder.i("EXPORT", "share: file not found name=$fileName")
            return false
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, fileName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, SHARE_TITLE).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrElse {
            LogRecorder.i("EXPORT", "share failed ${it.javaClass.simpleName}: ${it.message}")
            false
        }
    }

    private fun bitmapOf(width: Int, height: Int, argb: IntArray): Bitmap? {
        if (width <= 0 || height <= 0 || argb.size < width * height) return null
        return runCatching {
            Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888)
        }.getOrNull()
    }

    /**
     * Inserts a pending MediaStore row, lets [write] fill it, then clears the pending
     * flag. A failure deletes the half-written row instead of leaving a 0-byte file.
     * The file name is made unique first, so exporting twice a day gives `(1)`, `(2)`…
     */
    private fun save(
        context: Context,
        requestedName: String,
        mimeType: String,
        subfolder: String = "",
        write: (OutputStream) -> Unit,
    ): ExportResult {
        val fileName = uniqueName(context, requestedName)
        val resolver = context.contentResolver
        val relativePath = Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER +
            (if (subfolder.isBlank()) "" else "/" + subfolder)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                relativePath,
            )
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = try {
            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        } catch (e: Exception) {
            LogRecorder.i("EXPORT", "insert failed ${e.javaClass.simpleName}: ${e.message}")
            return ExportResult.fail(userMessage(e))
        } ?: return ExportResult.fail("系统下载目录不可用")

        return try {
            resolver.openOutputStream(uri)?.use(write) ?: error("无法打开输出流")
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            ExportResult.ok(
                "Download/$FOLDER/${if (subfolder.isBlank()) "" else subfolder + "/"}$fileName",
            )
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            LogRecorder.i("EXPORT", "save failed file=$fileName ${e.javaClass.simpleName}: ${e.message}")
            ExportResult.fail(userMessage(e))
        }
    }

    private fun uniqueName(context: Context, requested: String): String {
        val dot = requested.lastIndexOf('.')
        val base = if (dot > 0) requested.substring(0, dot) else requested
        val ext = if (dot > 0) requested.substring(dot) else ""
        var candidate = requested
        var index = 1
        while (exists(context, candidate)) {
            candidate = "$base ($index)$ext"
            index++
        }
        return candidate
    }

    private fun exists(context: Context, fileName: String): Boolean = runCatching {
        context.contentResolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
            arrayOf(fileName, downloadPathLike()),
            null,
        )?.use { it.count > 0 } ?: false
    }.getOrDefault(false)

    private fun findUri(context: Context, fileName: String): Uri? = runCatching {
        context.contentResolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
            arrayOf(fileName, downloadPathLike()),
            "${MediaStore.MediaColumns.DATE_ADDED} DESC",
        )?.use { cursor ->
            if (!cursor.moveToFirst()) {
                null
            } else {
                ContentUris.withAppendedId(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    cursor.getLong(0),
                )
            }
        }
    }.getOrNull()

    private fun downloadPathLike(): String =
        Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER + "%"

    private fun userMessage(e: Exception): String {
        val message = e.message.orEmpty()
        return when {
            e is SecurityException -> "没有写入下载目录的权限"
            message.contains("ENOSPC", ignoreCase = true) ||
                message.contains("No space", ignoreCase = true) ||
                message.contains("space left", ignoreCase = true) -> "存储空间不足"
            e is IllegalArgumentException -> "文件名不合法"
            else -> "写入失败：${message.ifBlank { e.javaClass.simpleName }}"
        }
    }
}
