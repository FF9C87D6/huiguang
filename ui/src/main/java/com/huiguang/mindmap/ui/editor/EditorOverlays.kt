package com.huiguang.mindmap.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.huiguang.mindmap.domain.MindNode
import com.huiguang.mindmap.ui.components.GlassDialog
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.glass.GlassSurface
import com.huiguang.mindmap.ui.glass.SurfaceKind
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalCheLayout
import com.huiguang.mindmap.ui.theme.LocalChePalette

/**
 * Square glass chip for the editor header (undo / delete). Same material as the
 * back button so the row reads as one group; disabled chips only dim, they never
 * change size (otherwise a tap would shift the whole row).
 */
@Composable
fun HeaderChip(
    icon: ImageVector,
    label: String,
    backdrop: GlassBackdrop,
    onClick: () -> Unit,
    enabled: Boolean = true,
    tint: Color? = null,
) {
    val p = LocalChePalette.current
    val layout = LocalCheLayout.current
    val shape = RoundedCornerShape(GlassTokens.Radius.capsule)
    Box(
        modifier = Modifier
            .height(layout.buttonSize)
            .width(layout.buttonSize)
            .clip(shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .graphicsLayer { alpha = if (enabled) 1f else DISABLED_ALPHA },
    ) {
        // P5 (1.3.92): the canvas chrome follows the global material tier, like every
        // other floating control; `backdrop` is the editor's canvas-local source.
        GlassSurface(
            backdrop = backdrop,
            engine = null,
            modifier = Modifier.fillMaxSize(),
            corner = GlassTokens.Radius.capsule,
            kind = SurfaceKind.ELEVATED,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint ?: p.textPrimary,
                modifier = Modifier.size(GlassTokens.Size.iconMd),
            )
        }
    }
}

/**
 * Second confirmation before dropping a node that still carries a big subtree.
 * Small deletions skip this — undo covers them.
 */
