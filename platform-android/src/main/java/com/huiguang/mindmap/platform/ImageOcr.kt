package com.huiguang.mindmap.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.huiguang.mindmap.platform.ppocr.PpOcr
import com.huiguang.mindmap.platform.ppocr.PpocrV6Gpu
import com.huiguang.mindmap.util.OcrImageResult
import com.huiguang.mindmap.util.OcrTextLine
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * P7-4: picked image (SAF/content URI) -> RGB pixels -> PP-OCRv6 -> text lines.
 *
 * Decoding uses [ImageDecoder], which applies the EXIF orientation for us; large
 * camera shots are downsampled to <= 2000 px on the long side because the
 * detector only ever sees 640x640.
 *
 * P1.51: the model directory is no longer hard-wired — the AI page passes the
 * selected OCR model id, so switching models actually changes the files loaded.
 * Only the PP-OCRv6/tflite family works with this pipeline (enforced in the UI).
 *
 * GPU is the validated backend; any failure while creating the GPU runtime falls
 * back to CPU (slower, same models) and the result says which one ran.
 */
internal object ImageOcr {

    private const val MAX_SIDE = 2000

    /** Every graph the three-stage pipeline touches; `PpocrV6Gpu` also checks hashes. */
    private val REQUIRED_FILES = listOf(
        "ppocrv6_small_det_640_fp32.tflite",
        "ppocrv6_small_rec_320_fp32.tflite",
        "ppocrv6_small_rec_640_fp32.tflite",
        "characters.json",
    )

    private val main = Handler(Looper.getMainLooper())
    private val busy = AtomicBoolean(false)

    /** `filesDir/models/<modelId>/` — the one place model files live. */
    fun modelDir(context: Context, modelId: String): File =
        File(context.filesDir, "models/$modelId")

    fun modelFilesPresent(dir: File): Boolean = REQUIRED_FILES.all { File(dir, it).isFile }

    fun run(
        context: Context,
        uri: String,
        modelId: String,
        listener: (OcrImageResult) -> Unit,
    ): Boolean {
        if (!busy.compareAndSet(false, true)) {
            listener(OcrImageResult(error = "上一次识别还在跑，等它结束"))
            return false
        }
        Thread({
            val result = try {
                runBlocking(context, uri, modelId)
            } catch (t: Throwable) {
                LogRecorder.i("PPOCR", "image ocr failed: ${t.javaClass.simpleName}: ${t.message}")
                OcrImageResult(error = "识别失败：${t.javaClass.simpleName}: ${t.message}")
            } finally {
                busy.set(false)
            }
            main.post { listener(result) }
        }, "ppocr-image").apply { isDaemon = true }.start()
        return true
    }

    private fun runBlocking(context: Context, uri: String, modelId: String): OcrImageResult {
        val dir = modelDir(context, modelId)
        if (!modelFilesPresent(dir)) {
            return OcrImageResult(
                error = "OCR 模型未就绪：先到「AI 模型」把 PP-OCRv6 Small 下载或导入",
            )
        }
        val bitmap = decode(context, uri)
            ?: return OcrImageResult(error = "打不开这张图片")
        val width = bitmap.width
        val height = bitmap.height
        val rgb = toRgb(bitmap)
        bitmap.recycle()

        val vocabulary = PpocrV6Gpu.loadVocabulary(File(dir, "characters.json"))
        val startedAt = System.nanoTime()
        // Measured 2026-12-06: CPU finishes a full A4 page in ~1.9 s versus ~3.5 s
        // on this GPU -- a page is 20+ small recognitions, and the GPU pays a
        // per-run sync cost that dominates at these tensor sizes. GPU stays as the
        // fallback (and is what the model card validated).
        var backend = "CPU"
        var lines: List<PpOcr.Line>
        try {
            PpocrV6Gpu(dir, useGpu = false).use { runtime ->
                lines = PpOcr.run(runtime, vocabulary, rgb, width, height) { message -> LogRecorder.i("PPOCR", message) }
            }
        } catch (cpuFailure: Throwable) {
            LogRecorder.i("PPOCR", "CPU failed (${cpuFailure.javaClass.simpleName}), retrying on GPU")
            backend = "GPU"
            PpocrV6Gpu(dir, useGpu = true).use { runtime ->
                lines = PpOcr.run(runtime, vocabulary, rgb, width, height) { message -> LogRecorder.i("PPOCR", message) }
            }
        }
        val totalMs = (System.nanoTime() - startedAt) / 1e6
        LogRecorder.i(
            "PPOCR",
            "image ocr: ${width}x$height, ${lines.size} lines, $backend, ${"%.0f".format(totalMs)} ms",
        )
        return OcrImageResult(
            lines = lines.map { OcrTextLine(it.text, it.score) },
            totalMs = totalMs,
            backend = backend,
            width = width,
            height = height,
            pages = 1,
            pageTotal = 1,
            text = lines.joinToString("\n") { it.text },
        )
    }

    /** ARGB8888 pixels -> interleaved RGB bytes, the pipeline's input contract. */
    fun toRgb(bitmap: Bitmap): ByteArray {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val rgb = ByteArray(width * height * 3)
        for (i in pixels.indices) {
            val p = pixels[i]
            rgb[i * 3] = ((p shr 16) and 0xFF).toByte()
            rgb[i * 3 + 1] = ((p shr 8) and 0xFF).toByte()
            rgb[i * 3 + 2] = (p and 0xFF).toByte()
        }
        return rgb
    }

    private fun decode(context: Context, uri: String): Bitmap? {
        val parsed = Uri.parse(uri)
        return runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, parsed)) { decoder, info, _ ->
                val longest = maxOf(info.size.width, info.size.height)
                var sample = 1
                while (longest / sample > MAX_SIDE) sample *= 2
                if (sample > 1) decoder.setTargetSampleSize(sample)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }.getOrNull()
    }
}
