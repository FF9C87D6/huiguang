package com.huiguang.mindmap.ui.ai

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.huiguang.mindmap.ai.ModelCatalog
import com.huiguang.mindmap.ai.ModelRole
import com.huiguang.mindmap.ai.ModelSpec
import com.huiguang.mindmap.ai.Runtime
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalCheLayout
import com.huiguang.mindmap.ui.theme.LocalChePalette
import com.huiguang.mindmap.util.AppPlatform
import com.huiguang.mindmap.util.LlmChatOptions
import com.huiguang.mindmap.util.MarkdownText
import com.huiguang.mindmap.util.OcrImageResult
import com.huiguang.mindmap.util.PdfOutline
import com.huiguang.mindmap.util.VlmImageResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * AI workspace: **three** dedicated pages switched by a segmented control.
 *
 * - 文字识别 (OCR): 图片识别 / 图片型 PDF 识别 / 文字层 PDF 识别 three entries.
 * - 视觉理解 (VLM): 视觉模型处理 one entry — pick an image, the local vision
 *   model streams Markdown into the window.
 * - 文本整理 (LLM, 1.3.81): the OCR/vision text in the window is sent to a local
 *   text model with a **fixed conversion preset** and comes back as clean Markdown.
 *   This tab is a tool, not a free chat — free chat lives on the 对话 page.
 *
 * All three share the generation window below (an always-ready editor), so a
 * result from any path flows into the same 「转 Markdown」「导入至思维导图」.
 * The top-right chip shows and switches the **current page's** model
 * (`AppearancePrefs.selectedOcrModelId` / `selectedVlmModelId` / `selectedLlmModelId`);
 * the page is re-checked for readiness on every entry.
 */
data class AiSeed(
    /** Where the text came from, shown as the meta line (e.g. the file name). */
    val source: String,
    /** Markdown-ready text; the user edits it here and then converts. */
    val text: String,
)

/**
 * 1.3.21: the text typed into the AI page must survive a tab switch. The page is
 * disposed when another route is shown (AnimatedContent), so this tiny holder lives
 * in the shell and is passed back in when the page returns.
 */
class AiComposerState {
    var text by mutableStateOf("")
    var meta by mutableStateOf<String?>(null)

    /**
     * 1.3.35: recognition progress is shell-owned as well. The page is disposed on a
     * tab switch, so local flags came back as "not running" while the job was still
     * alive; the platform callbacks now write these directly, and the page reads them.
     */
    var runningLabel by mutableStateOf<String?>(null)
    var imageRunning by mutableStateOf(false)
    var pdfRunning by mutableStateOf(false)
    var pdfDone by mutableIntStateOf(0)
    var pdfTotal by mutableIntStateOf(0)

    /** A1: the vision model is reading an image (button shows 「理解中…」). */
    var vlmRunning by mutableStateOf(false)

    /**
     * 1.3.81: the 文本整理 tab streams an LLM rewrite into [text]. The original is
     * kept so 「恢复原文」 can undo a bad rewrite (shell-owned: survives tab switches).
     */
    var llmRunning by mutableStateOf(false)
    var originalBeforeLlm by mutableStateOf<String?>(null)

    /** Which dedicated page is open: OCR (文字识别), VLM (视觉理解) or LLM (文本整理). */
    var mode by mutableStateOf(AiMode.OCR)

    fun clear() {
        text = ""
        meta = null
        originalBeforeLlm = null
    }
}

/** The three dedicated pages of the AI workspace. */
enum class AiMode { OCR, VISION, LLM }

/**
 * 1.3.111: one row of the home 「导入」 sheet's AI group, carried into this page.
 *
 * The home sheet does not try to parse anything for these five: the AI workspace
 * already owns the file pickers and the models, so the row just says **which entry
 * the user meant**. The page switches to that entry's page and opens its picker (or
 * reads the clipboard) once, exactly as if the user had tapped the entry here.
 *
 * - [MD] / [WORD] / [PASTE] land on 文本整理 (LLM): the text goes into the window and
 *   「整理为 Markdown」 cleans it up.
 * - [IMAGE] / [PDF] land on 文字识别 (OCR): the model reads the picture / the scan.
 */
enum class AiEntry { MD, WORD, IMAGE, PDF, PASTE }

/** True when this build has a recognition pipeline for [spec] (PP-OCRv6 tflite). */
internal fun runsOcrPipeline(spec: ModelSpec): Boolean =
    spec.role == ModelRole.OCR && spec.runtime == Runtime.LITERT