@Composable
fun ConfirmDeleteDialog(
    node: MindNode,
    descendants: Int,
    backdrop: GlassBackdrop,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val p = LocalChePalette.current
    GlassDialog(
        onDismiss = onCancel,
        backdrop = backdrop,
        maxWidth = GlassTokens.Size.confirmMaxWidth,
    ) {
        Text(
            text = "删除节点",
            color = p.textPrimary,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(GlassTokens.Space.s))
        Text(
            text = if (descendants > 0) {
                "「${node.text}」下面还有 $descendants 个节点，会一起删掉。"
            } else {
                "「${node.text}」会被删除，可以用撤销找回。"
            },
            color = p.textSecondary,
            fontSize = GlassTokens.Font.body,
        )
        Spacer(Modifier.height(GlassTokens.Space.m))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
        ) {
            DialogAction(
                text = "取消",
                color = p.textSecondary,
                fill = p.selectedPill,
                onClick = onCancel,
                modifier = Modifier.weight(1f),
            )
            DialogAction(
                text = "删除",
                color = p.danger,
                fill = p.danger.copy(alpha = 0.12f),
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * Long-press menu for a node. Same actions as the three "+" buttons plus delete,
 * so a node can be edited without hunting for a 28dp target.
 */
@Composable
fun NodeActionMenu(
    node: MindNode,
    isRoot: Boolean,
    backdrop: GlassBackdrop,
    onAddChild: () -> Unit,
    onAddSiblingAbove: () -> Unit,
    onAddSiblingBelow: () -> Unit,
    onStyle: () -> Unit,
    onToggleCollapse: () -> Unit,
    onResetSize: () -> Unit,
    onAddTable: () -> Unit,
    onRemoveTable: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalChePalette.current
    GlassDialog(
        onDismiss = onDismiss,
        backdrop = backdrop,
        maxWidth = GlassTokens.Size.menuMaxWidth,
    ) {
        Text(
            text = node.text,
            color = p.textPrimary,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(GlassTokens.Space.s))
        MenuRow(Icons.Rounded.Add, "加子节点", p.textPrimary, onAddChild)
        if (!isRoot) {
            MenuRow(Icons.Rounded.ArrowUpward, "上方同级", p.textPrimary, onAddSiblingAbove)
            MenuRow(Icons.Rounded.ArrowDownward, "下方同级", p.textPrimary, onAddSiblingBelow)
        }
        MenuRow(Icons.Rounded.Palette, "样式编辑", p.textPrimary, onStyle)
        // Only meaningful after a hand resize; the corner handle writes the size.
        if (node.style.widthDp > 0 || node.style.heightDp > 0) {
            MenuRow(Icons.Rounded.FitScreen, "恢复自动大小", p.textPrimary, onResetSize)
        }
        if (node.children.isNotEmpty()) {
            MenuRow(
                icon = if (node.collapsed) Icons.Rounded.UnfoldMore else Icons.Rounded.UnfoldLess,
                label = if (node.collapsed) "展开子节点" else "折叠子节点",
                color = p.textPrimary,
                onClick = onToggleCollapse,
            )
        }
        if (node.table == null) {
            MenuRow(Icons.Rounded.TableChart, "插入表格", p.textPrimary, onAddTable)
        } else {
            MenuRow(Icons.Rounded.DeleteSweep, "删除表格", p.danger, onRemoveTable)
        }
        if (!isRoot) {
            MenuRow(Icons.Rounded.DeleteOutline, "删除节点", p.danger, onDelete)
        }
    }
}

/**
 * Long-press a table cell: add / remove rows and columns around it.
 */
@Composable
fun TableCellMenu(
    backdrop: GlassBackdrop,
    onAddRow: () -> Unit,
    onRemoveRow: () -> Unit,
    onAddColumn: () -> Unit,
    onRemoveColumn: () -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalChePalette.current
    GlassDialog(
        onDismiss = onDismiss,
        backdrop = backdrop,
        maxWidth = GlassTokens.Size.menuMaxWidth,
    ) {
        Text(
            text = "表格",
            color = p.textPrimary,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(GlassTokens.Space.s))
        MenuRow(Icons.Rounded.Add, "下方加行", p.textPrimary, onAddRow)
        MenuRow(Icons.Rounded.DeleteOutline, "删除此行", p.danger, onRemoveRow)
        MenuRow(Icons.Rounded.Add, "右侧加列", p.textPrimary, onAddColumn)
        MenuRow(Icons.Rounded.DeleteOutline, "删除此列", p.danger, onRemoveColumn)
    }
}

/**
 * P9-2 canvas layout: the top-right "..." sheet. Holds the document title (the
 * header is icon-only now), export, and the actions that used to crowd the top bar.
 * On Compact it also carries text/style/table, because those three chips are hidden.
 */
@Composable
fun EditorMoreMenu(
    title: String,
    node: MindNode?,
    isRoot: Boolean,
    compact: Boolean,
    backdrop: GlassBackdrop,
    onTextEdit: () -> Unit,
    onStyle: () -> Unit,
    /** 画布 (paper pattern + base colour) for this document. */
    onCanvas: () -> Unit,
    onAddTable: () -> Unit,
    onRemoveTable: () -> Unit,
    onToggleCollapse: () -> Unit,
    onDelete: () -> Unit,
    onExport: () -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalChePalette.current
    GlassDialog(
        onDismiss = onDismiss,
        backdrop = backdrop,
        maxWidth = GlassTokens.Size.menuMaxWidth,
    ) {
        Text(
            text = title,
            color = p.textPrimary,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = node?.text?.takeIf { it.isNotBlank() } ?: "未选择节点",
            color = p.textTertiary,
            fontSize = GlassTokens.Font.caption,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(GlassTokens.Space.s))

        if (compact) {
            if (node != null) {
                MenuRow(Icons.Rounded.TextFields, "文字编辑", p.textPrimary, onTextEdit)
                MenuRow(Icons.Rounded.Palette, "样式编辑", p.textPrimary, onStyle)
                if (node.table == null) {
                    MenuRow(Icons.Rounded.TableChart, "插入表格", p.textPrimary, onAddTable)
                }
            } else {
                Text(
                    text = "先选一个节点再编辑文字或样式",
                    color = p.textTertiary,
                    fontSize = GlassTokens.Font.caption,
                )
            }
        }

        MenuRow(Icons.Rounded.GridOn, "画布", p.textPrimary, onCanvas)
        MenuRow(Icons.Rounded.FileDownload, "导出", p.textPrimary, onExport)

        if (node != null) {
            if (node.children.isNotEmpty()) {
                MenuRow(
                    icon = if (node.collapsed) Icons.Rounded.UnfoldMore else Icons.Rounded.UnfoldLess,
                    label = if (node.collapsed) "展开子节点" else "折叠子节点",
                    color = p.textPrimary,
                    onClick = onToggleCollapse,
                )
            }
            if (node.table != null) {
                MenuRow(Icons.Rounded.DeleteSweep, "删除表格", p.danger, onRemoveTable)
            }
            if (!isRoot) {
                MenuRow(Icons.Rounded.DeleteOutline, "删除节点", p.danger, onDelete)
            }
        }
    }
}

@Composable
private fun MenuRow(
    icon: ImageVector,
    label: String,
    color: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(GlassTokens.Size.dialogActionHeight)
            .clip(RoundedCornerShape(GlassTokens.Radius.dialogItem))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(GlassTokens.Size.iconMd),
        )
        Spacer(Modifier.width(GlassTokens.Space.m))
        Text(
            text = label,
            color = color,
            fontSize = GlassTokens.Font.button,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
internal fun DialogAction(
    text: String,
    color: Color,
    fill: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(GlassTokens.Size.dialogActionHeight)
            .clip(RoundedCornerShape(GlassTokens.Radius.dialogItem))
            .background(fill)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = color,
            fontSize = GlassTokens.Font.button,
            fontWeight = FontWeight.Medium,
        )
    }
}

private const val DISABLED_ALPHA = 0.35f
