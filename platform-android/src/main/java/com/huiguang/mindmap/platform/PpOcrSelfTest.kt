package com.huiguang.mindmap.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import com.huiguang.mindmap.platform.ppocr.OcrGraph
import com.huiguang.mindmap.platform.ppocr.PpOcr
import com.huiguang.mindmap.platform.ppocr.PpocrV6Gpu
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * P7-2 self-test: PP-OCRv6 Small on LiteRT (GPU FP32).
 *
 * Scope: a synthetic 640x640 page goes through the **complete** pipeline --
 * DB post-processing (threshold, components, min-area rect, unclip), PaddleX
 * read order and perspective crops, then REC + greedy CTC -- reporting per-line
 * timings and whether each line matches the text that was drawn.
 */
internal object PpOcrSelfTest {

    const val MODEL_ID = "pp-ocrv6-small"

    private const val PAGE = 640
    private const val TEXTSIZE = 40f
    private const val PAD = 10

    private val main = Handler(Looper.getMainLooper())
    private val busy = AtomicBoolean(false)

    fun run(context: Context, listener: (String) -> Unit) {
        if (!busy.compareAndSet(false, true)) {
            listener("上一次自检还在跑，等它结束")
            return
        }
        Thread({
            val result = try {
                runBlocking(context)
            } catch (t: Throwable) {
                "自检异常：${t.javaClass.simpleName}: ${t.message}"
            } finally {
                busy.set(false)
            }
            LogRecorder.i("PPOCR", "self-test result: ${result.take(400)}")
            main.post { listener(result) }
        }, "ppocr-self-test").apply { isDaemon = true }.start()
    }

    private fun runBlocking(context: Context): String {
        val dir = File(context.filesDir, "models/$MODEL_ID")
        val det = File(dir, "ppocrv6_small_det_640_fp32.tflite")
        val rec = File(dir, "ppocrv6_small_rec_320_fp32.tflite")
        val vocab = File(dir, "characters.json")
        if (!det.isFile) return "模型未就绪：${det.absolutePath}"
        if (!rec.isFile) return "识别模型未就绪：${rec.absolutePath}"
        if (!vocab.isFile) return "字典未就绪：${vocab.absolutePath}"

        val page = renderPage()
        val report = StringBuilder()
        val startedAt = System.nanoTime()

        PpocrV6Gpu(dir).use { runtime ->
            // 1.3.135 (D11): say which recognizer width this install can reach, so the
            // long-line numbers below can be read as "960" or "still 640".
            val widest = runtime.widestRecognizer
            val wideState = if (widest >= 960) "已安装" else "未安装"
            report.append("识别图宽度 ${widest}px（rec_960 $wideState）\n")
            val prepareMs = runtime.prepare(OcrGraph.DET_640)
            report.append("DET640 建图 ${fmt(prepareMs)} ms\n")

            val detOut = runtime.detect(page.rgb)
            val probs = detOut.probabilities
            var hot02 = 0
            var hot045 = 0
            var minX = PAGE
            var minY = PAGE
            var maxX = -1
            var maxY = -1
            for (y in 0 until PAGE) {
                val row = y * PAGE
                for (x in 0 until PAGE) {
                    val p = probs[row + x]
                    if (p < 0.2f) continue
                    hot02++
                    if (p < 0.45f) continue
                    hot045++
                    if (x < minX) minX = x
                    if (y < minY) minY = y
                    if (x > maxX) maxX = x
                    if (y > maxY) maxY = y
                }
            }
            val box = if (maxX < 0) "无" else "($minX,$minY)-($maxX,$maxY)"
            report.append(
                "DET 推理 ${fmt(detOut.runAndReadbackMs)} ms · >0.2 ${hot02}px · >0.45 ${hot045}px · 热区 $box\n",
            )

            val vocabulary = PpocrV6Gpu.loadVocabulary(vocab)
            val known = page.lines.map { it.text }
            val lines = PpOcr.run(runtime, vocabulary, page.rgb, PAGE, PAGE) { message ->
                LogRecorder.i("PPOCR", message)
            }
            // 1.3.136: match by text, not by index. The GPU detector occasionally drops
            // a line, and the old positional comparison then reported "0/5" even though
            // every recognised line was correct — the numbers have to survive that.
            val matched = BooleanArray(known.size)
            var hit = 0
            lines.forEachIndexed { index, line ->
                val text = line.text.trim()
                val bestIndex = known.indices
                    .filter { !matched[it] }
                    .maxByOrNull { lcs(text, known[it]) } ?: -1
                val bestScore = if (bestIndex >= 0) lcs(text, known[bestIndex]) else 0
                val expected = known.getOrNull(bestIndex)
                val ok = bestIndex >= 0 && bestScore == known[bestIndex].length
                if (ok) {
                    matched[bestIndex] = true
                    hit++
                }
                val score = line.score?.let { "%.3f".format(it) } ?: "-"
                report.append(
                    "第 ${index + 1} 行 ${fmt(line.detectMs)} ms + ${fmt(line.recognizeMs)} ms：" +
                        "\"${line.text}\" (score $score)" +
                        if (ok) "" else "  ← 最像 \"$expected\"（LCS $bestScore/${expected?.length ?: 0}）\n",
                )
            }
            val totalMs = (System.nanoTime() - startedAt) / 1e6
            report.append(
                "整页 ${lines.size} 行 · 命中 $hit/${known.size} · 合计 ${fmt(totalMs)} ms",
            )

            // 1.3.26: long-line section. The page above is 640 wide, so its lines never
            // reach the slicer; these three lines are wider than the 640 graph, which is
            // what produces the duplicated / dropped characters users reported.
            report.append("\n\n— 长行（1000px 页，单行宽于 640）—\n")
            report.append(longLineReport(runtime, vocabulary))
        }
        return report.toString()
    }

