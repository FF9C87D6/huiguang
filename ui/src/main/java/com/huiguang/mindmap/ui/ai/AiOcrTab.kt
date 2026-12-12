package com.huiguang.mindmap.ui.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.TextSnippet
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalChePalette

/**
 * 文字识别 (OCR) tab: MD / Word / 图片 / PDF four entries (2×2 on narrow, one row on
 * wide). Any recognition in flight locks every entry button, so two heavy on-device
 * jobs never run at once.
 */
@Composable
internal fun AiOcrTab(
    backdrop: GlassBackdrop,
    imageRunning: Boolean,
    pdfRunning: Boolean,
    pdfDone: Int,
    pdfTotal: Int,
    recognitionBusy: Boolean,
    /** Narrow windows: four entries need a 2×2 grid instead of one row. */
    compact: Boolean,
    onMd: () -> Unit,
    onWord: () -> Unit,
    onImage: () -> Unit,
    onPdf: () -> Unit,
) {
    val p = LocalChePalette.current
    val idleTint = p.textPrimary
    val busyTint = p.textTertiary
    val textTint = if (recognitionBusy) busyTint else idleTint
    val imageTint = if (recognitionBusy) busyTint else p.accent
    val imageLabel = if (imageRunning) "识别中…" else "图片识别"
    val pdfLabel = when {
        pdfRunning && pdfTotal > 0 -> "识别 ${pdfDone}/${pdfTotal} 页…"
        pdfRunning -> "读取中…"
        else -> "PDF 识别"
    }

    if (compact) {
        Column(verticalArrangement = Arrangement.spacedBy(GlassTokens.Space.s)) {
            Row(horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s)) {
                EntryButton(Icons.Rounded.TextSnippet, "MD 识别", backdrop, { if (!recognitionBusy) onMd() }, Modifier.weight(1f), textTint, compact)
                EntryButton(Icons.Rounded.Description, "Word 识别", backdrop, { if (!recognitionBusy) onWord() }, Modifier.weight(1f), textTint, compact)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s)) {
                EntryButton(Icons.Rounded.Photo, imageLabel, backdrop, { if (!recognitionBusy) onImage() }, Modifier.weight(1f), imageTint, compact)
                EntryButton(Icons.Rounded.PictureAsPdf, pdfLabel, backdrop, { if (!recognitionBusy) onPdf() }, Modifier.weight(1f), textTint, compact)
            }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EntryButton(Icons.Rounded.TextSnippet, "MD 识别", backdrop, { if (!recognitionBusy) onMd() }, Modifier.weight(1f), textTint, compact)
            EntryButton(Icons.Rounded.Description, "Word 识别", backdrop, { if (!recognitionBusy) onWord() }, Modifier.weight(1f), textTint, compact)
            EntryButton(Icons.Rounded.Photo, imageLabel, backdrop, { if (!recognitionBusy) onImage() }, Modifier.weight(1f), imageTint, compact)
            EntryButton(Icons.Rounded.PictureAsPdf, pdfLabel, backdrop, { if (!recognitionBusy) onPdf() }, Modifier.weight(1f), textTint, compact)
        }
    }
}
