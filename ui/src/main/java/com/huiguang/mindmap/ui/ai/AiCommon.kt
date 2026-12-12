package com.huiguang.mindmap.ui.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.ai.ModelCatalog
import com.huiguang.mindmap.ai.ModelRole
import com.huiguang.mindmap.ai.ModelSpec
import com.huiguang.mindmap.ui.components.GlassDialog
import com.huiguang.mindmap.ui.components.dialogBodyMaxHeight
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.glass.GlassSurface
import com.huiguang.mindmap.ui.glass.LocalPageBackdrop
import com.huiguang.mindmap.ui.glass.SurfaceKind
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalChePalette
import com.huiguang.mindmap.util.AppPlatform
import com.huiguang.mindmap.util.formatBytes

@Composable
internal fun ActionButton(
    label: String,
    enabled: Boolean,
    filled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val p = LocalChePalette.current
    val bd = LocalPageBackdrop.current
    // A disabled filled button must read as disabled too: keeping the accent in full
    // made "导入至思维导图" look tappable with an empty window.
    val textColor = when {
        filled && enabled -> Color.White
        filled -> Color.White.copy(alpha = 0.70f)
        enabled -> p.textPrimary
        else -> p.textTertiary
    }
    val labelComposable: @Composable () -> Unit = {
        Text(
            text = label,
            color = textColor,
            fontSize = GlassTokens.Font.caption,
            textAlign = TextAlign.Center,
        )
    }
    // 1.3.30: on 360dp phones "导入至思维导图" wraps to two lines; a fixed 44dp pill
    // clipped the second line. Keep 44dp as a minimum and let it grow.
    val minH = Modifier.heightIn(min = 44.dp)
    when {
        filled -> Box(
            modifier = modifier
                .then(minH)
                .clip(RoundedCornerShape(GlassTokens.Radius.capsule))
                .background(if (enabled) p.accent else p.accent.copy(alpha = 0.30f))
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) { labelComposable() }

        // 1.3.86: non-filled actions now have a real frame (material border), so
        // 「转 Markdown」 no longer reads as bare text on the background.
        bd != null -> GlassSurface(
            backdrop = bd,
            modifier = modifier.then(minH).clickable(enabled = enabled, onClick = onClick),
            corner = GlassTokens.Radius.capsule,
            kind = SurfaceKind.ELEVATED,
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) { labelComposable() }
        }

        else -> Box(
            modifier = modifier
                .then(minH)
                .clip(RoundedCornerShape(GlassTokens.Radius.capsule))
                .background(p.cardSurface)
                .border(
                    GlassTokens.StrokeWidth,
                    p.textPrimary.copy(alpha = 0.18f),
                    RoundedCornerShape(GlassTokens.Radius.capsule),
                )
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) { labelComposable() }
    }
}

/** Top-right status: which OCR model would run. Tap = pick another one. */
@Composable
internal fun StatusChip(text: String, active: Boolean, onClick: () -> Unit) {
    val p = LocalChePalette.current
    val bd = LocalPageBackdrop.current
    val chip: @Composable () -> Unit = {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (active) p.accent else p.textTertiary),
            )
            Spacer(Modifier.size(8.dp))
            Text(
                text = text,
                color = if (active) p.textPrimary else p.textSecondary,
                fontSize = GlassTokens.Font.caption,
            )
            Spacer(Modifier.size(4.dp))
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = "切换模型",
                tint = p.textTertiary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
    if (bd != null) {
        GlassSurface(
            backdrop = bd,
            modifier = Modifier
                .height(36.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                ),
            corner = GlassTokens.Radius.capsule,
            kind = SurfaceKind.ELEVATED,
        ) { chip() }
    } else {
        Box(
            modifier = Modifier
                .height(36.dp)
                .clip(RoundedCornerShape(GlassTokens.Radius.capsule))
                .background(p.glassFill)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                ),
        ) { chip() }
    }
}

/** The page switcher: OCR (文字识别) / VLM (视觉理解) / LLM (文本整理). */
@Composable
internal fun ModeSwitch(mode: AiMode, onSelect: (AiMode) -> Unit) {
    val p = LocalChePalette.current
    val bd = LocalPageBackdrop.current
    val tabs: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ModeTab("文字识别", mode == AiMode.OCR, Modifier.weight(1f)) { onSelect(AiMode.OCR) }
            ModeTab("文本整理", mode == AiMode.LLM, Modifier.weight(1f)) { onSelect(AiMode.LLM) }
            ModeTab("视觉理解", mode == AiMode.VISION, Modifier.weight(1f)) { onSelect(AiMode.VISION) }
        }
    }
    if (bd != null) {
        GlassSurface(
            backdrop = bd,
            modifier = Modifier.fillMaxWidth(),
            corner = GlassTokens.Radius.capsule,
            kind = SurfaceKind.ELEVATED,
        ) { tabs() }
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(GlassTokens.Radius.capsule))
                .background(p.glassFill),
        ) { tabs() }
    }
}

