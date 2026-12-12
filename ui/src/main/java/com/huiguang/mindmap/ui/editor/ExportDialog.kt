package com.huiguang.mindmap.ui.editor

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.ui.components.GlassDialog
import com.huiguang.mindmap.ui.components.dialogBodyMaxHeight
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalChePalette
import com.huiguang.mindmap.util.DocSourceCodec

/** P5-4 export formats. [extension] and [mimeType] are used for saving and sharing. */
enum class ExportFormat(val extension: String, val mimeType: String) {
    MARKDOWN("md", "text/markdown"),
    /** A2: universal outline format — XMind / 幕布 / MindNode import this. */
    OPML("opml", "text/x-opml"),
    /** A2: native XMind file (zip with content.json). */
    XMIND("xmind", "application/octet-stream"),
    PNG("png", "image/png"),
    PDF("pdf", "application/pdf"),
    /**
     * A2: the document as data, re-importable by 绘光 only. A private extension so
     * a `.hgmind` in a folder is recognisably a mind map, not a random JSON file.
     *
     * 1.3.6: the MIME is 绘光's own type instead of `application/octet-stream`, so
     * shares declare what the file is and "用绘光打开" is offered for it. MediaStore
     * still normalises unknown types to octet-stream on disk, which is why the
     * manifest registers that one too (see [DocSourceCodec.MIME]).
     */
    SOURCE("hgmind", DocSourceCodec.MIME),
}

/**
 * D12: the small "working" card shown while an export renders / compresses off the
 * UI thread. Deliberately not dismissible — it is a progress note, not a dialog.
 */
@Composable
fun ExportBusyOverlay(label: String) {
    val p = LocalChePalette.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(GlassTokens.Radius.card))
                .background(p.cardSurface)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = p.accent,
                strokeWidth = 2.dp,
            )
            Text(
                text = label,
                color = p.textPrimary,
                fontSize = GlassTokens.Font.body,
            )
        }
    }
}

/** A2: how much blank space around the map, in dp. */
enum class ExportMargin(val dp: Float, val label: String) {
    TIGHT(12f, "紧凑"),
    NORMAL(36f, "标准"),
    WIDE(64f, "宽松"),
}

/** A2: PNG/PDF options. Text formats ignore them. */
data class ExportOptions(
    val includePaper: Boolean = true,
    val margin: ExportMargin = ExportMargin.NORMAL,
    /**
     * D1: stamp the bottom-right corner with the local-card nickname (the map title
     * when no nickname is set). Persisted by the dialog, so the next export opens
     * with the same choice.
     */
    val watermark: Boolean = true,
)

/**
 * One small sheet for the formats. Deliberately not a nested menu: exporting is
 * rare, and the rows fit without a second tap. The two PNG/PDF options sit right
 * above the format list, so "what you see" matches "what you pick".
 */
