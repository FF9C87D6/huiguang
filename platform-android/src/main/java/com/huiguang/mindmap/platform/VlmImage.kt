package com.huiguang.mindmap.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ExperimentalApi
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.google.ai.edge.litertlm.SamplerConfig
import com.huiguang.mindmap.util.VlmImageResult
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A1: the local vision model (Gemma 4 E4B, LiteRT-LM) reads a picked **image or
 * PDF** and streams a Markdown outline back to the AI page.
 *
 * The prompt asks for the page's **hierarchy** (`#` root → `##`/`###` branches),
 * so a mind map in the picture/PDF is restored as a nested outline the user can
 * 「导入至思维导图」. A PDF is rasterised to JPEGs (first [MAX_PDF_PAGES] pages) and
 * fed as several images in one message.
 *
 * Model file lookup and the GPU→CPU fallback mirror [VlmSelfTest]. Whole-page reads
 * take 20–35 s at ~13 tok/s, so the UI is a tap → live-progress → result flow.
 * Everything runs on one worker thread; chunk + final callbacks arrive on main.
 */
internal object VlmImage {

    private const val TAG = "huiguang_vlm"

    /** Vision budget is ~280 tokens; 1024 px keeps a page readable without overshoot. */
    private const val MAX_SIDE = 1024
    private const val JPEG_QUALITY = 90

    /** PDF rasterisation: same envelope as [PdfOcr], but capped to a few pages. */
    private const val TARGET_DPI = 150f
    private const val MAX_PDF_PAGES = 3

    /** 200–400 output tokens is a whole page; 768 lets a dense page finish naturally. */
    private const val MAX_OUTPUT_TOKENS = 768
    private const val MAX_WAIT_SECONDS = 600L

    /** Lower than the self-test: faithful extraction hallucinates less than free chat. */
    private const val SAMPLER_TEMPERATURE = 0.3
    private const val SAMPLER_TOP_K = 40

    private const val PROMPT =
        "请识别这张图里的内容，并按它原有的层级结构还原成 Markdown 大纲：中心/根主题用 `#`，" +
            "一级分支用 `##`，二级分支用 `###`，更深依次多加一个 `#`；同一层的并列项保持同级。" +
            "只输出 Markdown，不要解释，不要多余文字。"

    private val main = Handler(Looper.getMainLooper())
    private val busy = AtomicBoolean(false)

    fun run(
        context: Context,
        uri: String,
        modelId: String,
        onProgress: (String) -> Unit,
        listener: (VlmImageResult) -> Unit,
    ): Boolean {
        if (!busy.compareAndSet(false, true)) {
            listener(VlmImageResult(error = "视觉模型还在处理上一张，等它结束"))
            return false
        }
        Thread({
            val result = try {
                val bitmap = decode(context, uri)
                if (bitmap == null) {
                    VlmImageResult(error = "打不开这张图片")
                } else {
                    val jpeg = toJpeg(bitmap)
                    bitmap.recycle()
                    runEngine(context, listOf(jpeg), modelId, onProgress)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "vlm image failed", t)
                VlmImageResult(error = "视觉识别失败：${t.javaClass.simpleName}: ${t.message}")
            } finally {
                busy.set(false)
            }
            main.post { listener(result) }
        }, "vlm-image").apply { isDaemon = true }.start()
        return true
    }

    fun runPdf(
        context: Context,
        uri: String,
        modelId: String,
        onProgress: (String) -> Unit,
        listener: (VlmImageResult) -> Unit,
    ): Boolean {
        if (!busy.compareAndSet(false, true)) {
            listener(VlmImageResult(error = "视觉模型还在处理上一张，等它结束"))
            return false
        }
        Thread({
            val result = try {
                val pages = rasterizePdf(context, uri)
                if (pages.isNullOrEmpty()) {
                    VlmImageResult(error = "打不开这个 PDF")
                } else {
                    runEngine(context, pages, modelId, onProgress)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "vlm pdf failed", t)
                VlmImageResult(error = "视觉识别失败：${t.javaClass.simpleName}: ${t.message}")
            } finally {
                busy.set(false)
            }
            main.post { listener(result) }
        }, "vlm-pdf").apply { isDaemon = true }.start()
        return true
    }

    // ---------- engine ----------

