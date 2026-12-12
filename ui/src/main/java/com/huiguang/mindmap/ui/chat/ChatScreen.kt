package com.huiguang.mindmap.ui.chat

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.huiguang.mindmap.ai.ModelCatalog
import com.huiguang.mindmap.ai.ModelRole
import com.huiguang.mindmap.ai.ModelSpec
import com.huiguang.mindmap.ui.components.GlassDialog
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.glass.GlassEngine
import com.huiguang.mindmap.ui.glass.GlassSurface
import com.huiguang.mindmap.ui.glass.LocalPageBackdrop
import com.huiguang.mindmap.ui.glass.SurfaceKind
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalCheLayout
import com.huiguang.mindmap.ui.theme.LocalChePalette
import com.huiguang.mindmap.util.AppPlatform
import com.huiguang.mindmap.util.LlmChatOptions

/**
 * 1.3.81 · 对话 (the fourth bottom-bar page): a **free** chat with any local model.
 *
 * Deliberately different from the AI page's 文本整理 tab:
 *  - **no preset prompt** — [LlmChatOptions.systemPrompt] defaults to empty, so the
 *    model gets nothing but the user's message (a system prompt is opt-in, editable
 *    in the parameters sheet);
 *  - **any ready model** — LLM and VLM bundles are listed together; a VLM one can
 *    take an attached image;
 *  - **every generation knob is adjustable** — temperature, top-p, top-k, max output,
 *    context window and thinking, persisted and applied from the next message.
 *
 * Chat state lives in [ChatState], owned by the shell (`MainActivity`), so switching
 * tabs never loses the conversation or a half-finished stream.
 */
class ChatState {
    val messages = mutableStateListOf<ChatMessage>()

    var input by mutableStateOf("")

    /** A reply is streaming. */
    var running by mutableStateOf(false)

    /** The model is loading (first message after opening the app / switching model). */
    var loading by mutableStateOf(false)

    /** Coarse phase line under the history ("加载模型…" / "生成中…"). */
    var phase by mutableStateOf<String?>(null)

    /** VLM only: a picked image waiting to be attached to the next message. */
    var imageUri by mutableStateOf<String?>(null)

    val busy: Boolean get() = running || loading

    val lastReply: String
        get() = messages.lastOrNull { it.role == ChatRole.ASSISTANT && it.text.isNotBlank() }?.text.orEmpty()

    fun newChat() {
        messages.clear()
        input = ""
        phase = null
        running = false
        loading = false
        imageUri = null
    }
}

/** Every role's model runs here as long as it is a LiteRT bundle. */
private fun runsChatPipeline(spec: ModelSpec): Boolean = spec.role != ModelRole.OCR