@Composable
fun ExportDialog(
    title: String,
    backdrop: GlassBackdrop,
    onDismiss: () -> Unit,
    onPick: (ExportFormat, ExportOptions) -> Unit,
) {
    val p = LocalChePalette.current
    var includePaper by remember { mutableStateOf(true) }
    var margin by remember { mutableStateOf(ExportMargin.NORMAL) }
    var watermark by remember { mutableStateOf(AppearancePrefs.exportWatermark) }
    GlassDialog(
        onDismiss = onDismiss,
        backdrop = backdrop,
        maxWidth = GlassTokens.Size.confirmMaxWidth,
    ) {
        Text(
            text = "导出「$title」",
            color = p.textPrimary,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "文件保存到 Download/绘光/，无需存储权限",
            color = p.textTertiary,
            fontSize = GlassTokens.Font.caption,
        )
        Spacer(Modifier.height(GlassTokens.Space.s))
        // PNG / PDF options.
        Text(
            text = "图片与 PDF 选项",
            color = p.textTertiary,
            fontSize = GlassTokens.Font.caption,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "画纸",
                color = p.textSecondary,
                fontSize = GlassTokens.Font.body,
                modifier = Modifier.weight(1f),
            )
            ChoiceChip("含画纸", selected = includePaper) { includePaper = true }
            ChoiceChip("纯白", selected = !includePaper) { includePaper = false }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "边距",
                color = p.textSecondary,
                fontSize = GlassTokens.Font.body,
                modifier = Modifier.weight(1f),
            )
            ExportMargin.entries.forEach { option ->
                ChoiceChip(option.label, selected = margin == option) { margin = option }
            }
        }
        // D1: full-page diagonal watermark (WPS 那种)，只出现在导出的 PNG/PDF 里。
        // The name is the local-card nickname; with no nickname the map's title is
        // used instead, so the switch never prints an empty line.
        val signature = AppearancePrefs.profileName.ifBlank { title }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "全屏水印",
                    color = p.textSecondary,
                    fontSize = GlassTokens.Font.body,
                )
                Text(
                    // 1.3.45: name + avatar go into the stamp; the size lives in
                    // 设置 → 数据 → 水印字号, shown here so the two never disagree.
                    text = "$signature · 头像 · ${AppearancePrefs.watermarkPercent}%",
                    color = p.textTertiary,
                    fontSize = GlassTokens.Font.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ChoiceChip("加水印", selected = watermark) {
                watermark = true
                AppearancePrefs.applyExportWatermark(true)
            }
            ChoiceChip("不加", selected = !watermark) {
                watermark = false
                AppearancePrefs.applyExportWatermark(false)
            }
        }
        Spacer(Modifier.height(GlassTokens.Space.xs))
        val options = ExportOptions(
            includePaper = includePaper,
            margin = margin,
            watermark = watermark,
        )
        // 1.3.112: six 56dp rows used to make this card ~580dp (86% of a floating
        // window). Rows are 46dp now and the list scrolls inside the ceiling, so the
        // PNG/PDF options above stay pinned while the formats become reachable.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = dialogBodyMaxHeight(reserve = 230.dp))
                .verticalScroll(rememberScrollState()),
        ) {
            ExportRow(
                icon = Icons.Rounded.Description,
                title = "Markdown",
                subtitle = "层级列表，可粘贴到 XMind / 幕布",
                onClick = { onPick(ExportFormat.MARKDOWN, options) },
            )
            ExportRow(
                icon = Icons.Rounded.AccountTree,
                title = "OPML 大纲",
                subtitle = "XMind / 幕布 / MindNode 都能导入",
                onClick = { onPick(ExportFormat.OPML, options) },
            )
            ExportRow(
                icon = Icons.Rounded.Share,
                title = "XMind 文件",
                subtitle = "直接用 XMind 打开（.xmind）",
                onClick = { onPick(ExportFormat.XMIND, options) },
            )
            ExportRow(
                icon = Icons.Rounded.Image,
                title = "PNG 图片",
                subtitle = "最长边 3200px",
                onClick = { onPick(ExportFormat.PNG, options) },
            )
            ExportRow(
                icon = Icons.Rounded.PictureAsPdf,
                title = "PDF 文档",
                subtitle = "A4 横向，整张图缩到一页",
                onClick = { onPick(ExportFormat.PDF, options) },
            )
            ExportRow(
                icon = Icons.Rounded.DataObject,
                title = "源文件 .hgmind",
                subtitle = "绘光私有格式，可重新导入",
                onClick = { onPick(ExportFormat.SOURCE, options) },
            )
        }
    }
}

/** Small pill used by the option rows. */
@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val p = LocalChePalette.current
    Box(
        modifier = Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(if (selected) p.accent.copy(alpha = 0.14f) else p.selectedPill)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) p.accent else p.textSecondary,
            fontSize = GlassTokens.Font.caption,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        )
    }
}

/**
 * P9-4: after a successful export. A toast cannot carry an action, so the share
 * entry lives here: one tap opens the system share sheet for the file just written.
 */
@Composable
fun ExportResultDialog(
    fileName: String,
    path: String,
    backdrop: GlassBackdrop,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalChePalette.current
    GlassDialog(
        onDismiss = onDismiss,
        backdrop = backdrop,
        maxWidth = GlassTokens.Size.confirmMaxWidth,
    ) {
        Text(
            text = "导出成功",
            color = p.textPrimary,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = fileName,
            color = p.textPrimary,
            fontSize = GlassTokens.Font.body,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = path,
            color = p.textTertiary,
            fontSize = GlassTokens.Font.caption,
        )
        Spacer(Modifier.height(GlassTokens.Space.s))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
        ) {
            DialogAction(
                text = "完成",
                color = p.textSecondary,
                fill = p.selectedPill,
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
            DialogAction(
                text = "分享",
                color = p.accent,
                fill = p.accent.copy(alpha = 0.12f),
                onClick = onShare,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ExportRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val p = LocalChePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = GlassTokens.Space.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = p.accent,
            modifier = Modifier.size(GlassTokens.Size.iconMd),
        )
        Spacer(Modifier.width(GlassTokens.Space.m))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = p.textPrimary,
                fontSize = GlassTokens.Font.body,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                color = p.textTertiary,
                fontSize = GlassTokens.Font.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
