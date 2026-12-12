package com.huiguang.mindmap.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.data.StoredDoc
import com.huiguang.mindmap.data.StoredFolder
import com.huiguang.mindmap.ui.components.GlassDialog
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalChePalette

/** Long-press a document: favorite / move / trash (or restore / delete in trash). */
@Composable
fun DocActionMenu(
    doc: StoredDoc,
    backdrop: GlassBackdrop,
    onFavorite: (Boolean) -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onRemoveFromFolder: () -> Unit,
    onTrash: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalChePalette.current
    val inTrash = doc.deletedAt != null
    GlassDialog(
        onDismiss = onDismiss,
        backdrop = backdrop,
        maxWidth = GlassTokens.Size.menuMaxWidth,
    ) {
        Text(
            text = doc.title,
            color = p.textPrimary,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = if (inTrash) "在回收站" else "${com.huiguang.mindmap.domain.MindTree.count(doc.tree)} 节点 · ${doc.updated}",
            color = p.textTertiary,
            fontSize = GlassTokens.Font.caption,
        )
        Spacer(Modifier.height(GlassTokens.Space.s))
        if (inTrash) {
            ActionRow(Icons.Rounded.Restore, "恢复", p.textPrimary, onRestore)
            ActionRow(Icons.Rounded.DeleteOutline, "彻底删除", p.danger, onDeleteForever)
        } else {
            if (doc.favorite) {
                ActionRow(Icons.Rounded.Star, "取消收藏", p.textPrimary) { onFavorite(false) }
            } else {
                ActionRow(Icons.Rounded.StarBorder, "收藏", p.textPrimary) { onFavorite(true) }
            }
            ActionRow(Icons.Rounded.Edit, "重命名", p.textPrimary, onRename)
            ActionRow(Icons.Rounded.Folder, "移动到文件夹", p.textPrimary, onMove)
            if (doc.folderId != null) {
                ActionRow(Icons.Rounded.Folder, "移出文件夹", p.textPrimary, onRemoveFromFolder)
            }
            ActionRow(Icons.Rounded.DeleteOutline, "删除（移到回收站）", p.danger, onTrash)
        }
    }
}

/** Folder chooser for one document. Passing null picks 全部文件 (no folder). */
@Composable
fun FolderPickerDialog(
    doc: StoredDoc,
    folders: List<StoredFolder>,
    backdrop: GlassBackdrop,
    onPick: (String?) -> Unit,
    onCreateFolder: () -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalChePalette.current
    GlassDialog(
        onDismiss = onDismiss,
        backdrop = backdrop,
        maxWidth = GlassTokens.Size.menuMaxWidth,
    ) {
        Text(
            text = "移动到文件夹",
            color = p.textPrimary,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = doc.title,
            color = p.textTertiary,
            fontSize = GlassTokens.Font.caption,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(GlassTokens.Space.s))
        if (doc.folderId != null) {
            ActionRow(Icons.Rounded.Folder, "全部文件（移出文件夹）", p.textPrimary) { onPick(null) }
        }
        folders.forEach { folder ->
            ActionRow(Icons.Rounded.Folder, folder.name, p.textPrimary) { onPick(folder.id) }
        }
        if (folders.isEmpty()) {
            Text(
                text = "还没有文件夹",
                color = p.textTertiary,
                fontSize = GlassTokens.Font.caption,
            )
        }
        ActionRow(Icons.Rounded.Add, "新建文件夹…", p.accent, onCreateFolder)
    }
}

/** Long-press a folder: rename or delete (documents fall back to 全部文件). */
@Composable
fun FolderActionMenu(
    folder: StoredFolder,
    backdrop: GlassBackdrop,
    onRename: () -> Unit,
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
            text = folder.name,
            color = p.textPrimary,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "文件夹里的导图会回到「全部文件」",
            color = p.textTertiary,
            fontSize = GlassTokens.Font.caption,
        )
        Spacer(Modifier.height(GlassTokens.Space.s))
        ActionRow(Icons.Rounded.Edit, "重命名", p.textPrimary, onRename)
        ActionRow(Icons.Rounded.DeleteOutline, "删除文件夹", p.danger, onDelete)
    }
}

/** Create or rename a folder. [initial] is prefilled for rename. */
@Composable
fun FolderNameDialog(
    title: String,
    initial: String,
    placeholder: String = "文件夹名称",
    backdrop: GlassBackdrop,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalChePalette.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    var value by remember(initial) {
        mutableStateOf(TextFieldValue(initial, selection = TextRange(initial.length)))
    }
    fun submit() = onConfirm(value.text)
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
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(GlassTokens.Size.dialogActionHeight)
                .clip(RoundedCornerShape(GlassTokens.Radius.dialogItem))
                .background(p.selectedPill)
                .border(
                    GlassTokens.StrokeWidth,
                    p.accent.copy(alpha = if (value.text.isBlank()) 0.12f else 0.45f),
                    RoundedCornerShape(GlassTokens.Radius.dialogItem),
                )
                .padding(horizontal = GlassTokens.Space.m),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = value,
                onValueChange = { value = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus),
                singleLine = true,
                textStyle = TextStyle(
                    color = p.textPrimary,
                    fontSize = GlassTokens.Font.body,
                    fontWeight = FontWeight.Medium,
                ),
                cursorBrush = SolidColor(p.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
            )
            if (value.text.isEmpty()) {
                Text(
                    text = placeholder,
                    color = p.textTertiary,
                    fontSize = GlassTokens.Font.body,
                )
            }
        }
        Spacer(Modifier.height(GlassTokens.Space.s))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
        ) {
            DialogButton("取消", p.textSecondary, p.selectedPill, onDismiss, Modifier.weight(1f))
            DialogButton("确定", p.accent, p.accent.copy(alpha = 0.12f), ::submit, Modifier.weight(1f))
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        focus.requestFocus()
        keyboard?.show()
    }
}

