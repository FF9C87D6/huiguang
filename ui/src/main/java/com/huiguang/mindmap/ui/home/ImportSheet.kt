package com.huiguang.mindmap.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TextSnippet
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.ui.ai.AiEntry
import com.huiguang.mindmap.ui.components.GlassDialog
import com.huiguang.mindmap.ui.components.dialogBodyMaxHeight
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalChePalette

/**
 * 1.3.111: the home 「导入」 sheet — **eight** entries in two groups.
 *
 * The split is about *who does the work*:
 *
 * - **转 AI 辅助 (5)**: Markdown / Word / 图片 / PDF / 粘贴文本. Nothing is parsed here.
 *   The tile hands an [AiEntry] to the shell, which opens the AI workspace on the
 *   matching page and fires that page's own entry once. 图片 and PDF are 文字识别 (the
 *   OCR model reads the pixels); Markdown, Word and 粘贴文本 are 文本整理 (a local text
 *   model tidies the text into Markdown, which then becomes the map).
 * - **导入文件 (3)**: OPML / XMind / .hgmind. These are real files with real
 *   structure, so they are parsed directly (`OpmlReader` / `XmindReader` /
 *   `DocSourceCodec`) and open as a document — no model involved.
 *
 * 1.3.112: switched from eight full-width rows to a **two-column tile grid**. The row
 * list needed ~570dp and, in a floating window, the dialog filled 86% of it and cut
 * the last row in half. Tiles are 48dp and the mapping ("which tab does this open")
 * moved to one caption line, so the whole sheet is ~410dp — comfortably under
 * [GlassDialog]'s 88% ceiling in every window size.
 */
@Composable
fun ImportSheet(
    backdrop: GlassBackdrop,
    onDismiss: () -> Unit,
    onAi: (AiEntry) -> Unit,
    onPickOpml: () -> Unit,
    onPickXmind: () -> Unit,
    onPickHgmind: () -> Unit,
) {
    val p = LocalChePalette.current
    GlassDialog(onDismiss = onDismiss, backdrop = backdrop) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "导入",
                color = p.textPrimary,
                fontSize = GlassTokens.Font.pageTitle,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(p.selectedPill)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "关闭",
                    tint = p.textSecondary,
                    modifier = Modifier.size(GlassTokens.Size.iconSm),
                )
            }
        }
        Text(
            text = "图片 · PDF 走文字识别，其余走文本整理",
            color = p.textTertiary,
            fontSize = GlassTokens.Font.caption,
        )
        Spacer(Modifier.height(GlassTokens.Space.xs))
        // The grid still gets a scroll cap: a tiny floating window must not clip the
        // last tile, and this keeps the scroll strictly inside the body.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = dialogBodyMaxHeight(reserve = 130.dp))
                .verticalScroll(rememberScrollState()),
        ) {
            GroupLabel("转 AI 辅助")
            TileRow {
                Tile(Icons.AutoMirrored.Rounded.TextSnippet, "Markdown", Modifier.weight(1f)) {
                    onAi(AiEntry.MD)
                }
                Tile(Icons.Rounded.Description, "Word 文档", Modifier.weight(1f)) {
                    onAi(AiEntry.WORD)
                }
            }
            TileRow {
                Tile(Icons.Rounded.Photo, "图片", Modifier.weight(1f)) { onAi(AiEntry.IMAGE) }
                Tile(Icons.Rounded.PictureAsPdf, "PDF", Modifier.weight(1f)) { onAi(AiEntry.PDF) }
            }
            TileRow {
                Tile(Icons.Rounded.ContentPaste, "粘贴文本", Modifier.fillMaxWidth()) {
                    onAi(AiEntry.PASTE)
                }
            }
            Spacer(Modifier.height(GlassTokens.Space.xs))
            GroupLabel("导入文件")
            TileRow {
                Tile(Icons.Rounded.AccountTree, "OPML", Modifier.weight(1f), onPickOpml)
                Tile(Icons.Rounded.Hub, "XMind", Modifier.weight(1f), onPickXmind)
            }
            TileRow {
                Tile(Icons.Rounded.FileOpen, ".hgmind", Modifier.fillMaxWidth(), onPickHgmind)
            }
        }
    }
}

@Composable
private fun ColumnScope.TileRow(content: @Composable RowScope.() -> Unit) {
    Spacer(Modifier.height(GlassTokens.Space.xs + 2.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
        content = content,
    )
}

@Composable
private fun Tile(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val p = LocalChePalette.current
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(GlassTokens.Radius.dialogItem))
            .background(p.selectedPill)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = p.accent,
            modifier = Modifier.size(GlassTokens.Size.iconSm),
        )
        Spacer(Modifier.width(GlassTokens.Space.s))
        Text(
            text = label,
            color = p.textPrimary,
            fontSize = GlassTokens.Font.button,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun GroupLabel(text: String) {
    val p = LocalChePalette.current
    Text(
        text = text,
        color = p.textTertiary,
        fontSize = GlassTokens.Font.micro,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(start = 4.dp, top = GlassTokens.Space.s, bottom = 2.dp),
    )
}
