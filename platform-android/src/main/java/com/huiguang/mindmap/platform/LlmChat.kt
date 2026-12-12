package com.huiguang.mindmap.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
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
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import com.huiguang.mindmap.util.LlmChatOptions
import com.huiguang.mindmap.util.LlmChatResult
import com.huiguang.mindmap.util.formatBytes
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max

/**
 * P8 / 1.3.81: chat with a local **LiteRT-LM model** (text LLM, or a VLM bundle with
 * an attached image).
 *
 * One engine + one conversation are kept alive between turns: loading a 0.6–4B
 * `.litertlm` takes seconds to tens of seconds, so a fresh load per message would
 * make the chat unusable. The conversation also keeps the history — multi-turn
 * works by simply sending the next user message.
 *
 * Session identity is two-level, because the two costs are very different:
 *  - **engine** key = model + context window + vision on/off. Changing any of those
 *    reloads the model (seconds).
 *  - **conversation** key = system prompt + sampler + max output + thinking. Changing
 *    those only recreates the conversation (milliseconds) and clears the history.
 *
 * [LlmChatOptions.systemPrompt] empty means no system instruction at all — the
 * dedicated 对话 page uses that (no preset); the AI page's 文本整理 tab passes a
 * fixed conversion prompt instead.
 *
 * Model lookup and the GPU→CPU fallback mirror [VlmImage] / [VlmSelfTest]: the
 * private `models/<id>/` folder first, then the transfer copy in
 * `Download/绘光/AI模型/<id>/` (the app holds MANAGE_EXTERNAL_STORAGE).
 *
 * Threading: inference runs on one worker thread, every callback is posted to the
 * main thread. Only one reply can be generated at a time (`busy`); `stop()` can be
 * called from the UI thread while that reply is streaming.
 */
internal object LlmChat {

    private const val TAG = "huiguang_llm"

    /** LiteRT-LM needs a context size; keep it inside the range the models accept. */
    private const val MIN_CONTEXT_TOKENS = 1024
    private const val MAX_CONTEXT_TOKENS = 8192

    private const val MAX_WAIT_SECONDS = 900L

    /** Longer side of an attached image; the vision budget is ~280 tokens. */
    private const val MAX_IMAGE_SIDE = 1024
    private const val JPEG_QUALITY = 90

    private val main = Handler(Looper.getMainLooper())
    private val busy = AtomicBoolean(false)
    private val lock = Any()
    private val stopRequested = AtomicBoolean(false)

    /** Live session: keeps the loaded engine and the multi-turn conversation. */
    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var sessionModelId: String = ""
    private var sessionContextTokens: Int = 0
    private var sessionVision: Boolean = false
    private var sessionConversationKey: String = ""
    private var sessionBackend: String = ""
    private var sessionLoadMs: Long = 0L

    // ---------- public API ----------

    /** True when a `.litertlm` is on disk for [modelId] (private or Downloads copy). */
    fun isPresent(context: Context, modelId: String): Boolean =
        modelId.isNotBlank() && VlmSelfTest.modelFile(context, modelId) != null

    /**
     * Loads the model when needed, then streams one reply to [prompt].
     *
     * [onStatus] reports coarse phases ("加载模型…", "生成中…"); [onProgress] is the
     * accumulated answer so far. Both and [listener] fire on the main thread.
     * Returns false when another reply is still running.
     */
    fun run(
        context: Context,
        modelId: String,
        prompt: String,
        options: LlmChatOptions,
        onStatus: (String) -> Unit,
        onProgress: (String) -> Unit,
        listener: (LlmChatResult) -> Unit,
    ): Boolean {
        if (!busy.compareAndSet(false, true)) {
            listener(LlmChatResult(error = "模型还在回答上一条，等它结束或点「停止」"))
            return false
        }
        stopRequested.set(false)
        Thread({
            val result = try {
                runBlocking(context, modelId, prompt, options, onStatus, onProgress)
            } catch (t: Throwable) {
                Log.e(TAG, "llm chat failed", t)
                LlmChatResult(error = "文本生成失败：${t.javaClass.simpleName}: ${t.message}")
            } finally {
                busy.set(false)
            }
            main.post { listener(result) }
        }, "llm-chat").apply { isDaemon = true }.start()
        return true
    }

    /** Asks the in-flight reply to stop. Returns false when nothing is running. */
    fun stop(): Boolean {
        if (!busy.get()) return false
        stopRequested.set(true)
        val live = synchronized(lock) { conversation }
        if (live == null) return false
        return runCatching { live.cancelProcess() }
            .onFailure { Log.e(TAG, "cancel failed", it) }
            .isSuccess
    }

    /** New chat: drop the history, keep the engine warm. */
    fun reset() {
        synchronized(lock) {
            runCatching { conversation?.close() }
            conversation = null
            sessionConversationKey = ""
        }
    }

    // ---------- loading ----------