    // ---------- 1.3.26: long-line slicing probe ----------

    private class LongPage(val rgb: ByteArray, val width: Int, val height: Int, val texts: List<String>)

    private fun longLineReport(runtime: PpocrV6Gpu, vocabulary: List<String>): String {
        val page = renderLongPage()
        val out = StringBuilder()
        val startedAt = System.nanoTime()
        val lines = PpOcr.run(runtime, vocabulary, page.rgb, page.width, page.height) { message ->
            LogRecorder.i("PPOCR", message)
        }
        val totalMs = (System.nanoTime() - startedAt) / 1e6
        out.append("识别 ${lines.size} 行 · 合计 ${fmt(totalMs)} ms\n")
        lines.forEachIndexed { index, line ->
            val expected = page.texts.getOrNull(index)
            if (expected == null) {
                out.append("多余第 ${index + 1} 行：\"${line.text}\"\n")
                return@forEachIndexed
            }
            val same = lcs(line.text, expected)
            val dup = (line.text.length - same).coerceAtLeast(0)
            val miss = (expected.length - same).coerceAtLeast(0)
            out.append(
                "第 ${index + 1} 行 LCS $same/${expected.length}（多 $dup · 漏 $miss）" +
                    " 识别 ${fmt(line.recognizeMs)} ms：\"${line.text}\"\n",
            )
        }
        for (index in lines.size until page.texts.size) {
            out.append("漏整行 ${index + 1}：期望 \"${page.texts[index]}\"\n")
        }
        return out.toString().trimEnd()
    }

    /** Longest common subsequence: character-level recall without alignment rules. */
    private fun lcs(a: String, b: String): Int {
        val dp = IntArray(b.length + 1)
        for (i in 1..a.length) {
            var prev = 0
            for (j in 1..b.length) {
                val tmp = dp[j]
                dp[j] = if (a[i - 1] == b[j - 1]) prev + 1 else maxOf(dp[j], dp[j - 1])
                prev = tmp
            }
        }
        return dp[b.length]
    }

    /** 1000 px page: wide enough to slice, narrow enough to skip DET tiling. */
    private fun renderLongPage(): LongPage {
        val width = 1000
        val height = 560
        val texts = listOf(
            "这是一行很长的话用来检验切点会不会把字切坏",
            "切点落在两个字之间就不会出现重复字或者漏字",
            "端侧识别要把整段话完整读出来不能多也不能少",
        )
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 40f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            texts.forEachIndexed { index, text ->
                canvas.drawText(text, 30f, 140f + index * 160f, paint)
            }
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            val rgb = ByteArray(width * height * 3)
            for (i in pixels.indices) {
                val p = pixels[i]
                rgb[i * 3] = ((p shr 16) and 0xFF).toByte()
                rgb[i * 3 + 1] = ((p shr 8) and 0xFF).toByte()
                rgb[i * 3 + 2] = (p and 0xFF).toByte()
            }
            return LongPage(rgb, width, height, texts)
        } finally {
            bitmap.recycle()
        }
    }

    private fun fmt(ms: Double): String = "%.1f".format(ms)

    private class Line(val text: String, val rect: IntArray)

    private class Page(val rgb: ByteArray, val lines: List<Line>)

    /**
     * White 640x640 page with five black Chinese lines. Line rectangles are
     * recorded while drawing so the recognizer gets the same crops a DB pass
     * would produce on this page.
     */
    private fun renderPage(): Page {
        val bitmap = Bitmap.createBitmap(PAGE, PAGE, Bitmap.Config.ARGB_8888)
        val lines = mutableListOf<Line>()
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = TEXTSIZE
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val texts = listOf(
                "绘光导图",
                "本地 OCR 自检",
                "2026-12-06",
                "文字识别",
                "模型已就绪",
            )
            texts.forEachIndexed { index, text ->
                val baseline = 110f + index * 110f
                canvas.drawText(text, 60f, baseline, paint)
                val width = paint.measureText(text).toInt()
                val left = (60 - PAD).coerceAtLeast(0)
                val top = (baseline - TEXTSIZE - PAD).toInt().coerceAtLeast(0)
                val right = (60 + width + PAD).coerceAtMost(PAGE)
                val bottom = (baseline + PAD).toInt().coerceAtMost(PAGE)
                lines.add(Line(text, intArrayOf(left, top, right, bottom)))
            }
            val pixels = IntArray(PAGE * PAGE)
            bitmap.getPixels(pixels, 0, PAGE, 0, 0, PAGE, PAGE)
            val rgb = ByteArray(PAGE * PAGE * 3)
            for (i in pixels.indices) {
                val p = pixels[i]
                rgb[i * 3] = ((p shr 16) and 0xFF).toByte()
                rgb[i * 3 + 1] = ((p shr 8) and 0xFF).toByte()
                rgb[i * 3 + 2] = (p and 0xFF).toByte()
            }
            return Page(rgb, lines)
        } finally {
            bitmap.recycle()
        }
    }
}