/** Generic confirm for permanent delete / folder delete. */
@Composable
fun ConfirmActionDialog(
    title: String,
    message: String,
    confirmLabel: String,
    backdrop: GlassBackdrop,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalChePalette.current
    GlassDialog(
        onDismiss = onDismiss,
        backdrop = backdrop,
        maxWidth = GlassTokens.Size.confirmMaxWidth,
    ) {
        Text(
            text = title,
            color = p.textPrimary,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = message,
            color = p.textSecondary,
            fontSize = GlassTokens.Font.body,
        )
        Spacer(Modifier.height(GlassTokens.Space.m))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
        ) {
            DialogButton("取消", p.textSecondary, p.selectedPill, onDismiss, Modifier.weight(1f))
            DialogButton(confirmLabel, p.danger, p.danger.copy(alpha = 0.12f), onConfirm, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ActionRow(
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
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DialogButton(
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
/** How the document grid is ordered (top-bar sort button). */
enum class DocSort { NAME, CREATED, LAST_OPENED }

internal fun sortLabel(sort: DocSort): String = when (sort) {
    DocSort.NAME -> "名称"
    DocSort.CREATED -> "创建时间"
    DocSort.LAST_OPENED -> "最近打开"
}

/** Search across the current filter: typing filters the grid live. */
@Composable
fun SearchDialog(
    query: String,
    resultCount: Int,
    backdrop: GlassBackdrop,
    onQueryChange: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalChePalette.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    var value by remember { mutableStateOf(TextFieldValue(query, selection = TextRange(query.length))) }
    GlassDialog(
        onDismiss = onDismiss,
        backdrop = backdrop,
        maxWidth = GlassTokens.Size.menuMaxWidth,
    ) {
        Text(
            text = "搜索导图",
            color = p.textPrimary,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(GlassTokens.Size.dialogActionHeight)
                .clip(RoundedCornerShape(GlassTokens.Radius.dialogItem))
                .background(p.selectedPill)
                .border(
                    GlassTokens.StrokeWidth,
                    p.accent.copy(alpha = if (value.text.isBlank()) 0.12f else 0.45f),
                    RoundedCornerShape(GlassTokens.Radius.dialogItem),
                )
                .padding(horizontal = GlassTokens.Space.m),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = value,
                onValueChange = {
                    value = it
                    onQueryChange(it.text)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus),
                singleLine = true,
                textStyle = TextStyle(
                    color = p.textPrimary,
                    fontSize = GlassTokens.Font.body,
                    fontWeight = FontWeight.Medium,
                ),
                cursorBrush = SolidColor(p.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            )
            if (value.text.isEmpty()) {
                Text(text = "输入标题关键字", color = p.textTertiary, fontSize = GlassTokens.Font.body)
            }
        }
        Text(
            text = if (query.isBlank()) "输入关键字开始筛选" else "$resultCount 个结果",
            color = p.textTertiary,
            fontSize = GlassTokens.Font.caption,
        )
        Spacer(Modifier.height(GlassTokens.Space.s))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
        ) {
            DialogButton("清除", p.textSecondary, p.selectedPill, {
                value = TextFieldValue("")
                onQueryChange("")
            }, Modifier.weight(1f))
            DialogButton("完成", p.accent, p.accent.copy(alpha = 0.12f), onDismiss, Modifier.weight(1f))
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        focus.requestFocus()
    }
}

/** Sort order for the grid: field + direction. */
@Composable
fun SortDialog(
    sort: DocSort,
    descending: Boolean,
    backdrop: GlassBackdrop,
    onPick: (DocSort) -> Unit,
    onToggleDirection: () -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalChePalette.current
    GlassDialog(
        onDismiss = onDismiss,
        backdrop = backdrop,
        maxWidth = GlassTokens.Size.menuMaxWidth,
    ) {
        Text(
            text = "排序",
            color = p.textPrimary,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
        )
        DocSort.entries.forEach { option ->
            val selected = option == sort
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(GlassTokens.Size.dialogActionHeight)
                    .clip(RoundedCornerShape(GlassTokens.Radius.dialogItem))
                    .background(if (selected) p.selectedPill else Color.Transparent)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onPick(option) }
                    .padding(horizontal = GlassTokens.Space.m),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = sortLabel(option),
                    color = if (selected) p.textPrimary else p.textSecondary,
                    fontSize = GlassTokens.Font.body,
                    modifier = Modifier.weight(1f),
                )
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = p.accent,
                        modifier = Modifier.size(GlassTokens.Size.iconSm),
                    )
                }
            }
        }
        Spacer(Modifier.height(GlassTokens.Space.xs))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(GlassTokens.Size.dialogActionHeight)
                .clip(RoundedCornerShape(GlassTokens.Radius.dialogItem))
                .background(p.selectedPill)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { onToggleDirection() }
                .padding(horizontal = GlassTokens.Space.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (descending) "降序（新 → 旧 / Z → A）" else "升序（旧 → 新 / A → Z）",
                color = p.textPrimary,
                fontSize = GlassTokens.Font.body,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(GlassTokens.Space.xs))
        DialogButton("完成", p.accent, p.accent.copy(alpha = 0.12f), onDismiss, Modifier.fillMaxWidth())
    }
}