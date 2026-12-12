package com.huiguang.mindmap.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Environment
import android.os.Handler
import android.os.Looper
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
import com.google.ai.edge.litertlm.ModelInfo
import com.google.ai.edge.litertlm.Modality
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * P7-5 / `05` §8.22: can this tablet actually run the local vision model?
 *
 * Loads a `.litertlm` through **LiteRT-LM** (GPU first, CPU as the fallback),
 * feeds one drawn page plus a one-line Chinese prompt, and reports the numbers
 * that decide whether the AI page can ever use it:
 *
 *  - engine load (s), time to first token (s), decode tokens/s, RSS
 *  - the model's own metadata (type, context, vision budget, supported backends)
 *  - the text it produced, so "出字" is not just an assertion
 *
 * Deliberately not wired into the AI page: this round only measures. The
 * `视觉模型处理` button stays grey until the numbers say it is worth it.
 *
 * Everything runs on one worker thread; the result comes back on the main thread.
 */
internal object VlmSelfTest {

    private const val TAG = "huiguang_vlm"

    /** Keep a small sentence from turning into a 3-minute benchmark run. */
    private const val MAX_OUTPUT_TOKENS = 96
    private const val MAX_WAIT_SECONDS = 600L

    private const val PROMPT = "用一句中文描述这张图里有什么，不超过 30 个字。"

    /** Free-form generation: a little temperature so it does not loop. */
    private const val SAMPLER_TEMPERATURE = 0.7
    private const val SAMPLER_TOP_K = 40

    private val main = Handler(Looper.getMainLooper())
    private val busy = AtomicBoolean(false)

    fun run(context: Context, modelId: String, listener: (String) -> Unit): Boolean {
        if (!busy.compareAndSet(false, true)) {
            listener("上一次 VLM 自检还在跑，等它结束")
            return false
        }
        Thread({
            val result = try {
                runBlocking(context, modelId)
            } catch (t: Throwable) {
                Log.e(TAG, "self-test crashed", t)
                "VLM 自检异常：${t.javaClass.simpleName}: ${t.message}"
            } finally {
                busy.set(false)
            }
            Log.i(TAG, "RESULT:\n$result")
            main.post { listener(result) }
        }, "vlm-self-test").apply { isDaemon = true }.start()
        return true
    }