@Composable
fun ChatScreen(
    backdrop: GlassBackdrop,
    state: ChatState,
    onCreateDocFromText: (title: String, markdown: String) -> Unit,
) {
    val p = LocalChePalette.current
    val layout = LocalCheLayout.current

    // Readiness is re-checked on each entry into this page (returning from 「AI 模型」
    // recreates the screen), same rule as the AI page: private `.installed` marker or
    // the file simply being on disk.
    val ready = remember {
        ModelCatalog.builtIn
            .filter { spec ->
                runsChatPipeline(spec) && (
                    AppPlatform.current.modelReady(spec) ||
                        (spec.role == ModelRole.VLM && AppPlatform.current.vlmModelPresent(spec.id)) ||
                        (spec.role == ModelRole.LLM && AppPlatform.current.llmModelPresent(spec.id))
                    )
            }
    }
    val spec = ready.firstOrNull { it.id == AppearancePrefs.selectedChatModelId }
        ?: ready.firstOrNull { it.role == ModelRole.LLM }
        ?: ready.firstOrNull()

    var showPicker by remember { mutableStateOf(false) }
    var showParams by remember { mutableStateOf(false) }
    val vision = spec?.role == ModelRole.VLM

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        state.imageUri = uri.toString()
    }

    val send: () -> Unit = send@{
        if (state.busy) return@send
        val model = spec
        if (model == null) {
            AppPlatform.current.toast("需要先在「AI 模型」里下载或导入一个模型")
            return@send
        }
        val question = state.input.trim()
        if (question.isEmpty()) return@send
        val image = if (model.role == ModelRole.VLM) state.imageUri else null

        val userMessage = ChatMessage(ChatRole.USER, question)
        userMessage.hadImage = image != null
        state.messages += userMessage
        state.input = ""
        state.imageUri = null

        val reply = ChatMessage(ChatRole.ASSISTANT, "")
        state.messages += reply
        state.running = true
        state.loading = true
        state.phase = "加载模型…"

        val options = LlmChatOptions(
            systemPrompt = AppearancePrefs.chatSystemPrompt,
            temperature = AppearancePrefs.chatTemperature.toDouble(),
            topP = AppearancePrefs.chatTopP.toDouble(),
            topK = AppearancePrefs.chatTopK,
            maxOutputTokens = AppearancePrefs.chatMaxTokens,
            maxContextTokens = AppearancePrefs.chatContextTokens,
            enableThinking = AppearancePrefs.chatThinking,
            allowVision = model.role == ModelRole.VLM,
            imageUri = image,
        )

        AppPlatform.current.runLlmChat(
            modelId = model.id,
            prompt = question,
            options = options,
            onStatus = { phase ->
                state.phase = phase
                if (!phase.contains("加载")) state.loading = false
            },
            onProgress = { partial ->
                state.loading = false
                reply.text = partial
            },
            listener = { result ->
                state.running = false
                state.loading = false
                state.phase = null
                val error = result.error
                if (error != null) {
                    reply.text = if (result.text.isBlank()) "⚠ $error" else result.text
                    reply.meta = error
                    AppPlatform.current.toast(error)
                } else if (result.text.isBlank() && result.cancelled) {
                    reply.text = "（已停止，没有输出）"
                } else {
                    reply.text = result.text
                    reply.meta = buildString {
                        append(model.displayName)
                        if (result.backend.isNotBlank()) append(" · ").append(result.backend)
                        if (result.loadMs > 0) {
                            append(" · 加载 ").append("%.1f".format(result.loadMs / 1000.0)).append(" s")
                        }
                        if (result.firstTokenMs > 0) {
                            append(" · 首字 ").append("%.1f".format(result.firstTokenMs / 1000.0)).append(" s")
                        }
                        append(" · ").append("%.1f".format(result.totalMs / 1000.0)).append(" s")
                        append(" · ").append(result.text.length).append(" 字")
                        if (result.cancelled) append(" · 已停止")
                    }
                }
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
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
                text = "对话",
                color = p.textPrimary,
                fontSize = GlassTokens.Font.pageTitle,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.weight(1f))
            ChatModelChip(
                text = spec?.displayName ?: "没有可用模型",
                active = spec != null,
                roleLabel = when (spec?.role) {
                    ModelRole.VLM -> "视觉"
                    ModelRole.LLM -> "文本"
                    else -> null
                },
                onClick = { showPicker = true },
            )
            Spacer(Modifier.size(GlassTokens.Space.s))
            PagerIconButton(enabled = true, onClick = { showParams = true })
            Spacer(Modifier.size(GlassTokens.Space.xs))
            Text(
                text = "新对话",
                color = if (state.messages.isEmpty() || state.busy) p.textTertiary else p.accent,
                fontSize = GlassTokens.Font.caption,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(GlassTokens.Radius.chip))
                    .clickable(
                        enabled = state.messages.isNotEmpty() && !state.busy,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        // Dropping the history also drops the platform conversation; the
                        // loaded engine stays warm (0 reload on the next message).
                        AppPlatform.current.resetLlmChat()
                        state.newChat()
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }

        Spacer(Modifier.height(GlassTokens.Space.m))

        GlassSurface(
            backdrop = LocalPageBackdrop.current ?: backdrop,
            engine = null,
            kind = SurfaceKind.ELEVATED,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            corner = GlassTokens.Radius.panel,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(GlassTokens.Space.card),
            ) {
                ChatTranscript(
                    messages = state.messages,
                    streaming = state.running,
                    modifier = Modifier.weight(1f),
                ) {
                    EmptyChat(
                        vision = vision,
                        hasModel = spec != null,
                    )
                }
                Spacer(Modifier.size(GlassTokens.Space.xs))
                Text(
                    text = state.phase ?: " ",
                    color = p.textTertiary,
                    fontSize = GlassTokens.Font.micro,
                    maxLines = 1,
                )
                Spacer(Modifier.size(GlassTokens.Space.xs))
                ChatComposer(
                    value = state.input,
                    enabled = !state.busy && spec != null,
                    running = state.running,
                    onValueChange = { state.input = it },
                    onSend = send,
                    onStop = {
                        AppPlatform.current.stopLlmChat()
                        state.phase = "正在停止…"
                    },
                    placeholder = if (spec == null) "先到「AI 模型」下载或导入模型" else "输入消息…",
                    leading = if (vision) {
                        {
                            ImageAttachButton(
                                attached = state.imageUri != null,
                                onPick = { imagePicker.launch("image/*") },
                                onClear = { state.imageUri = null },
                            )
                        }
                    } else {
                        null
                    },
                )
                // 1.3.96: the two trailing actions (导入至思维导图 / 复制回复) were removed —
                // the chat page is pure conversation now. The AI 页 keeps 导入至思维导图.
            }
        }
    }

    if (showPicker) {
        ChatModelPicker(
            models = ready,
            selectedId = spec?.id,
            backdrop = backdrop,
            onSelect = { picked ->
                if (picked.id != spec?.id) {
                    // A different model has its own history: drop both, so the visible
                    // bubbles never disagree with what the model actually remembers.
                    AppearancePrefs.selectChatModel(picked.id)
                    AppPlatform.current.resetLlmChat()
                    state.newChat()
                }
                showPicker = false
            },
            onDismiss = { showPicker = false },
        )
    }
    if (showParams) {
        ChatParamsDialog(backdrop = backdrop, onDismiss = { showParams = false })
    }
}

