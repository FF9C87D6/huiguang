package com.huiguang.mindmap.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import com.huiguang.mindmap.platform.ppocr.PpOcr
import com.huiguang.mindmap.platform.ppocr.PpocrV6Gpu
import com.huiguang.mindmap.util.OcrImageResult
import com.huiguang.mindmap.util.OcrTextLine
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * P1.51: scanned PDF -> one bitmap per page -> the same PP-OCRv6 pipeline as
 * [ImageOcr] -> text.
 *
 * A PDF with a **text layer** goes through `PdfTextReader` instead (seconds, keeps
 * the font-size hierarchy); this is the fallback for scans, where `PdfRenderer`
 * rasterises each page. 150 dpi, long side <= 2000 px -- the same input envelope
 * the measured page OCR works at.
 *
 * The runtime is created once for the whole document: building the two graphs per
 * page would add ~2.5 s each. [MAX_PAGES] caps the work; the result reports
 * `pages` / `pageTotal` so the UI can say "前 N/M 页".
 */
internal object PdfOcr {

    private const val TARGET_DPI = 150f
    private const val MAX_SIDE = 2000
    private const val MAX_PAGES = 30

    private val main = Handler(Looper.getMainLooper())
    private val busy = AtomicBoolean(false)

    /**
     * [onProgress] is called on the main thread after each page with
     * `(pagesDone, pagesInDocument)`.
     */
    fun run(
        context: Context,
        uri: String,
        modelId: String,
        onProgress: (done: Int, total: Int) -> Unit,
        listener: (OcrImageResult) -> Unit,
    ): Boolean {
        if (!busy.compareAndSet(false, true)) {
            listener(OcrImageResult(error = "上一次识别还在跑，等它结束"))
            return false
        }
        Thread({
            // A PDF renderer needs a seekable descriptor; a SAF URI may be a pipe.
            val cache = File(context.cacheDir, "ocr-pdf-${System.nanoTime()}.pdf")
            val result = try {
                context.contentResolver.openInputStream(Uri.parse(uri))?.use { input ->
                    cache.outputStream().use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("打不开这个文件")
                runFile(context, cache, modelId) { done, total ->
                    main.post { onProgress(done, total) }
                }
            } catch (t: Throwable) {
                LogRecorder.i("PPOCR", "pdf ocr failed: ${t.javaClass.simpleName}: ${t.message}")
                OcrImageResult(error = pdfError(t))
            } finally {
                busy.set(false)
                cache.delete()
            }
            main.post { listener(result) }
        }, "ppocr-pdf").apply { isDaemon = true }.start()
        return true
    }

    /** Blocks on the calling worker thread; the self-test calls this directly. */
    fun runFile(
        context: Context,
        file: File,
        modelId: String,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): OcrImageResult {
        val dir = ImageOcr.modelDir(context, modelId)
        if (!ImageOcr.modelFilesPresent(dir)) {
            return OcrImageResult(
                error = "OCR 模型未就绪：先到「AI 模型」把 PP-OCRv6 Small 下载或导入",
            )
        }
        val vocabulary = PpocrV6Gpu.loadVocabulary(File(dir, "characters.json"))
        val startedAt = System.nanoTime()
        val lines = ArrayList<OcrTextLine>()
        val pageTexts = ArrayList<String>()
        var firstWidth = 0
        var firstHeight = 0
        var processed = 0
        var pageTotal = 0

        val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        try {
            PdfRenderer(descriptor).use { renderer ->
                pageTotal = renderer.pageCount
                val limit = min(pageTotal, MAX_PAGES)
                if (limit > 0) {
                    // CPU is the measured default for whole pages (see ImageOcr); one
                    // runtime for the document, closed by `use`.
                    PpocrV6Gpu(dir, useGpu = false).use { runtime ->
                        for (index in 0 until limit) {
                            renderer.openPage(index).use { page ->
                                val scale = min(
                                    TARGET_DPI / 72f,
                                    MAX_SIDE.toFloat() / max(page.width, page.height).coerceAtLeast(1),
                                )
                                val width = max(1, (page.width * scale).roundToInt())
                                val height = max(1, (page.height * scale).roundToInt())
                                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                                try {
                                    // Scans usually come with a white page background; if a
                                    // page really is transparent, white is the honest guess.
                                    bitmap.eraseColor(Color.WHITE)
                                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    val pageLines = PpOcr.run(
                                        runtime,
                                        vocabulary,
                                        ImageOcr.toRgb(bitmap),
                                        width,
                                        height,
                                    ) { message -> LogRecorder.i("PPOCR", message) }
                                    if (processed == 0) {
                                        firstWidth = width
                                        firstHeight = height
                                    }
                                    lines += pageLines.map { OcrTextLine(it.text, it.score) }
                                    pageTexts += pageLines.joinToString("\n") { it.text }
                                } finally {
                                    bitmap.recycle()
                                }
                            }
                            processed++
                            onProgress(processed, pageTotal)
                        }
                    }
                }
            }
        } finally {
            descriptor.close()
        }
        if (pageTotal == 0) return OcrImageResult(error = "这个 PDF 没有页面")

        val totalMs = (System.nanoTime() - startedAt) / 1e6
        LogRecorder.i(
            "PPOCR",
            "pdf ocr: $processed/$pageTotal pages, ${lines.size} lines, " +
                "${"%.0f".format(totalMs)} ms",
        )
        return OcrImageResult(
            lines = lines,
            totalMs = totalMs,
            backend = "CPU",
            width = firstWidth,
            height = firstHeight,
            pages = processed,
            pageTotal = pageTotal,
            // One blank line between pages keeps the text readable in the editor
            // without the user having to know where a page ends.
            text = pageTexts.joinToString("\n\n"),
        )
    }

    private fun pdfError(t: Throwable): String = when {
        t is SecurityException -> "这个 PDF 有密码，暂不支持直接识别"
        t.message?.contains("password", ignoreCase = true) == true ->
            "这个 PDF 有密码，暂不支持直接识别"
        else -> "PDF 识别失败：${t.javaClass.simpleName}: ${t.message}"
    }
}