/** P8: every LiteRT-LM text bundle runs in the 文本整理 page (LlmChat). */
internal fun runsLlmPipeline(spec: ModelSpec): Boolean =
    spec.role == ModelRole.LLM && spec.runtime == Runtime.LITERT

/** A1/A3: every LiteRT-LM vision bundle runs here (Gemma 4 E4B/E2B, Qwen-VL, Qwen3.5-VL). */
internal fun runsVlmPipeline(spec: ModelSpec): Boolean =
    spec.role == ModelRole.VLM && spec.runtime == Runtime.LITERT

/**
 * 1.3.81: fixed preset for the 文本整理 tab. This tab is a **tool**: the model only
 * normalises the OCR output into Markdown (structure, not content). Free chat with
 * no preset lives on the 对话 page.
 */
private const val MARKDOWN_CONVERT_PROMPT =
    "你是 Markdown 排版助手。把用户提供的 OCR / 扫描文字整理成干净的 Markdown：" +
        "保持原有顺序与层级，标题用 #、##、###，列表项用 -，删除页眉、页脚、页码和重复空白；" +
        "不要改写原意，不要添加解释。只输出 Markdown 正文。"

/** Stored choice if it is usable and ready; otherwise the first ready model of the role. */
private fun resolveOcr(ready: Set<String>, stored: String): ModelSpec? {
    val storedSpec = ModelCatalog.builtIn.firstOrNull { it.id == stored }
    if (storedSpec != null && storedSpec.id in ready && runsOcrPipeline(storedSpec)) return storedSpec
    return ModelCatalog.builtIn.firstOrNull { runsOcrPipeline(it) && it.id in ready }
}

private fun resolveVlm(ready: Set<String>, stored: String): ModelSpec? {
    val storedSpec = ModelCatalog.builtIn.firstOrNull { it.id == stored && runsVlmPipeline(it) }
    if (storedSpec != null && storedSpec.id in ready) return storedSpec
    return ModelCatalog.builtIn.firstOrNull { runsVlmPipeline(it) && it.id in ready }
}

/** 1.3.81: the same rule for the 文本整理 page. */
private fun resolveLlm(ready: Set<String>, stored: String): ModelSpec? {
    val storedSpec = ModelCatalog.builtIn.firstOrNull { it.id == stored && runsLlmPipeline(it) }
    if (storedSpec != null && storedSpec.id in ready) return storedSpec
    return ModelCatalog.builtIn.firstOrNull { runsLlmPipeline(it) && it.id in ready }
}

