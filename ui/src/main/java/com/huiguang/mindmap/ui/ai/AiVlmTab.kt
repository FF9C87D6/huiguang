package com.huiguang.mindmap.ui.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalChePalette

/**
 * 视觉理解 (VLM) tab: the local vision model reads a picked image / PDF and streams
 * Markdown into the window. Both entries share the same "理解中…" busy label while the
 * model is running.
 */
@Composable
internal fun AiVlmTab(
    backdrop: GlassBackdrop,
    vlmRunning: Boolean,
    /** A1: a runnable vision model is installed (enables the vision entry). */
    visionReady: Boolean,
    /** Any recognition in flight — locks every entry button. */
    recognitionBusy: Boolean,
    /** Narrow windows: the two entries still share one row. */
    compact: Boolean,
    onVisionImage: () -> Unit,
    onVisionPdf: () -> Unit,
) {
    val p = LocalChePalette.current
    val tint = if (visionReady && !recognitionBusy) p.accent else p.textTertiary

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EntryButton(
            icon = Icons.Rounded.Visibility,
            label = if (vlmRunning) "理解中…" else "图片理解",
            backdrop = backdrop,
            onClick = { if (!recognitionBusy) onVisionImage() },
            modifier = Modifier.weight(1f),
            tint = tint,
            compact = compact,
        )
        EntryButton(
            icon = Icons.Rounded.PictureAsPdf,
            label = if (vlmRunning) "理解中…" else "PDF 理解",
            backdrop = backdrop,
            onClick = { if (!recognitionBusy) onVisionPdf() },
            modifier = Modifier.weight(1f),
            tint = tint,
            compact = compact,
        )
    }
}
