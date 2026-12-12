package com.huiguang.mindmap.ui.debug

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.ai.ModelCatalog
import com.huiguang.mindmap.ai.ModelRole
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.util.AppPlatform
import com.huiguang.mindmap.util.LlmChatResult

/**
 * Debug page (reached by long-pressing 「绘光导图」 in 设置 → 关于).
 *
 * 1.3.136: rewritten down to the three self-tests that still earn their place —
 * **OCR**, **VLM** and **LLM** — all of which run the real on-device runtimes.
 * Everything else the page used to carry (glass/material A/B/C comparisons,
 * node-count stress tests, generated test documents, core/PDF/avatar/node-image
 * round trips, OOBE replay, model URL connectivity) was removed at the user's
 * request: those flows are either covered by unit tests or by a normal run of
 * the feature, and the page had grown into a second app.
 *
 * The header is just `/debug`; the old 「玻璃验真」 subtitle no longer described it.
 */
private const val PPOCR_MODEL = "pp-ocrv6-small"

/** A3: the LiteRT-LM vision bundles the debug page can smoke-test, one button each. */
private val VLM_SELF_TEST_MODELS = listOf(
    "Gemma 4 E4B" to "gemma4-e4b",
    "Gemma 4 E2B" to "gemma4-e2b",
    "Qwen2-VL 2B" to "qwen2-vl-2b",
    "Qwen3.5 2B VL" to "qwen3.5-2b-vl",
)

/** P8: every text model in the catalogue, one smoke-test button each. */
private val LLM_SELF_TEST_MODELS: List<Pair<String, String>> by lazy {
    ModelCatalog.builtIn.filter { it.role == ModelRole.LLM }.map { it.displayName to it.id }
}

/** A question whose answer is short, so the self-test measures load + first token, not length. */
private const val LLM_SELF_TEST_PROMPT = "用一句中文介绍你自己，不超过 40 个字。"

@Composable
fun DebugScreen(onBack: () -> Unit) {
    var ppResult by remember { mutableStateOf<String?>(null) }
    var ppRunning by remember { mutableStateOf(false) }
    var pdfResult by remember { mutableStateOf<String?>(null) }
    var pdfRunning by remember { mutableStateOf(false) }
    var vlmResult by remember { mutableStateOf<String?>(null) }
    var vlmRunning by remember { mutableStateOf(false) }
    var llmResult by remember { mutableStateOf<String?>(null) }
    var llmRunning by remember { mutableStateOf(false) }

    // 1.3.136: this page is a shell overlay, so nothing insets it for us — without
    // the top inset the 返回 row sat half under the status bar (seen on the tablet).
    val statusTop = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    // Solid page: the cards are opaque, so a transparent page only made the intro
    // paragraph unreadable over a bright wallpaper (360 dp phone screenshot).
    Box(modifier = Modifier.fillMaxSize().background(GlassTokens.Background)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = GlassTokens.ScreenPadding,
                end = GlassTokens.ScreenPadding,
                top = GlassTokens.ScreenPadding + statusTop,
                bottom = GlassTokens.ScreenPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(GlassTokens.SectionSpacing),
        ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(GlassTokens.ItemSpacing)) {
                BasicText(
                    text = "← 返回",
                    modifier = Modifier
                        .clip(RoundedCornerShape(GlassTokens.CapsuleCorner))
                        .clickable(onClick = onBack)
                        .padding(
                            horizontal = GlassTokens.BackHorizontalPadding,
                            vertical = GlassTokens.BackVerticalPadding,
                        ),
                    style = TextStyle(
                        color = GlassTokens.Accent,
                        fontSize = GlassTokens.BodySize,
                    ),
                )
                BasicText(
                    text = "/debug",
                    style = TextStyle(
                        color = GlassTokens.PrimaryText,
                        fontSize = GlassTokens.PageTitleSize,
                        fontWeight = FontWeight.SemiBold,
                    ),
                )
                BasicText(
                    text = "本地模型自检：OCR / 视觉 / 文本，跑的都是设备上真正的运行时。" +
                        "模型先在「AI 模型」里就绪，一页一个按钮，结果直接写在本页。",
                    style = TextStyle(
                        color = GlassTokens.SecondaryText,
                        fontSize = GlassTokens.BodySize,
                    ),
                )
            }
        }

        item {
            OcrSelfTestSection(
                ppResult = ppResult,
                ppRunning = ppRunning,
                onRunPp = {
                    ppRunning = true
                    ppResult = null
                    AppPlatform.current.runPpOcrSelfTest { text ->
                        ppResult = text
                        ppRunning = false
                    }
                },
                pdfResult = pdfResult,
                pdfRunning = pdfRunning,
                onRunPdf = {
                    pdfRunning = true
                    pdfResult = null
                    AppPlatform.current.runPdfOcrSelfTest(PPOCR_MODEL) { text ->
                        pdfResult = text
                        pdfRunning = false
                    }
                },
            )
        }

        item {
            VlmSelfTestSection(
                models = VLM_SELF_TEST_MODELS,
                result = vlmResult,
                running = vlmRunning,
                onRun = { modelId ->
                    vlmRunning = true
                    vlmResult = null
                    AppPlatform.current.runVlmSelfTest(modelId) { text ->
                        vlmResult = text
                        vlmRunning = false
                    }
                },
            )
        }

        // P8: the same LiteRT-LM runtime the 文本对话 page uses, one question per model.
        item {
            LlmSelfTestSection(
                models = LLM_SELF_TEST_MODELS,
                result = llmResult,
                running = llmRunning,
                onRun = { modelId ->
                    llmRunning = true
                    llmResult = null
                    val started = AppPlatform.current.runLlmChat(
                        modelId = modelId,
                        prompt = LLM_SELF_TEST_PROMPT,
                        onStatus = { },
                        onProgress = { },
                        listener = { r ->
                            llmRunning = false
                            llmResult = llmReport(modelId, r)
                        },
                    )
                    if (!started) llmRunning = false
                },
                // P8: the second message must reuse the loaded engine **and** the same
                // conversation (multi-turn). Both numbers show up in the report.
                onRunTwoTurns = { modelId ->
                    llmRunning = true
                    llmResult = null
                    AppPlatform.current.runLlmChat(
                        modelId = modelId,
                        prompt = "用一句话说明什么是思维导图。",
                        onStatus = { },
                        onProgress = { },
                        listener = { first ->
                            AppPlatform.current.runLlmChat(
                                modelId = modelId,
                                prompt = "请把上一句回答缩短到 10 个字以内。",
                                onStatus = { },
                                onProgress = { },
                                listener = { second ->
                                    llmRunning = false
                                    llmResult = "【第 1 轮】\n" + llmReport(modelId, first) +
                                        "\n\n【第 2 轮 · 同一会话】\n" + llmReport(modelId, second)
                                },
                            )
                        },
                    )
                },
            )
        }
        }
    }
}