    @OptIn(ExperimentalApi::class)
    private fun ensureSession(
        context: Context,
        modelId: String,
        options: LlmChatOptions,
        onStatus: (String) -> Unit,
    ) {
        val contextTokens = options.maxContextTokens.coerceIn(MIN_CONTEXT_TOKENS, MAX_CONTEXT_TOKENS)
        val convKey = conversationKey(options)

        // 1) Warm engine, live conversation with the same prompt/sampler → nothing to do.
        // 2) Warm engine, but options changed (or 新对话 closed it) → only rebuild the
        //    conversation; reloading a 0.6–4B model here would cost 4–90 s for nothing.
        // 3) Different model / context / vision need → full (re)load.
        val engineWarm = synchronized(lock) {
            engine != null && sessionModelId == modelId &&
                sessionContextTokens == contextTokens && sessionVision == options.allowVision
        }
        if (engineWarm) {
            val live = synchronized(lock) { conversation }
            if (live != null && synchronized(lock) { sessionConversationKey } == convKey) return
            val warmEngine = synchronized(lock) { engine }
                ?: throw IllegalStateException("引擎没有建立")
            val conv = warmEngine.createConversation(conversationConfig(options))
            synchronized(lock) {
                runCatching { conversation?.close() }
                conversation = conv
                sessionConversationKey = convKey
            }
            Log.i(TAG, "重建会话：复用已加载的引擎（$modelId，参数变化）")
            return
        }

        synchronized(lock) {
            runCatching { conversation?.close() }
            conversation = null
            runCatching { engine?.close() }
            engine = null
            sessionModelId = ""
            sessionConversationKey = ""
            sessionBackend = ""
            sessionLoadMs = 0L
        }

        val model = VlmSelfTest.modelFile(context, modelId)
            ?: throw IllegalStateException("模型未就绪：filesDir/models/$modelId/ 或 下载/绘光/AI模型/$modelId/ 里没有 .litertlm")
        val cacheDir = File(context.cacheDir, "litertlm").apply { mkdirs() }

        // 1.3.105: a 2–4 GB engine can get the whole process killed by the system
        // (Android 17's memory limits are stricter than a plain Java OOM), which looks
        // like a random crash. Log the budget so a bug report shows it, and refuse
        // with a readable message when the phone clearly cannot hold the model.
        val am = context.getSystemService(android.app.ActivityManager::class.java)
        val mem = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val modelBytes = model.length()
        val budget = modelBytes * 2L + 256L * 1024 * 1024
        Log.i(
            TAG,
            "内存预算: 总 ${formatBytes(mem.totalMem)} · 可用 ${formatBytes(mem.availMem)} · " +
                "模型 ${formatBytes(modelBytes)} · 预估 ${formatBytes(budget)} · lowRam=${am.isLowRamDevice}",
        )
        if (mem.availMem < budget) {
            throw IllegalStateException(
                "可用内存不足：还剩 ${formatBytes(mem.availMem)}，加载这个模型预计需要 ${formatBytes(budget)}。" +
                    "请先关掉其他应用，或换用更小的模型。",
            )
        }

        onStatus("加载模型…")
        var lastError = ""
        for (backendName in listOf("GPU", "CPU")) {
            var loaded: Engine? = null
            try {
                val backend = if (backendName == "GPU") Backend.GPU() else Backend.CPU()
                val start = SystemClock.elapsedRealtime()
                loaded = Engine(
                    EngineConfig(
                        modelPath = model.absolutePath,
                        backend = backend,
                        visionBackend = if (options.allowVision) backend else null,
                        maxNumTokens = contextTokens,
                        maxNumImages = if (options.allowVision) 1 else null,
                        cacheDir = cacheDir.absolutePath,
                    ),
                )
                loaded.initialize()
                val loadMs = SystemClock.elapsedRealtime() - start
                val conv = loaded.createConversation(conversationConfig(options))
                synchronized(lock) {
                    engine = loaded
                    conversation = conv
                    sessionModelId = modelId
                    sessionContextTokens = contextTokens
                    sessionVision = options.allowVision
                    sessionConversationKey = convKey
                    sessionBackend = backendName
                    sessionLoadMs = loadMs
                }
                Log.i(TAG, "[$backendName] 加载: $loadMs ms（$modelId，ctx=$contextTokens，vision=${options.allowVision}）")
                return
            } catch (t: Throwable) {
                lastError = "${t.javaClass.simpleName}: ${t.message}"
                Log.e(TAG, "[$backendName] 加载失败: $lastError", t)
                runCatching { loaded?.close() }
            }
        }
        throw IllegalStateException("两种后端都没加载成功（$lastError）")
    }

    @OptIn(ExperimentalApi::class)
    private fun conversationConfig(options: LlmChatOptions): ConversationConfig =
        ConversationConfig(
            // Empty = no preset at all (the 对话 page's default).
            systemInstruction = options.systemPrompt
                .takeIf { it.isNotBlank() }
                ?.let { Contents.of(it) },
            samplerConfig = SamplerConfig(
                topK = options.topK.coerceIn(1, 200),
                topP = options.topP.coerceIn(0.0, 1.0),
                temperature = options.temperature.coerceIn(0.0, 2.0),
            ),
            maxOutputToken = options.maxOutputTokens.coerceIn(64, 4096),
            thinkingConfig = ThinkingConfig(enableThinking = options.enableThinking),
        )