    @OptIn(ExperimentalApi::class)
    private fun runBlocking(context: Context, modelId: String): String {
        val report = StringBuilder()
        fun line(text: String) {
            report.append(text).append('\n')
            Log.i(TAG, text)
        }

        val model = modelFile(context, modelId)
        if (model == null) {
            return "模型未就绪：filesDir/models/$modelId/ 和 " +
                "Download/绘光/AI模型/$modelId/ 里都没有 .litertlm"
        }
        line("模型: ${model.absolutePath}")
        line("大小: ${formatSize(model.length())}（LiteRT-LM $RUNTIME_VERSION）")

        // Metadata is free and tells us up-front whether the runtime even agrees
        // this is a vision model, and which backends it claims to support.
        runCatching { ModelInfo.from(model.absolutePath) }.onSuccess { info ->
            line(
                "元数据: type=${info.modelType} ctx=${info.maxContextTokens()} " +
                    "vision≤${info.maxVisionTokenBudget()} 输入=${info.inputModalities()}",
            )
            val backends = runCatching { info.supportedBackends(Modality.VISION) }
                .getOrElse { emptyList() }
            if (backends.isNotEmpty()) line("可用后端(VISION): $backends")
            val minRuntime = runCatching { info.minRuntimeVersion() }.getOrNull()
            if (!minRuntime.isNullOrBlank()) line("最低运行时: $minRuntime")
            info.close()
        }.onFailure {
            line("元数据读取失败（不致命，继续加载）: ${it.javaClass.simpleName}: ${it.message}")
        }

        val cacheDir = File(context.cacheDir, "litertlm").apply { mkdirs() }
        val image = testImageJpeg()
        line("测试图: 640×480 JPEG ${formatSize(image.size.toLong())} · 提示词「$PROMPT」")
        line("加载前可用内存: ${availableMemory()}")

        // GPU first: the whole point of switching away from llama.cpp was to get
        // off the CPU. CPU stays as a fallback so the round still yields a number
        // if the accelerator cannot be registered.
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
                        maxNumImages = 1,
                        cacheDir = cacheDir.absolutePath,
                    ),
                )
                engine.initialize()
                val loadMs = SystemClock.elapsedRealtime() - loadStart
                line("[$backendName] 加载: ${loadMs} ms")

                conversation = engine.createConversation(
                    ConversationConfig(
                        maxOutputToken = MAX_OUTPUT_TOKENS,
                        samplerConfig = com.google.ai.edge.litertlm.SamplerConfig(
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

                conversation.sendMessageAsync(
                    Message.user(
                        Contents.of(
                            listOf(Content.ImageBytes(image), Content.Text(PROMPT)),
                        ),
                    ),
                    object : MessageCallback {
                        override fun onMessage(message: Message) {
                            val piece = message.contents.contents
                                .filterIsInstance<Content.Text>()
                                .joinToString("") { it.text }
                            if (piece.isEmpty()) return
                            synchronized(text) {
                                if (chunks == 0) firstChunkAt = SystemClock.elapsedRealtime()
                                chunks++
                                // LiteRT-LM has shipped both delta and cumulative
                                // chunks; handle whichever this build does.
                                if (piece.length >= text.length && piece.startsWith(text)) {
                                    text.setLength(0)
                                    text.append(piece)
                                } else {
                                    text.append(piece)
                                }
                            }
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
                    line("[$backendName] 超时（${MAX_WAIT_SECONDS}s），已取消")
                }
                callbackError?.let { line("[$backendName] 回调报错: ${it.message}") }

                val answer = synchronized(text) { text.toString() }.trim()
                line("[$backendName] 首字: ${if (firstChunkAt > 0) "${firstChunkAt - inferStart} ms" else "—"}（chunk=$chunks）")

                // The library also measures this itself; prefer its numbers when present.
                // `getBenchmarkInfo()` is a Kotlin *function* (not a property) and is
                // marked @ExperimentalApi, hence the explicit call + OptIn above.
                val bench = runCatching { conversation.getBenchmarkInfo() }.getOrNull()
                if (bench != null) {
                    line(
                        "[$backendName] 库内计时: init=${formatSeconds(bench.initTimeInSecond)} " +
                            "TTFT=${formatSeconds(bench.timeToFirstTokenInSecond)} " +
                            "prefill=${bench.lastPrefillTokenCount} tok@" +
                            "${formatRate(bench.lastPrefillTokensPerSecond)} " +
                            "decode=${bench.lastDecodeTokenCount} tok@" +
                            "${formatRate(bench.lastDecodeTokensPerSecond)}",
                    )
                } else {
                    line("[$backendName] 总耗时: $totalMs ms（库内计时不可用）")
                }
                line("[$backendName] RSS: ${rss()} · 可用内存: ${availableMemory()}")
                line(
                    if (answer.isBlank()) {
                        "[$backendName] 输出: （空）"
                    } else {
                        "[$backendName] 输出: $answer"
                    },
                )
                if (answer.isNotBlank() || finished) {
                    // Got a real answer (or a clean finish with empty text, which is
                    // itself a result); no need to retry on the next backend.
                    return report.toString().trimEnd()
                }
                lastError = "空输出"
            } catch (t: Throwable) {
                lastError = "${t.javaClass.simpleName}: ${t.message}"
                Log.e(TAG, "[$backendName] failed", t)
                line("[$backendName] 失败: $lastError")
            } finally {
                runCatching { conversation?.close() }
                runCatching { engine?.close() }
            }
        }
        line("两种后端都没跑通（最后一次: $lastError）")
        return report.toString().trimEnd()
    }

    // ---------- helpers ----------

    /** A1: whether a `.litertlm` is on disk for [modelId] (private or Downloads). */
    fun isPresent(context: Context, modelId: String): Boolean =
        modelFile(context, modelId) != null

    internal fun modelFile(context: Context, modelId: String): File? {
        findLitertlm(File(context.filesDir, "models/$modelId"))?.let { return it }
        // The transfer copy in Downloads is readable because the app holds
        // MANAGE_EXTERNAL_STORAGE (1.3.20). Fall back to it so the round works even
        // if the user never ran 「本地导入」 on this device.
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        return findLitertlm(File(downloads, "绘光/AI模型/$modelId"))
    }

    internal fun findLitertlm(dir: File): File? = runCatching {
        dir.listFiles { f -> f.isFile && f.name.endsWith(".litertlm", ignoreCase = true) }
            ?.maxByOrNull { it.length() }
    }.getOrNull()

    /** A page with two shapes and two lines of text — enough to check "看图说话". */
    private fun testImageJpeg(): ByteArray {
        val width = 640
        val height = 480
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.color = Color.RED
            canvas.drawCircle(120f, 120f, 70f, paint)
            paint.color = Color.BLUE
            canvas.drawRect(260f, 50f, 400f, 190f, paint)
            paint.color = Color.BLACK
            paint.textSize = 52f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText("绘光导图", 60f, 300f, paint)
            paint.color = Color.DKGRAY
            paint.textSize = 40f
            canvas.drawText("VLM 自检 2026", 60f, 380f, paint)
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            return out.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }

    private fun availableMemory(): String = runCatching {
        File("/proc/meminfo").readLines()
            .firstOrNull { it.startsWith("MemAvailable:") }
            ?.trim()
            ?.removePrefix("MemAvailable:")
            ?.trim()
            ?.split(" ")
            ?.firstOrNull()
            ?.toLongOrNull()
            ?.let { formatSize(it * 1024) }
    }.getOrNull() ?: "—"

    private fun rss(): String = runCatching {
        File("/proc/self/status").readLines()
            .firstOrNull { it.startsWith("VmRSS:") }
            ?.trim()
            ?.removePrefix("VmRSS:")
            ?.trim()
    }.getOrNull() ?: "—"

    private fun formatSeconds(value: Double): String = "%.2f s".format(value)

    private fun formatRate(value: Double): String = "%.2f tok/s".format(value)

    private fun formatSize(bytes: Long): String = when {
        bytes >= 1_000_000_000 -> "%.2f GB".format(bytes / 1_000_000_000.0)
        bytes >= 1_000_000 -> "%.1f MB".format(bytes / 1_000_000.0)
        else -> "$bytes B"
    }

    private const val RUNTIME_VERSION = "0.20.1"
}