/** PP-OCRv6 on a synthetic page, plus the same pipeline over a generated PDF. */
@Composable
private fun OcrSelfTestSection(
    ppResult: String?,
    ppRunning: Boolean,
    onRunPp: () -> Unit,
    pdfResult: String?,
    pdfRunning: Boolean,
    onRunPdf: () -> Unit,
) {
    InfoCard(title = "OCR 自检") {
        BasicText(
            text = "在白色画布上画五行中文，交给本机 PP-OCRv6 识别（含 960 宽行图与长行切片）；" +
                "PDF 那条走 PdfRenderer → 整页 OCR，和「导入 PDF」同一条腿。logcat -s PPOCR 看毫秒数。",
            style = TextStyle(
                color = GlassTokens.SecondaryText,
                fontSize = GlassTokens.CaptionSize,
            ),
        )
        SelfTestButton(
            label = if (ppRunning) "PP-OCRv6 运行中…" else "PP-OCRv6 自检（960 宽行）",
            enabled = !ppRunning,
            onClick = onRunPp,
            accent = true,
        )
        ppResult?.let { SelfTestResult(it) }
        SelfTestButton(
            label = if (pdfRunning) "PDF 识别中…" else "PDF 识别自检（PdfRenderer → 整页 OCR）",
            enabled = !pdfRunning,
            onClick = onRunPdf,
            accent = false,
        )
        pdfResult?.let { SelfTestResult(it) }
    }
}

@Composable
private fun VlmSelfTestSection(
    models: List<Pair<String, String>>,
    result: String?,
    running: Boolean,
    onRun: (String) -> Unit,
) {
    InfoCard(title = "视觉自检（LiteRT-LM）") {
        BasicText(
            text = "逐个模型用 LiteRT-LM 加载本机 .litertlm，喂一张 640×480 测试图，" +
                "要它用一句中文描述。先 GPU、失败再回落 CPU；logcat -s huiguang_vlm 看数字。" +
                "模型必须先下载/导入到本机。",
            style = TextStyle(
                color = GlassTokens.SecondaryText,
                fontSize = GlassTokens.CaptionSize,
            ),
        )
        models.forEach { (label, id) ->
            SelfTestButton(
                label = if (running) "VLM 加载/推理中…（可能 1–3 分钟）" else "$label 自检（GPU → CPU）",
                enabled = !running,
                onClick = { onRun(id) },
                accent = false,
            )
        }
        result?.let { SelfTestResult(it) }
    }
}