    /** Everything that only affects the protocol, not the loaded weights. */
    private fun conversationKey(options: LlmChatOptions): String = buildString {
        append(options.systemPrompt).append('|')
        append("%.3f".format(options.temperature)).append('|')
        append("%.3f".format(options.topP)).append('|')
        append(options.topK.coerceIn(1, 200)).append('|')
        append(options.maxOutputTokens.coerceIn(64, 4096)).append('|')
        append(options.enableThinking)
    }

    // ---------- inference ----------

    private fun runBlocking(
        context: Context,
        modelId: String,
        prompt: String,
        options: LlmChatOptions,
        onStatus: (String) -> Unit,
        onProgress: (String) -> Unit,
    ): LlmChatResult {
        val image = options.imageUri
            ?.takeIf { it.isNotBlank() }
            ?.let { uri ->
                if (!options.allowVision) {
                    throw IllegalStateException("当前模型不支持图片，请换一个视觉模型")
                }
                decodeImage(context, uri)
            }

        ensureSession(context, modelId, options, onStatus)

        val conv: Conversation
        val backend: String
        val loadMs: Long
        synchronized(lock) {
            conv = conversation ?: throw IllegalStateException("会话没有建立")
            backend = sessionBackend
            loadMs = sessionLoadMs
        }

        // 「停止」 tapped while the model was still loading: there is nothing to cancel
        // yet, so honour it here instead of generating a reply nobody wants.
        if (stopRequested.get()) {
            return LlmChatResult(cancelled = true, loadMs = loadMs.toDouble(), backend = backend)
        }

        onStatus("生成中…")
        Log.i(
            TAG,
            "ask($modelId): ${prompt.length} 字 · backend=$backend · " +
                "ctx=${options.maxContextTokens} · temp=${options.temperature} · image=${image?.size ?: 0}B",
        )

        val text = StringBuilder()
        var chunks = 0
        var firstChunkAt = 0L
        var callbackError: Throwable? = null
        val latch = CountDownLatch(1)
        val inferStart = SystemClock.elapsedRealtime()

        try {
            val contents = if (image != null) {
                Contents.of(listOf(Content.ImageBytes(image), Content.Text(prompt)))
            } else {
                Contents.of(prompt)
            }
            conv.sendMessageAsync(
                Message.user(contents),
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
                            // LiteRT-LM has shipped both delta and cumulative chunks;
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
        } catch (t: Throwable) {
            // A failed send usually means the context window is full: drop the
            // conversation so the next message starts clean instead of failing again.
            Log.e(TAG, "send failed, dropping conversation", t)
            reset()
            return LlmChatResult(
                error = "对话太长或模型出错，已清空上下文，请重新发送（${t.message ?: t.javaClass.simpleName}）",
                loadMs = loadMs.toDouble(),
                backend = backend,
            )
        }

        val finished = latch.await(MAX_WAIT_SECONDS, TimeUnit.SECONDS)
        val totalMs = SystemClock.elapsedRealtime() - inferStart
        if (!finished) {
            runCatching { conv.cancelProcess() }
            Log.i(TAG, "超时（${MAX_WAIT_SECONDS}s），已取消")
        }
        callbackError?.let { Log.e(TAG, "回调报错: ${it.message}") }

        val answer = synchronized(text) { text.toString() }.trim()
        val stopped = stopRequested.get()
        Log.i(
            TAG,
            "[$backend] 首字: ${if (firstChunkAt > 0) "${firstChunkAt - inferStart} ms" else "—"} " +
                "（chunk=$chunks，${totalMs} ms，${answer.length} 字${if (stopped) "，已停止" else ""}）",
        )

        if (answer.isBlank() && !finished && !stopped) {
            return LlmChatResult(
                error = "模型没有输出（等待超时）",
                totalMs = totalMs.toDouble(),
                loadMs = loadMs.toDouble(),
                backend = backend,
            )
        }
        return LlmChatResult(
            text = answer,
            done = finished,
            cancelled = stopped,
            // A cancel surfaces as "Task cancelled" from the library; when the user
            // pressed 停止 that is the expected ending, not an error to show.
            error = if (stopped) {
                null
            } else {
                callbackError?.let { "生成中断：${it.message ?: it.javaClass.simpleName}" }
            },
            totalMs = totalMs.toDouble(),
            firstTokenMs = if (firstChunkAt > 0) (firstChunkAt - inferStart).toDouble() else 0.0,
            loadMs = loadMs.toDouble(),
            backend = backend,
            chunks = chunks,
        )
    }

    // ---------- image ----------

    /** Picked image → JPEG ≤ [MAX_IMAGE_SIDE] on the long side (EXIF applied). */
    private fun decodeImage(context: Context, uri: String): ByteArray {
        val bitmap = ImageDecoder.decodeBitmap(
            ImageDecoder.createSource(context.contentResolver, Uri.parse(uri)),
        ) { decoder, info, _ ->
            val longest = max(info.size.width, info.size.height)
            var sample = 1
            while (longest / sample > MAX_IMAGE_SIDE) sample *= 2
            if (sample > 1) decoder.setTargetSampleSize(sample)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        return try {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            out.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }
}
