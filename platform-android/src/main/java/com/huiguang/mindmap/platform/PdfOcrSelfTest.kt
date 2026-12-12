package com.huiguang.mindmap.platform

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * P1.51: end-to-end check of the **scanned-PDF** path without the system picker.
 *
 * The real entry is SAF's document picker, which belongs to another app and cannot
 * be automated (see `交接/06`). This draws a Chinese page with `PdfDocument`,
 * rasterises it back through [PdfOcr] and reports the recognised lines, so the
 * release-build traps (PdfRenderer, the tflite pipeline, the model directory) are
 * exercised on device.
 */
internal object PdfOcrSelfTest {

    private const val FILE = "pdf-ocr-self-test.pdf"

    private val main = Handler(Looper.getMainLooper())
    private val busy = AtomicBoolean(false)

    fun run(context: Context, modelId: String, listener: (String) -> Unit) {
        if (!busy.compareAndSet(false, true)) {
            listener("上一次自检还在跑，等它结束")
            return
        }
        Thread({
            val report = try {
                build(context, modelId)
            } catch (t: Throwable) {
                "自检异常：${t.javaClass.simpleName}: ${t.message}"
            } finally {
                busy.set(false)
            }
            LogRecorder.i("PPOCR", "pdf self-test: ${report.take(400)}")
            main.post { listener(report) }
        }, "ppocr-pdf-self-test").apply { isDaemon = true }.start()
    }

    private fun build(context: Context, modelId: String): String {
        val file = File(context.filesDir, FILE)
        return try {
            writeSample(file)
            val result = PdfOcr.runFile(context, file, modelId)
            val error = result.error
            if (error != null) {
                "识别失败：$error"
            } else {
                val expected = listOf("绘光导图", "本地 OCR 自检", "2026-12-07", "扫描件 PDF 识别")
                val joined = normalize(result.lines.joinToString("") { it.text })
                val hit = expected.count { normalize(it) in joined }
                buildString {
                    append("pages=${result.pages}/${result.pageTotal} lines=${result.lines.size}")
                    append(" 命中 $hit/${expected.size} · ${"%.0f".format(result.totalMs)} ms\n")
                    result.lines.forEachIndexed { index, line ->
                        append("第 ${index + 1} 行 \"${line.text}\"\n")
                    }
                }.trimEnd()
            }
        } finally {
            file.delete()
        }
    }

    /** The recogniser drops spaces; compare without them. */
    private fun normalize(text: String): String = text.filterNot { it.isWhitespace() }

    private fun writeSample(file: File) {
        val document = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
            val page = document.startPage(pageInfo)
            try {
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.BLACK
                    textSize = 28f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                }
                listOf("绘光导图", "本地 OCR 自检", "2026-12-07", "扫描件 PDF 识别")
                    .forEachIndexed { index, text ->
                        canvas.drawText(text, 56f, 120f + index * 90f, paint)
                    }
            } finally {
                document.finishPage(page)
            }
            file.outputStream().use { document.writeTo(it) }
        } finally {
            document.close()
        }
    }
}