@Composable
private fun ModeTab(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val p = LocalChePalette.current
    Box(
        modifier = modifier
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(GlassTokens.Radius.capsule))
            .background(if (selected) p.accent.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) p.accent else p.textSecondary,
            fontSize = GlassTokens.Font.caption,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

/** Right column: the generation window, an editor that is always ready for input. */
@Composable
internal fun GenerationWindow(
    modifier: Modifier = Modifier,
    backdrop: GlassBackdrop,
    text: String,
    meta: String?,
    /**
     * 1.3.15: the window is an **editor** —— a PDF import lands here and the user
     * fixes wording / heading levels before converting. Clearing is one tap.
     * P1.51: it is an editor even when empty (placeholder instead of the old
     * upload placeholder), so typing never needs a dialog.
     */
    onTextChange: (String) -> Unit,
    onClear: () -> Unit,
    onToMarkdown: () -> Unit,
    onImport: () -> Unit,
) {
    val p = LocalChePalette.current
    val hasText = text.isNotEmpty()
    // 1.3.86: the text window follows the material tier (page-level mesh source).
    GlassSurface(
        backdrop = LocalPageBackdrop.current ?: backdrop,
        engine = null,
        kind = SurfaceKind.ELEVATED,
        modifier = modifier.fillMaxWidth(),
        corner = GlassTokens.Radius.panel,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(GlassTokens.Space.card),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = meta ?: "",
                    color = p.textTertiary,
                    fontSize = GlassTokens.Font.micro,
                    modifier = Modifier.weight(1f),
                )
                if (hasText) {
                    Text(
                        text = "清空",
                        color = p.accent,
                        fontSize = GlassTokens.Font.micro,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(GlassTokens.Radius.chip))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onClear,
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            Spacer(Modifier.height(GlassTokens.Space.xs))
            BasicTextField(
                value = text,
                onValueChange = onTextChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                textStyle = TextStyle(
                    color = p.textPrimary,
                    fontSize = GlassTokens.Font.body,
                    lineHeight = GlassTokens.Font.body * 1.5f,
                ),
                cursorBrush = SolidColor(p.accent),
                decorationBox = { innerTextField ->
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (!hasText) {
                            Text(
                                text = "在这里输入或粘贴文字…",
                                color = p.textTertiary,
                                fontSize = GlassTokens.Font.body,
                                lineHeight = GlassTokens.Font.body * 1.5f,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            Spacer(Modifier.height(GlassTokens.Space.s))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ActionButton("转 Markdown", hasText, false, Modifier.weight(1f), onToMarkdown)
                ActionButton("导入至思维导图", hasText, true, Modifier.weight(1f), onImport)
            }
        }
    }
}

@Composable
internal fun EntryButton(
    icon: ImageVector,
    label: String,
    backdrop: GlassBackdrop,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color,
    compact: Boolean = false,
) {
    GlassSurface(
        backdrop = LocalPageBackdrop.current ?: backdrop,
        engine = null,
        kind = SurfaceKind.ELEVATED,
        // 1.3.30: a fixed 52dp pill clipped the two-line compact labels ("图片识别"
        // 1.3.30: fixed 52dp pill clipped the two-line compact labels; grow with the label.
        modifier = modifier.heightIn(min = 52.dp),
        corner = GlassTokens.Radius.capsule,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(GlassTokens.Radius.capsule))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                )
                .padding(vertical = 10.dp, horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(GlassTokens.Size.iconSm),
            )
            Spacer(Modifier.size(6.dp))
            Text(
                text = label,
                color = tint,
                fontSize = if (compact) GlassTokens.Font.micro else GlassTokens.Font.caption,
                maxLines = if (compact) 2 else 1,
                textAlign = TextAlign.Center,
                lineHeight = if (compact) GlassTokens.Font.micro * 1.15f else GlassTokens.Font.caption,
            )
        }
    }
}

/**
 * P1.51: one role's models, nothing else. A row that cannot actually run here is
 * listed but disabled with the reason; hiding it would make "why cannot I pick the
 * OCR model I downloaded" a mystery.
 */
@Composable
internal fun ModelPickerDialog(
    role: ModelRole,
    readyIds: Set<String>,
    selectedId: String?,
    backdrop: GlassBackdrop,
    onSelect: (ModelSpec) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalChePalette.current
    val models = ModelCatalog.builtIn.filter { it.role == role }
    GlassDialog(onDismiss = onDismiss, backdrop = backdrop) {
        Text(
            text = when (role) {
                ModelRole.OCR -> "OCR 模型"
                ModelRole.VLM -> "视觉模型"
                ModelRole.LLM -> "文本模型"
            },
            color = p.textPrimary,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = when (role) {
                ModelRole.OCR -> "只列出文字识别模型；切换后图片/PDF 识别立即用新模型。"
                ModelRole.VLM -> "只列出 LiteRT 视觉模型；切换后「视觉模型处理」立即用新模型。"
                ModelRole.LLM -> "只列出 LiteRT 文本模型；切换模型会开始一段新对话。"
            },
            color = p.textTertiary,
            fontSize = GlassTokens.Font.caption,
        )
        Spacer(Modifier.height(GlassTokens.Space.xs))
        // 1.3.112: the LLM role lists six models; on a short window the old card grew
        // past the viewport. The list scrolls inside the ceiling, 取消 stays pinned.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = dialogBodyMaxHeight(reserve = 170.dp))
                .verticalScroll(rememberScrollState()),
        ) {
            models.forEach { spec ->
                val ready = spec.id in readyIds
                val supported = when (role) {
                    ModelRole.OCR -> runsOcrPipeline(spec)
                    ModelRole.VLM -> runsVlmPipeline(spec)
                    ModelRole.LLM -> runsLlmPipeline(spec)
                }
                val enabled = ready && supported
                val status = when {
                    !supported -> "本版识别管线未接这个模型"
                    !ready -> "未就绪"
                    else -> "${formatBytes(spec.totalBytes)} · 已就绪"
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(GlassTokens.Radius.chip))
                        .clickable {
                            if (enabled) {
                                onSelect(spec)
                            } else {
                                AppPlatform.current.toast(status)
                            }
                        }
                        .padding(horizontal = GlassTokens.Space.s, vertical = GlassTokens.Space.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = spec.displayName,
                            color = if (enabled) p.textPrimary else p.textSecondary,
                            fontSize = GlassTokens.Font.body,
                        )
                        Text(text = status, color = p.textTertiary, fontSize = GlassTokens.Font.micro)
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