/**
 * P8: one button per text model. Runs the same `LlmChat` path the 文本对话 page
 * uses (engine load, first token, total, chunk count) so a model that cannot load
 * is visible here without opening a chat.
 */
@Composable
private fun LlmSelfTestSection(
    models: List<Pair<String, String>>,
    result: String?,
    running: Boolean,
    onRun: (String) -> Unit,
    onRunTwoTurns: (String) -> Unit,
) {
    InfoCard(title = "文本自检（LiteRT-LM）") {
        BasicText(
            text = "逐个模型加载本机 .litertlm，问一句「$LLM_SELF_TEST_PROMPT」。" +
                "首次加载 5–90 秒；同一模型第二次是热的。logcat -s huiguang_llm 看首字/速度。" +
                "模型要先在「AI 模型」里下载或导入（也可直接放在 下载/绘光/AI模型/<id>/）。",
            style = TextStyle(
                color = GlassTokens.SecondaryText,
                fontSize = GlassTokens.CaptionSize,
            ),
        )
        models.forEach { (label, id) ->
            SelfTestButton(
                label = if (running) "文本模型加载/推理中…" else "$label 自检（GPU → CPU）",
                enabled = !running,
                onClick = { onRun(id) },
                accent = false,
            )
        }
        SelfTestButton(
            label = if (running) "文本模型加载/推理中…" else "两轮上下文自检（Qwen3 0.6B，验证热引擎 + 多轮）",
            enabled = !running,
            onClick = { onRunTwoTurns("qwen3-0.6b") },
            accent = false,
        )
        result?.let { SelfTestResult(it) }
    }
}

/** One reply as a compact report line + its text (P8 self-test). */
private fun llmReport(modelId: String, r: LlmChatResult): String = buildString {
    append(modelId)
    append(" · ").append(if (r.error != null) "失败" else "完成")
    if (r.backend.isNotBlank()) append(" · ").append(r.backend)
    if (r.loadMs > 0) append(" · 加载 ").append("%.1f".format(r.loadMs / 1000.0)).append(" s")
    if (r.firstTokenMs > 0) append(" · 首字 ").append("%.1f".format(r.firstTokenMs / 1000.0)).append(" s")
    append(" · ").append("%.1f".format(r.totalMs / 1000.0)).append(" s")
    append(" · ").append(r.chunks).append(" chunk · ").append(r.text.length).append(" 字")
    if (r.cancelled) append(" · 已停止")
    append('\n')
    r.error?.let { append("错误：").append(it).append('\n') }
    append("输出：").append(r.text.ifBlank { "（空）" })
}

@Composable
private fun SelfTestButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    accent: Boolean,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            // 1.3.136: a fixed height clipped a long label on a 360 dp phone (the
            // PP-OCRv6 button wrapped to two lines). Let it grow instead.
            .heightIn(min = if (accent) 48.dp else 44.dp)
            .clip(RoundedCornerShape(GlassTokens.CapsuleCorner))
            .background(
                if (accent) GlassTokens.Accent else GlassTokens.Accent.copy(alpha = 0.12f),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = GlassTokens.Space.m, vertical = GlassTokens.Space.m),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                color = if (accent) Color.White else GlassTokens.Accent,
                fontSize = if (accent) GlassTokens.BodySize else GlassTokens.CaptionSize,
                fontWeight = if (accent) FontWeight.Medium else FontWeight.Normal,
            ),
        )
    }
}

@Composable
private fun SelfTestResult(text: String) {
    BasicText(
        text = text,
        style = TextStyle(
            color = GlassTokens.PrimaryText,
            fontSize = GlassTokens.CaptionSize,
            lineHeight = GlassTokens.UrlLineHeight,
        ),
    )
}

@Composable
private fun InfoCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(GlassTokens.CardCorner))
            .background(GlassTokens.CardBackground)
            .border(
                GlassTokens.StrokeWidth,
                GlassTokens.SubtleStroke,
                RoundedCornerShape(GlassTokens.CardCorner),
            )
            .padding(GlassTokens.CapsulePadding),
        verticalArrangement = Arrangement.spacedBy(GlassTokens.ItemSpacing),
    ) {
        BasicText(
            text = title,
            style = TextStyle(
                color = GlassTokens.PrimaryText,
                fontSize = GlassTokens.SectionTitleSize,
                fontWeight = FontWeight.SemiBold,
            ),
        )
        content()
    }
}