    @OptIn(ExperimentalApi::class)
    private fun runEngine(
        context: Context,
        images: List<ByteArray>,
        modelId: String,
        onProgress: (String) -> Unit,
    ): VlmImageResult {
        val model = VlmSelfTest.modelFile(context, modelId)
            ?: return VlmImageResult(error = "视觉模型未就绪：先到「AI 模型」下载或导入 Gemma 4 E4B")

        val cacheDir = File(context.cacheDir, "litertlm").apply { mkdirs() }
        Log.i(TAG, "vlm: model=${model.absolutePath} images=${images.size} prompt=${PROMPT.length}")

        // GPU first; CPU is the fallback so a device whose accelerator cannot be
        // registered still yields a result.
        var lastError = ""
        for (backendName in listOf("GPU", "CPU")) {
            var engine: Engine? = null
            var conversation: Conversation? = null
            try {
                val backend = if (backendName == "GPU") Backend.GPU() else Backend.CPU()
                val loadStart = SystemClock.elapsedRealtime()
                engine = Engine(
                    EngineConfig(
                        modelPath = model.absolutePath,
                        backend = backend,
                        visionBackend = backend,
                        maxNumTokens = 2048,
                        maxNumImages = images.size,
                        cacheDir = cacheDir.absolutePath,
                    ),
                )
                engine.initialize()
                val loadMs = SystemClock.elapsedRealtime() - loadStart
                Log.i(TAG, "[$backendName] 加载: ${loadMs} ms")

                conversation = engine.createConversation(
                    ConversationConfig(
                        maxOutputToken = MAX_OUTPUT_TOKENS,
                        samplerConfig = SamplerConfig(
                            topK = SAMPLER_TOP_K,
                            topP = 0.95,
                            temperature = SAMPLER_TEMPERATURE,
                        ),
                    ),
                )

                val text = StringBuilder()
                var chunks = 0
                var firstChunkAt = 0L
                var callbackError: Throwable? = null
                val latch = CountDownLatch(1)
                val inferStart = SystemClock.elapsedRealtime()

                val contents = images.map { Content.ImageBytes(it) } + Content.Text(PROMPT)
                conversation.sendMessageAsync(
                    Message.user(Contents.of(contents)),
                    object : MessageCallback {
                        override fun onMessage(message: Message) {
                            val piece = message.contents.contents
                                .filterIsInstance<Content.Text>()
                                .joinToString("") { it.text }
                            if (piece.isEmpty()) return
                            var current = ""
                            synchronized(text) {
                                if (chunks == 0) firstChunkAt = SystemClock.elapsedRealtime()
                                chunks++
                                // LiteRT-LM ships both delta and cumulative chunks;
                                // handle whichever this build does.
                                if (piece.length >= text.length && piece.startsWith(text)) {
                                    text.setLength(0)
                                    text.append(piece)
                                } else {
                                    text.append(piece)
                                }
                                current = text.toString()
                            }
                            main.post { onProgress(current) }
                        }

                        override fun onDone() {
                            latch.countDown()
                        }

                        override fun onError(error: Throwable) {
                            callbackError = error
                            latch.countDown()
                        }
                    },
                )

                val finished = latch.await(MAX_WAIT_SECONDS, TimeUnit.SECONDS)
                val totalMs = SystemClock.elapsedRealtime() - inferStart
                if (!finished) {
                    runCatching { conversation.cancelProcess() }
                    Log.i(TAG, "[$backendName] 超时（${MAX_WAIT_SECONDS}s），已取消")
                }
                callbackError?.let { Log.e(TAG, "[$backendName] 回调报错: ${it.message}") }

                val answer = synchronized(text) { text.toString() }.trim()
                Log.i(
                    TAG,
                    "[$backendName] 首字: ${if (firstChunkAt > 0) "${firstChunkAt - inferStart} ms" else "—"} " +
                        "（chunk=$chunks，${totalMs} ms，${answer.length} 字）",
                )
                if (answer.isNotBlank() || finished) {
                    return VlmImageResult(
                        text = answer,
                        done = true,
                        totalMs = totalMs.toDouble(),
                        backend = backendName,
                    )
                }
                lastError = "空输出"
            } catch (t: Throwable) {
                lastError = "${t.javaClass.simpleName}: ${t.message}"
                Log.e(TAG, "[$backendName] failed", t)
            } finally {
                runCatching { conversation?.close() }
                runCatching { engine?.close() }
            }
        }
        Log.e(TAG, "两种后端都没跑通（最后一次: $lastError）")
        return VlmImageResult(error = "视觉模型两种后端都没跑通（$lastError）")
    }

    // ---------- input helpers ----------

    private fun decode(context: Context, uri: String): Bitmap? {
        val parsed = Uri.parse(uri)
        return runCatching {
            ImageDecoder.decodeBitmap(
                ImageDecoder.createSource(context.contentResolver, parsed),
            ) { decoder, info, _ ->
                val longest = maxOf(info.size.width, info.size.height)
                var sample = 1
                while (longest / sample > MAX_SIDE) sample *= 2
                if (sample > 1) decoder.setTargetSampleSize(sample)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }.getOrNull()
    }

    private fun toJpeg(bitmap: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        return out.toByteArray()
    }

    /** Renders up to [MAX_PDF_PAGES] pages to JPEGs (white background, ≤[MAX_SIDE]). */
    private fun rasterizePdf(context: Context, uri: String): List<ByteArray>? {
        val cache = File(context.cacheDir, "vlm-pdf-${System.nanoTime()}.pdf")
        return try {
            val input = context.contentResolver.openInputStream(Uri.parse(uri))
            if (input == null) {
                null
            } else {
                input.use { stream ->
                    cache.outputStream().use { out -> stream.copyTo(out) }
                }
                renderPdfPages(cache)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "rasterize pdf failed", t)
            null
        } finally {
            cache.delete()
        }
    }

    private fun renderPdfPages(file: File): List<ByteArray> {
        val out = ArrayList<ByteArray>()
        val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        try {
            PdfRenderer(descriptor).use { renderer ->
                val limit = min(renderer.pageCount, MAX_PDF_PAGES)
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
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            out.add(toJpeg(bitmap))
                        } finally {
                            bitmap.recycle()
                        }
                    }
                }
            }
        } finally {
            descriptor.close()
        }
        return if (out.isEmpty()) emptyList() else out
    }
}