@Composable
fun AiAssistScreen(
    backdrop: GlassBackdrop,
    /**
     * 1.3.14: a PDF import drops its text-layer Markdown here instead of opening the
     * editor, so the user can edit it and then 「转 Markdown」「导入至思维导图」
     * Consumed once (`onSeedConsumed` clears it in the shell).
     */
    seed: AiSeed? = null,
    onSeedConsumed: () -> Unit = {},
    onCreateDocFromText: (title: String, markdown: String) -> Unit = { _, _ -> },
    /** 1.3.21: shell-owned window text, so switching tabs does not erase it. */
    composer: AiComposerState = remember { AiComposerState() },
    /**
     * 1.3.111: a home 「导入」 row asked for one specific AI entry. Consumed once,
     * right after the page appears (the shell clears it through
     * [onPendingEntryConsumed]), so coming back here later starts clean.
     */
    pendingEntry: AiEntry? = null,
    onPendingEntryConsumed: () -> Unit = {},
    /**
     * 1.3.35: shell-owned scope for the PDF text-layer read. The page is disposed on
     * a tab switch, so a page-scoped coroutine would be cancelled mid-read.
     */
    scope: CoroutineScope = rememberCoroutineScope(),
) {
    val p = LocalChePalette.current
    val layout = LocalCheLayout.current
    // 1.3.35: the shell-owned composer is the single source of truth for the window
    // text and the recognition progress. The page is disposed on a tab switch, so
    // local copies lost “识别中…” mid-run; reading composer here keeps the indicator
    // and lets a result that lands while away show up when the page comes back.
    val ocrText: String = composer.text
    val ocrMeta: String? = composer.meta
    val runningLabel: String? = composer.runningLabel
    val imageRunning: Boolean = composer.imageRunning
    val pdfRunning: Boolean = composer.pdfRunning
    val pdfDone: Int = composer.pdfDone
    val pdfTotal: Int = composer.pdfTotal
    val vlmRunning: Boolean = composer.vlmRunning
    val mode: AiMode = composer.mode
    var pickerRole by remember { mutableStateOf<ModelRole?>(null) }
    val wide = !layout.sidebarOverlays

    // Readiness is re-checked on each entry into this page (returning from 「AI 模型」
    // recreates the screen), so a download/import shows up without restarting.
    //
    // "Ready" has two forms for the OCR pipeline: the downloader's `.installed`
    // marker, or the four graphs simply being on disk —— the device's PP-OCRv6 was
    // copied in by hand in P7 and has no marker, yet it is the model that runs.
    val readyIds = remember {
        ModelCatalog.builtIn
            .filter { spec ->
                AppPlatform.current.modelReady(spec) ||
                    (runsOcrPipeline(spec) && AppPlatform.current.ocrModelPresent(spec.id)) ||
                    (spec.role == ModelRole.VLM && AppPlatform.current.vlmModelPresent(spec.id)) ||
                    (runsLlmPipeline(spec) && AppPlatform.current.llmModelPresent(spec.id))
            }
            .map { it.id }
            .toSet()
    }
    val ocrSpec = resolveOcr(readyIds, AppearancePrefs.selectedOcrModelId)
    val vlmSpec = resolveVlm(readyIds, AppearancePrefs.selectedVlmModelId)
    val llmSpec = resolveLlm(readyIds, AppearancePrefs.selectedLlmModelId)
    val ocrName = ocrSpec?.displayName
    val vlmName = vlmSpec?.displayName
    val llmName = llmSpec?.displayName
    val currentModeRole = when (mode) {
        AiMode.OCR -> ModelRole.OCR
        AiMode.VISION -> ModelRole.VLM
        AiMode.LLM -> ModelRole.LLM
    }
    val currentModelLabel = when (mode) {
        AiMode.OCR -> ocrName ?: "OCR 未就绪"
        AiMode.VISION -> vlmName ?: "视觉未就绪"
        AiMode.LLM -> llmName ?: "文本未就绪"
    }
    val currentModelActive = when (mode) {
        AiMode.OCR -> ocrName != null
        AiMode.VISION -> vlmName != null
        AiMode.LLM -> llmName != null
    }

    val applyResult: (OcrImageResult) -> Unit = { result ->
        composer.runningLabel = null
        val error = result.error
        if (error != null) {
            AppPlatform.current.toast(error)
        } else {
            // Write straight to the shell holder: the result can land while the page
            // is disposed, and a later visit must still show it.
            composer.text = result.text.ifBlank { result.lines.joinToString("\n") { it.text } }
            composer.meta = metaLine(result)
        }
    }

    // A PDF import lands here: the text-layer Markdown is already in the window, ready
    // to edit. Runs once —— the shell clears `seed` right after.
    LaunchedEffect(seed) {
        val incoming = seed ?: return@LaunchedEffect
        composer.text = incoming.text
        composer.meta = "来自「${incoming.source}」· 可直接编辑，再转 Markdown"
        onSeedConsumed()
    }

    // P7-4: system picker (image/*) -> platform OCR -> generation window.
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        composer.imageRunning = true
        composer.runningLabel = "识别中…"
        AppPlatform.current.runOcrOnImage(uri.toString(), ocrSpec?.id.orEmpty()) { result ->
            composer.imageRunning = false
            applyResult(result)
        }
    }

    // D10: PDF 识别 auto-detects —— text layer first (PDFBox, seconds, keeps the
    // font-size hierarchy), else per-page OCR (PdfRenderer + PP-OCRv6 for scans).
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        composer.pdfRunning = true
        composer.pdfDone = 0
        composer.pdfTotal = 0
        composer.runningLabel = "读取 PDF…"
        scope.launch {
            val extract = withContext(Dispatchers.IO) { AppPlatform.current.readPdf(uri.toString()) }
            val markdown = PdfOutline.toMarkdown(extract)
            if (markdown.isNullOrBlank()) {
                // No usable text layer (scan / mojibake / open error) -> OCR per page.
                composer.runningLabel = "识别中…"
                AppPlatform.current.runOcrOnPdf(
                    uri = uri.toString(),
                    modelId = ocrSpec?.id.orEmpty(),
                    onProgress = { done, total ->
                        composer.pdfDone = done
                        composer.pdfTotal = total
                        composer.runningLabel = "识别 ${done}/${total} 页…"
                    },
                ) { result ->
                    composer.pdfRunning = false
                    applyResult(result)
                }
            } else {
                composer.pdfRunning = false
                composer.runningLabel = null
                composer.text = markdown
                composer.meta = "来自「PDF 文字层」· ${extract.pageCount} 页 · 可直接编辑，再转 Markdown"
            }
        }
    }

    // D10: Markdown / Word entries —— read the text and drop it into the window.
    // 1.3.111: OpenDocument (not GetContent) so the row can offer a few MIME types —
    // `.md` has no universal type and some pickers report the file as octet-stream.
    val mdPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) { AppPlatform.current.readTextFromUri(uri.toString()) }
            if (text.isNullOrBlank()) {
                AppPlatform.current.toast("打不开这个 Markdown 文件")
            } else {
                composer.text = text
                composer.meta = "来自「Markdown」· ${text.length} 字 · 可直接编辑，再转 Markdown"
            }
        }
    }

    val wordPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) { AppPlatform.current.readDocx(uri.toString()) }
            if (text.isNullOrBlank()) {
                AppPlatform.current.toast("打不开这个 Word 文档（只支持 .docx）")
            } else {
                composer.text = text
                composer.meta = "来自「Word 文档」· ${text.length} 字 · 可直接编辑，再转 Markdown"
            }
        }
    }

    // A1: the vision model reads a picked image / PDF and streams Markdown into the
    // window (live progress). Same shell-owned holder so a tab switch cannot lose a
    // half-finished read; the result lands in the window when it is done.
    val applyVlmResult: (VlmImageResult) -> Unit = { result ->
        composer.vlmRunning = false
        composer.runningLabel = null
        val error = result.error
        if (error != null) {
            AppPlatform.current.toast(error)
        } else {
            composer.text = result.text
            composer.meta = "视觉模型 · ${result.backend} · " +
                "${"%.1f".format(result.totalMs / 1000.0)} s · ${result.text.length} 字"
        }
    }

    val vlmPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        composer.vlmRunning = true
        composer.runningLabel = "视觉模型理解中…"
        AppPlatform.current.runVlmOnImage(
            uri = uri.toString(),
            modelId = vlmSpec?.id.orEmpty(),
            onProgress = { partial ->
                composer.text = partial
                composer.runningLabel = "视觉模型理解中 · ${partial.length} 字"
            },
            listener = applyVlmResult,
        )
    }

    val vlmPdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        composer.vlmRunning = true
        composer.runningLabel = "视觉模型理解中…"
        AppPlatform.current.runVlmOnPdf(
            uri = uri.toString(),
            modelId = vlmSpec?.id.orEmpty(),
            onProgress = { partial ->
                composer.text = partial
                composer.runningLabel = "视觉模型理解中 · ${partial.length} 字"
            },
            listener = applyVlmResult,
        )
    }

    // Shared by the wide and narrow layouts. Every write goes to the shell holder,
    // so a tab switch cannot lose it (1.3.21 / 1.3.35).
    val onTextChange: (String) -> Unit = {
        composer.text = it
    }
    val onClear: () -> Unit = {
        composer.clear()
    }
    val onToMarkdown: () -> Unit = {
        composer.text = MarkdownText.toMarkdown(composer.text.lines())
        composer.meta = "Markdown · 已按预设规则整理"
    }
    val onImport: () -> Unit = {
        val title = ocrText.lineSequence()
            .firstOrNull { it.trim().startsWith("# ") }
            ?.removePrefix("# ")?.trim()
            .orEmpty()
            .ifBlank { "识别结果" }
        onCreateDocFromText(title, ocrText)
    }
    val onVisionImage: () -> Unit = {
        if (vlmSpec == null) {
            AppPlatform.current.toast("需要先在「AI 模型」里下载或导入视觉模型")
        } else {
            vlmPicker.launch("image/*")
        }
    }
    val onVisionPdf: () -> Unit = {
        if (vlmSpec == null) {
            AppPlatform.current.toast("需要先在「AI 模型」里下载或导入视觉模型")
        } else {
            vlmPdfPicker.launch("application/pdf")
        }
    }

    // 1.3.111: the home 「导入」 sheet's five AI rows land here. Each one selects its
    // page and opens that entry once — the shell clears `pendingEntry` immediately, so
    // a later visit (or a tab switch) does not fire the picker again.
    LaunchedEffect(pendingEntry) {
        val entry = pendingEntry ?: return@LaunchedEffect
        onPendingEntryConsumed()
        when (entry) {
            AiEntry.MD -> {
                composer.mode = AiMode.LLM
                mdPicker.launch(
                    arrayOf("text/markdown", "text/plain", "text/*", "application/octet-stream"),
                )
            }

            AiEntry.WORD -> {
                composer.mode = AiMode.LLM
                wordPicker.launch(
                    arrayOf(
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        "application/octet-stream",
                        "*/*",
                    ),
                )
            }

            AiEntry.IMAGE -> {
                composer.mode = AiMode.OCR
                imagePicker.launch("image/*")
            }

            AiEntry.PDF -> {
                composer.mode = AiMode.OCR
                pdfPicker.launch("application/pdf")
            }

            AiEntry.PASTE -> {
                composer.mode = AiMode.LLM
                val clip = AppPlatform.current.readClipboard()
                if (clip.isNullOrBlank()) {
                    AppPlatform.current.toast("剪贴板里没有文字——把要整理的文字粘贴到上面的窗口")
                } else {
                    composer.text = clip
                    composer.meta = "来自「剪贴板」· ${clip.length} 字 · 可直接编辑，再转 Markdown"
                }
            }
        }
    }

    // ---------- 1.3.81: 文本整理（LLM 把识别结果转成 Markdown） ----------
    // Fixed preset, no free-form chat: this tab is a formatting tool. The result
    // streams into the same window, so 「导入至思维导图」 works right after.
    val llmRunning: Boolean = composer.llmRunning
    val convertWithLlm: () -> Unit = convert@{
        if (composer.llmRunning) return@convert
        val spec = llmSpec
        if (spec == null) {
            AppPlatform.current.toast("需要先在「AI 模型」里下载或导入文本模型")
            return@convert
        }
        val source = composer.text
        if (source.isBlank()) {
            AppPlatform.current.toast("先用识别入口得到文字，或直接粘贴到上面的窗口")
            return@convert
        }
        if (source.length > 12_000) {
            AppPlatform.current.toast("文字较长（${source.length} 字），可能超出模型上下文")
        }
        composer.originalBeforeLlm = source
        composer.llmRunning = true
        composer.runningLabel = "加载文本模型…"

        AppPlatform.current.runLlmChat(
            modelId = spec.id,
            prompt = source,
            options = LlmChatOptions(
                systemPrompt = MARKDOWN_CONVERT_PROMPT,
                // Deterministic formatting, not creative writing.
                temperature = 0.2,
                topP = 0.90,
                topK = 20,
                maxOutputTokens = 2048,
                maxContextTokens = 8192,
            ),
            onStatus = { phase ->
                composer.runningLabel =
                    if (phase.contains("加载")) "加载文本模型…" else "LLM 整理中…"
            },
            onProgress = { partial ->
                // Live progress in the window itself, which is also the result.
                composer.text = partial
                composer.runningLabel = "LLM 整理中 · ${partial.length} 字"
            },
            listener = { result ->
                composer.llmRunning = false
                composer.runningLabel = null
                val error = result.error
                if (error != null) {
                    composer.text = composer.originalBeforeLlm ?: ""
                    composer.meta = "LLM 整理失败，已恢复原文"
                    AppPlatform.current.toast(error)
                } else {
                    composer.text = result.text
                    composer.meta = "LLM 整理 · ${spec.displayName} · " +
                        "${"%.1f".format(result.totalMs / 1000.0)} s · ${result.text.length} 字 · 可直接导入导图"
                }
            },
        )
    }
    val restoreOriginal: () -> Unit = {
        val original = composer.originalBeforeLlm
        if (original != null && !composer.llmRunning) {
            composer.text = original
            composer.meta = "已恢复识别原文"
            composer.originalBeforeLlm = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // 1.3.86: the bottom action row must NOT dodge the keyboard (user request) —
            // exclude the IME from the inset padding so the buttons stay put while typing.
            .windowInsetsPadding(WindowInsets.safeDrawing.exclude(WindowInsets.ime))
            // Clear the floating nav capsule: it is drawn in the overlay layer, on
            // top of the page, so the page has to reserve its height itself.
            .padding(
                start = GlassTokens.Space.screen,
                end = GlassTokens.Space.screen,
                top = GlassTokens.Space.m,
                bottom = layout.bottomReserved,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(GlassTokens.Size.topBarHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "AI 辅助",
                color = p.textPrimary,
                fontSize = GlassTokens.Font.pageTitle,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.weight(1f))
            StatusChip(
                text = currentModelLabel,
                active = currentModelActive,
                onClick = { pickerRole = currentModeRole },
            )
        }

        Spacer(Modifier.height(GlassTokens.Space.m))

        // Two dedicated pages: OCR 识别 vs 视觉理解. The model chip above shows and
        // switches the *current* page's model.
        ModeSwitch(mode = mode, onSelect = { composer.mode = it })

        Spacer(Modifier.height(GlassTokens.Space.m))

        // Any recognition locks the entry buttons, so two heavy on-device jobs never
        // run at once (VLM alone is ~1.2 GB RSS). The LLM rewrite counts too: it owns
        // the same window, so starting an OCR next to it would fight over the text.
        val recognitionBusy = imageRunning || pdfRunning || vlmRunning || llmRunning

        GenerationWindow(
            modifier = Modifier.weight(1f),
            backdrop = backdrop,
            text = ocrText,
            meta = runningLabel ?: ocrMeta,
            onTextChange = onTextChange,
            onClear = onClear,
            onToMarkdown = onToMarkdown,
            onImport = onImport,
        )
        Spacer(Modifier.height(GlassTokens.Space.m))

        if (mode == AiMode.LLM) {
            // The LLM tab is a formatting tool: one button, one fixed preset.
            AiTextTab(
                llmRunning = llmRunning,
                llmSpec = llmSpec,
                llmName = llmName,
                text = ocrText,
                hasOriginal = composer.originalBeforeLlm != null,
                onConvert = convertWithLlm,
                onRestoreOriginal = restoreOriginal,
            )
        } else if (mode == AiMode.VISION) {
            AiVlmTab(
                backdrop = backdrop,
                vlmRunning = vlmRunning,
                visionReady = vlmSpec != null,
                recognitionBusy = recognitionBusy,
                compact = !wide,
                onVisionImage = onVisionImage,
                onVisionPdf = onVisionPdf,
            )
        } else {
            AiOcrTab(
                backdrop = backdrop,
                imageRunning = imageRunning,
                pdfRunning = pdfRunning,
                pdfDone = pdfDone,
                pdfTotal = pdfTotal,
                recognitionBusy = recognitionBusy,
                compact = !wide,
                onMd = {
                    mdPicker.launch(
                        arrayOf("text/markdown", "text/plain", "text/*", "application/octet-stream"),
                    )
                },
                onWord = {
                    wordPicker.launch(
                        arrayOf(
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                            "application/octet-stream",
                            "*/*",
                        ),
                    )
                },
                onImage = { imagePicker.launch("image/*") },
                onPdf = { pdfPicker.launch("application/pdf") },
            )
        }
    }

    pickerRole?.let { role ->
        ModelPickerDialog(
            role = role,
            readyIds = readyIds,
            selectedId = when (role) {
                ModelRole.OCR -> ocrSpec?.id
                ModelRole.VLM -> vlmSpec?.id
                ModelRole.LLM -> llmSpec?.id
            },
            backdrop = backdrop,
            onSelect = { spec ->
                when (role) {
                    ModelRole.OCR -> AppearancePrefs.selectOcrModel(spec.id)
                    ModelRole.VLM -> AppearancePrefs.selectVlmModel(spec.id)
                    ModelRole.LLM -> {
                        // 文本整理 is single-shot; a new model starts a fresh conversation.
                        AppearancePrefs.selectLlmModel(spec.id)
                        AppPlatform.current.resetLlmChat()
                    }
                }
                pickerRole = null
            },
            onDismiss = { pickerRole = null },
        )
    }
}

/** "3 页 · 22 行 · 1980 ms · CPU · 1240×1754" (pages only when it is a PDF). */
private fun metaLine(result: OcrImageResult): String {
    val pages = when {
        result.pageTotal > 1 && result.pages < result.pageTotal -> "第 ${result.pages}/${result.pageTotal} 页 · "
        result.pageTotal > 1 -> "${result.pages} 页 · "
        else -> ""
    }
    return "$pages${result.lines.size} 行 · ${"%.0f".format(result.totalMs)} ms · " +
        "${result.backend} · ${result.width}×${result.height}"
}