@Composable
private fun EmptyChat(vision: Boolean, hasModel: Boolean) {
    val p = LocalChePalette.current
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = if (hasModel) "自由对话" else "还没有可用的模型",
            color = p.textPrimary,
            fontSize = GlassTokens.Font.body,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.size(GlassTokens.Space.xs))
        Text(
            text = if (hasModel) {
                "没有系统提示词，模型的回答不受预设限制；参数可在右上角调整。" +
                    if (vision) "当前是视觉模型，可以附图。" else ""
            } else {
                "到「AI 模型」页下载或导入一个 .litertlm 模型后再回来。"
            },
            color = p.textTertiary,
            fontSize = GlassTokens.Font.micro,
            textAlign = TextAlign.Center,
        )
    }
}

/** Top-right chip: which model is talking. Tap = pick another one. */
@Composable
private fun ChatModelChip(
    text: String,
    active: Boolean,
    roleLabel: String?,
    onClick: () -> Unit,
) {
    val p = LocalChePalette.current
    val bd = LocalPageBackdrop.current
    val content: @Composable () -> Unit = {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (active) p.accent else p.textTertiary),
            )
            Spacer(Modifier.size(6.dp))
            if (roleLabel != null) {
                Text(
                    text = roleLabel,
                    color = p.textTertiary,
                    fontSize = GlassTokens.Font.micro,
                )
                Spacer(Modifier.size(4.dp))
            }
            Text(
                text = text,
                color = if (active) p.textPrimary else p.textSecondary,
                fontSize = GlassTokens.Font.caption,
            )
            Spacer(Modifier.size(2.dp))
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = "切换模型",
                tint = p.textTertiary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
    val clickModifier = Modifier.clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onClick = onClick,
    )
    if (bd != null) {
        GlassSurface(
            backdrop = bd,
            modifier = Modifier
                .height(36.dp)
                .then(clickModifier),
            corner = GlassTokens.Radius.capsule,
            kind = SurfaceKind.ELEVATED,
        ) { content() }
    } else {
        Box(
            modifier = Modifier
                .height(36.dp)
                .clip(RoundedCornerShape(GlassTokens.Radius.capsule))
                .background(p.glassFill)
                .then(clickModifier),
        ) { content() }
    }
}

