package com.huiguang.mindmap.platform

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.huiguang.mindmap.util.PdfExtract
import com.huiguang.mindmap.util.PdfLine
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.io.InputStream

/**
 * 1.3.13: PDF text-layer extraction.
 *
 * The PDF library never leaves this file (`:ui` sees only [PdfExtract] / [PdfLine]).
 * Font size is captured per line because the rules in `:core PdfOutline` use it as the
 * only heading signal a text layer carries.
 *
 * Blocking on purpose: parsing a 30-page PDF takes tens of milliseconds to a few
 * hundred; the caller runs this on a background thread (see `HomeScreen`).
 */
object PdfTextReader {

    /** Above this, give up: a 500-page scan is not what this entry is for. */
    private const val MAX_PAGES = 200

    fun read(context: Context, uri: String): PdfExtract = try {
        PDFBoxResourceLoader.init(context.applicationContext)
        val parsed = context.contentResolver.openInputStream(Uri.parse(uri))
            ?: return PdfExtract(error = "打不开这个文件")
        parsed.use { extract(displayName(context, Uri.parse(uri)), it) }
    } catch (e: Exception) {
        failure(e)
    }

    /** Same path for a file we wrote ourselves (debug self-test). */
    fun readFile(context: Context, file: File): PdfExtract = try {
        PDFBoxResourceLoader.init(context.applicationContext)
        file.inputStream().use { extract(file.name, it) }
    } catch (e: Exception) {
        failure(e)
    }

    private fun extract(fileName: String?, stream: InputStream): PdfExtract =
        PDDocument.load(stream).use { doc ->
            if (doc.numberOfPages > MAX_PAGES) {
                PdfExtract(
                    fileName = fileName,
                    pageCount = doc.numberOfPages,
                    error = "页数太多（${doc.numberOfPages} 页），最多 $MAX_PAGES 页",
                )
            } else {
                val stripper = SizeCapturingStripper()
                stripper.sortByPosition = true
                stripper.startPage = 1
                stripper.endPage = doc.numberOfPages
                stripper.getText(doc)   // fills `captured`
                val lines = stripper.captured
                    .filter { it.text.isNotBlank() }
                    .map { PdfLine(it.text, it.sizePt, it.page, it.cx, it.cy) }
                PdfExtract(fileName = fileName, pageCount = doc.numberOfPages, lines = lines)
            }
        }

    private fun failure(e: Exception): PdfExtract {
        LogRecorder.i("PDF", "read failed ${e.javaClass.simpleName}: ${e.message}")
        return PdfExtract(error = "读取 PDF 失败：${e.message ?: e.javaClass.simpleName}")
    }

    private fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()

    /** One stripped line plus the size it was drawn with. */
    private data class Captured(
        val text: String,
        val sizePt: Float,
        val page: Int,
        val cx: Float,
        val cy: Float,
    )

    /**
     * `writeString` is called once per visual line, with the glyph positions — the
     * largest font size in the line is the one a heading would use, and a line mixing
     * sizes is a heading with a following body run, so the max is the right choice.
     */
    private class SizeCapturingStripper : PDFTextStripper() {
        val captured = mutableListOf<Captured>()
        private var page = 1

        override fun startPage(page: PDPage) {
            this.page = currentPageNo
            super.startPage(page)
        }

        override fun writeString(text: String, textPositions: List<TextPosition>) {
            if (text.isNotBlank()) {
                val size = textPositions.maxOfOrNull { it.fontSizeInPt } ?: 0f
                // Geometric centre of the line — the radial-order rules use it to sort
                // "centre + spokes" layouts (mind-map style PDFs) by branch.
                val first = textPositions.firstOrNull()
                val last = textPositions.lastOrNull()
                val cx = if (first != null && last != null) {
                    (first.xDirAdj + last.xDirAdj + last.widthDirAdj) / 2f
                } else {
                    0f
                }
                val cy = first?.yDirAdj ?: 0f
                captured.add(Captured(text.trim(), size, page, cx, cy))
            }
            super.writeString(text, textPositions)
        }
    }
}