@Composable
private fun PagerIconButton(enabled: Boolean, onClick: () -> Unit) {
    val p = LocalChePalette.current
    val bd = LocalPageBackdrop.current
    val content: @Composable () -> Unit = {
        Icon(
            imageVector = Icons.Rounded.Tune,
            contentDescription = "模型参数",
            tint = if (enabled) p.textPrimary else p.textTertiary,
            modifier = Modifier.size(GlassTokens.Size.iconSm),
        )
    }
    val clickModifier = Modifier.clickable(
        enabled = enabled,
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onClick = onClick,
    )
    if (bd != null) {
        GlassSurface(
            backdrop = bd,
            modifier = Modifier
                .size(36.dp)
                .then(clickModifier),
            corner = 18.dp,
            kind = SurfaceKind.ELEVATED,
        ) { content() }
    } else {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(p.glassFill)
                .then(clickModifier),
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}

@Composable
private fun ImageAttachButton(
    attached: Boolean,
    onPick: () -> Unit,
    onClear: () -> Unit,
) {
    val p = LocalChePalette.current
    Row(
        modifier = Modifier
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(GlassTokens.Radius.capsule))
            .background(if (attached) p.accent.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onPick,
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Image,
            contentDescription = "附加图片",
            tint = if (attached) p.accent else p.textSecondary,
            modifier = Modifier.size(GlassTokens.Size.iconSm),
        )
        if (attached) {
            Spacer(Modifier.size(4.dp))
            Text(text = "已附图片", color = p.accent, fontSize = GlassTokens.Font.micro)
            Spacer(Modifier.size(2.dp))
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "移除图片",
                tint = p.accent,
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClear,
                    ),
            )
        }
    }
}

/**
 * All ready models, LLM and VLM together. A model that cannot run here is still
 * listed with the reason — hiding it makes "why can't I pick the one I downloaded"
 * a mystery.
 */
@Composable
private fun ChatModelPicker(
    models: List<ModelSpec>,
    selectedId: String?,
    backdrop: GlassBackdrop,
    onSelect: (ModelSpec) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalChePalette.current
    GlassDialog(onDismiss = onDismiss, backdrop = backdrop) {
        Text(
            text = "选择模型",
            color = p.textPrimary,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "文本模型和视觉模型都能聊；切换模型会开始一段新对话。",
            color = p.textTertiary,
            fontSize = GlassTokens.Font.caption,
        )
        Spacer(Modifier.height(GlassTokens.Space.xs))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            models.forEach { spec ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(GlassTokens.Radius.chip))
                        .clickable { onSelect(spec) }
                        .padding(horizontal = GlassTokens.Space.s, vertical = GlassTokens.Space.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = spec.displayName,
                            color = p.textPrimary,
                            fontSize = GlassTokens.Font.body,
                        )
                        Text(
                            text = "${if (spec.role == ModelRole.VLM) "视觉" else "文本"} · " +
                                "${spec.license} · 已就绪",
                            color = p.textTertiary,
                            fontSize = GlassTokens.Font.micro,
                        )
                    }
                    if (spec.id == selectedId) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "当前",
                            tint = p.accent,
                            modifier = Modifier.size(GlassTokens.Size.iconSm),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(GlassTokens.Space.xs))
        Text(
            text = "取消",
            color = p.textSecondary,
            fontSize = GlassTokens.Font.body,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .clip(RoundedCornerShape(GlassTokens.Radius.capsule))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .padding(horizontal = GlassTokens.Space.l, vertical = GlassTokens.Space.s),
        )
    }
}

/** The generation knobs, persisted in [AppearancePrefs] and applied from next message. */
@Composable
private fun ChatParamsDialog(backdrop: GlassBackdrop, onDismiss: () -> Unit) {
    val p = LocalChePalette.current
    GlassDialog(onDismiss = onDismiss, backdrop = backdrop) {
        Text(
            text = "模型参数",
            color = p.textPrimary,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "下一条消息生效。上下文 / 思考模式变化会重新建会话（历史清空）；温度等只影响采样。",
            color = p.textTertiary,
            fontSize = GlassTokens.Font.micro,
        )
        Spacer(Modifier.height(GlassTokens.Space.s))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("思考模式", color = p.textPrimary, fontSize = GlassTokens.Font.body)
                    Text(
                        "Qwen3 的 think 块；打开会明显变慢",
                        color = p.textTertiary,
                        fontSize = GlassTokens.Font.micro,
                    )
                }
                Switch(
                    checked = AppearancePrefs.chatThinking,
                    onCheckedChange = { AppearancePrefs.applyChatThinking(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = p.accent,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = p.textTertiary.copy(alpha = 0.4f),
                    ),
                )
            }

            Spacer(Modifier.height(GlassTokens.Space.s))
            Text("系统提示词", color = p.textPrimary, fontSize = GlassTokens.Font.body)
            Text(
                "留空 = 不给模型任何预设，完全自由发挥",
                color = p.textTertiary,
                fontSize = GlassTokens.Font.micro,
            )
            Spacer(Modifier.height(GlassTokens.Space.xs))
            var prompt by remember { mutableStateOf(AppearancePrefs.chatSystemPrompt) }
            BasicTextField(
                value = prompt,
                onValueChange = {
                    prompt = it
                    AppearancePrefs.applyChatSystemPrompt(it)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .clip(RoundedCornerShape(GlassTokens.Radius.chip))
                    // On a white dialog card a white field is invisible; a faint ink
                    // tint + hairline is the same recipe as the chat bubbles.
                    .background(p.textPrimary.copy(alpha = 0.04f))
                    .border(
                        GlassTokens.StrokeWidth,
                        p.glassBorder,
                        RoundedCornerShape(GlassTokens.Radius.chip),
                    )
                    .padding(10.dp),
                textStyle = TextStyle(
                    color = p.textPrimary,
                    fontSize = GlassTokens.Font.caption,
                    lineHeight = GlassTokens.Font.caption * 1.4f,
                ),
                cursorBrush = SolidColor(p.accent),
                maxLines = 6,
                decorationBox = { inner ->
                    Box {
                        if (prompt.isEmpty()) {
                            Text(
                                text = "例如：你是一个直言不讳的助手…",
                                color = p.textTertiary,
                                fontSize = GlassTokens.Font.caption,
                            )
                        }
                        inner()
                    }
                },
            )

            Spacer(Modifier.height(GlassTokens.Space.s))
            Text(
                text = "采样与输出",
                color = p.textSecondary,
                fontSize = GlassTokens.Font.micro,
                letterSpacing = 0.5.sp,
            )
            ParamSlider(
                label = "温度",
                valueLabel = "%.2f".format(AppearancePrefs.chatTemperature),
                value = AppearancePrefs.chatTemperature,
                range = 0f..2f,
                onValueChange = { AppearancePrefs.applyChatTemperature(it) },
            )
            ParamSlider(
                label = "Top-p",
                valueLabel = "%.2f".format(AppearancePrefs.chatTopP),
                value = AppearancePrefs.chatTopP,
                range = 0.01f..1f,
                onValueChange = { AppearancePrefs.applyChatTopP(it) },
            )
            ParamSlider(
                label = "Top-k",
                valueLabel = "${AppearancePrefs.chatTopK}",
                value = AppearancePrefs.chatTopK.toFloat(),
                range = 1f..200f,
                steps = 39,
                onValueChange = { AppearancePrefs.applyChatTopK(it.toInt()) },
            )
            ParamSlider(
                label = "最大输出",
                valueLabel = "${AppearancePrefs.chatMaxTokens} tokens",
                value = AppearancePrefs.chatMaxTokens.toFloat(),
                range = 64f..4096f,
                steps = 62,
                onValueChange = { AppearancePrefs.applyChatMaxTokens(it.toInt()) },
            )
            ParamSlider(
                label = "上下文",
                valueLabel = "${AppearancePrefs.chatContextTokens} tokens",
                value = AppearancePrefs.chatContextTokens.toFloat(),
                range = 1024f..8192f,
                steps = 6,
                onValueChange = { AppearancePrefs.applyChatContextTokens(it.toInt()) },
            )
        }
        Spacer(Modifier.height(GlassTokens.Space.s))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(GlassTokens.Radius.chip))
                .background(p.accent.copy(alpha = 0.12f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "完成",
                color = p.accent,
                fontSize = GlassTokens.Font.body,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun ParamSlider(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChange: (Float) -> Unit,
) {
    val p = LocalChePalette.current
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = label, color = p.textPrimary, fontSize = GlassTokens.Font.caption)
            Spacer(Modifier.weight(1f))
            Text(text = valueLabel, color = p.accent, fontSize = GlassTokens.Font.caption)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = p.accent,
                activeTrackColor = p.accent,
                inactiveTrackColor = p.selectedPill,
            ),
        )
    }
}
