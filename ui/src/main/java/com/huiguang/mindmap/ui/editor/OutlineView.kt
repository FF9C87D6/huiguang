package com.huiguang.mindmap.ui.editor

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.huiguang.mindmap.domain.MindNode
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.ChePalette
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalChePalette
import com.huiguang.mindmap.util.AppPlatform
import kotlinx.coroutines.withTimeoutOrNull

/** Same 300ms window as the canvas double-tap (see EditorScreen). */
private const val OUTLINE_DOUBLE_TAP_MS = 300L

/**
 * 1.3.75: labels are drawn on one line at their natural width, so the horizontal
 * lane is sized from the widest row. This tail gap keeps the trailing "+" from
 * touching the edge when panned all the way right.
 */
private val OUTLINE_ROW_TAIL_GAP = 12.dp

/** Horizontal scrollbar (only composed when the lane is wider than the viewport). */
private val SCROLLBAR_HEIGHT = 16.dp
private val SCROLLBAR_TRACK = 3.dp
private val SCROLLBAR_THUMB = 5.dp
private val SCROLLBAR_MIN_THUMB = 40.dp

/** One style for measuring and drawing a label — the widths must match exactly. */
private fun outlineLabelStyle(depth: Int): TextStyle = TextStyle(
    fontSize = GlassTokens.Font.body,
    fontWeight = if (depth <= 1) FontWeight.SemiBold else FontWeight.Normal,
    // P1.5's lesson: an inherited letterSpacing would make the measured width lie.
    letterSpacing = 0.sp,
)

/**
 * Width a row needs with its label on one line: indent + fixed controls + the
 * measured label. Used to size the horizontal lane; `softWrap = false` mirrors
 * how the row actually draws the text.
 */
private fun rowWidthFor(row: OutlineNode, measurer: TextMeasurer, density: Density): Dp {
    val textLayout = measurer.measure(
        text = row.node.text,
        style = outlineLabelStyle(row.depth),
        softWrap = false,
    )
    val textWidth = with(density) { textLayout.size.width.toDp() }
    val fixed = GlassTokens.Size.outlineIndent * row.depth.toFloat() +
        GlassTokens.Space.s * 2f +                      // row start / end padding
        GlassTokens.Size.outlineIcon * 2f +              // chevron + add button
        GlassTokens.Space.xs +                           // gap after the chevron
        GlassTokens.Size.outlineDot +                    // level dot
        GlassTokens.Space.s * 2f +                       // gaps around the label
        (if (row.depth == 1) {
            GlassTokens.Size.outlineBar + GlassTokens.Space.s
        } else {
            0.dp
        })
    return fixed + textWidth
}

private data class OutlineNode(
    val node: MindNode,
    val depth: Int,
    /** Has a previous sibling, so it can become that sibling's child (缩进). */
    val canIndent: Boolean,
    /** Depth ≥ 2, so a grandparent exists to promote into (提升). */
    val canPromote: Boolean,
)

/**
 * Depth-first flatten of the visible tree (collapsed subtrees are skipped).
 *
 * 1.3.73: there used to be a `MAX_OUTLINE_LEVELS = 6` cap that silently dropped
 * every row below the sixth level — a 512-node map showed only its first ~105
 * rows, and adding a child at that depth looked like "the outline lost my node"
 * (user report 2026-12-09). The cap is gone; the list is virtualised, so depth
 * costs nothing until the rows are actually scrolled into view. Child *count*
 * never had a limit, only depth did.
 */
private fun flattenOutline(root: MindNode): List<OutlineNode> {
    val rows = mutableListOf<OutlineNode>()
    fun walk(node: MindNode, depth: Int, canIndent: Boolean) {
        rows += OutlineNode(node, depth, canIndent, canPromote = depth >= 2)
        if (node.collapsed) return
        node.children.forEachIndexed { index, child -> walk(child, depth + 1, index > 0) }
    }
    walk(root, 0, canIndent = false)
    return rows
}

/**
 * P5-1: the same tree as an indented list. It is a pure view over the editor's
 * tree / selection / inline-edit state — no second document model, so switching
 * back to the canvas can never desynchronise.
 *
 * Row: [chevron] [bar (level 1)] [dot] [text / field] [+].
 * Tapping selects, double-tapping edits in place, the chevron collapses.
 */
@Composable
fun OutlineView(
    tree: MindNode,
    selectedId: String?,
    editingId: String?,
    editValue: TextFieldValue,
    editFocus: FocusRequester,
    topPadding: Dp,
    onSelect: (String) -> Unit,
    onToggleCollapse: (String) -> Unit,
    onStartEdit: (String) -> Unit,
    onValueChange: (TextFieldValue) -> Unit,
    onCommitEdit: () -> Unit,
    onEditFocusChange: (Boolean) -> Unit,
    onAddChild: (String) -> Unit,
    onAddSibling: (String) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalChePalette.current
    // 1.3.101: the long press opens a small action sheet instead of deleting directly.
    var menuRow by remember { mutableStateOf<OutlineNode?>(null) }
    val rows = remember(tree) { flattenOutline(tree) }
    val listState = rememberLazyListState()
    // Keep the selected row on screen: adding a child appends it at the end of its
    // parent's subtree, which can be below the fold in a long outline.
    LaunchedEffect(selectedId, rows) {
        val index = rows.indexOfFirst { it.node.id == selectedId }
        if (index >= 0) listState.animateScrollToItem(index)
    }
    // Manual double-tap, same reason as the canvas: `onDoubleClick` would delay
    // every single tap by the double-tap timeout.
    var lastTapId by remember { mutableStateOf<String?>(null) }
    var lastTapAt by remember { mutableLongStateOf(0L) }

    fun handleTap(id: String) {
        val now = AppPlatform.current.now()
        val isDouble = id == lastTapId && now - lastTapAt < OUTLINE_DOUBLE_TAP_MS
        lastTapId = if (isDouble) null else id
        lastTapAt = now
        if (isDouble) onStartEdit(id) else onSelect(id)
    }

    // Padding *outside* the scroll viewport (instead of contentPadding): rows must
    // never draw under the floating header, otherwise dark text ghosts through the
    // glass chips. The header area stays clean; scrolling happens below it.
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(top = topPadding),
    ) {
        // 1.3.75: labels never wrap — the lane is as wide as the longest row, and a
        // scrollbar appears only when that lane is wider than the viewport.
        val viewportWidth = maxWidth
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val widestRow = remember(rows, measurer, density) {
            rows.maxOfOrNull { row -> rowWidthFor(row, measurer, density) } ?: 0.dp
        }
        val contentWidth = (widestRow + OUTLINE_ROW_TAIL_GAP).coerceAtLeast(viewportWidth)
        val canPan = contentWidth > viewportWidth
        val hScroll = rememberScrollState()

        Box(
            modifier = Modifier
                .fillMaxSize()
                .horizontalScroll(hScroll),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .width(contentWidth)
                    .fillMaxHeight(),
                contentPadding = PaddingValues(
                    bottom = GlassTokens.Size.outlineBottom +
                        if (canPan) SCROLLBAR_HEIGHT else 0.dp,
                ),
            ) {
                items(items = rows, key = { it.node.id }) { row ->
                    OutlineRow(
                        row = row,
                        p = p,
                        rowWidth = contentWidth,
                        selected = row.node.id == selectedId,
                        editing = row.node.id == editingId,
                        value = editValue,
                        focus = if (row.node.id == editingId) editFocus else null,
                        onTap = { handleTap(row.node.id) },
                        onToggle = { onToggleCollapse(row.node.id) },
                        onAdd = { onAddChild(row.node.id) },
                        onLongPress = { menuRow = row },
                        onDelete = { onDelete(row.node.id) },
                        onValueChange = onValueChange,
                        onFocusChange = onEditFocusChange,
                        onCommit = onCommitEdit,
                    )
                }
            }
        }

        if (canPan) {
            OutlineHorizontalScrollbar(
                state = hScroll,
                viewportWidth = viewportWidth,
                contentWidth = contentWidth,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = GlassTokens.Space.m, vertical = 2.dp),
            )
        }
    }

    // 1.3.101: long press opens this sheet instead of deleting right away.
    menuRow?.let { row ->
        OutlineRowMenu(
            nodeTitle = row.node.text,
            onAddSibling = {
                menuRow = null
                onAddSibling(row.node.id)
            },
            onAddChild = {
                menuRow = null
                onAddChild(row.node.id)
            },
            onDelete = {
                menuRow = null
                onDelete(row.node.id)
            },
            onDismiss = { menuRow = null },
        )
    }
}

@Composable
private fun OutlineRowMenu(
    nodeTitle: String,
    onAddSibling: () -> Unit,
    onAddChild: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalChePalette.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties()) {
        Column(
            modifier = Modifier
                .widthIn(max = 320.dp)
                .clip(RoundedCornerShape(GlassTokens.Radius.panel))
                .background(p.cardSurface)
                .border(
                    GlassTokens.StrokeWidth,
                    p.glassBorder,
                    RoundedCornerShape(GlassTokens.Radius.panel),
                )
                .padding(vertical = GlassTokens.Space.s),
        ) {
            Text(
                text = nodeTitle,
                color = p.textTertiary,
                fontSize = GlassTokens.Font.micro,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(
                    horizontal = GlassTokens.Space.m,
                    vertical = GlassTokens.Space.xs,
                ),
            )
            OutlineMenuItem("添加同级节点", p.textPrimary, onAddSibling)
            OutlineMenuItem("添加子节点", p.textPrimary, onAddChild)
            OutlineMenuItem("删除", p.danger, onDelete)
        }
    }
}

@Composable
private fun OutlineMenuItem(label: String, color: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = GlassTokens.Space.m),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(text = label, color = color, fontSize = GlassTokens.Font.body)
    }
}

@Composable
private fun OutlineRow(
    row: OutlineNode,
    p: ChePalette,
    /** 1.3.74: deep rows are wider than the viewport so the pan lane has content. */
    rowWidth: Dp,
    selected: Boolean,
    editing: Boolean,
    value: TextFieldValue,
    focus: FocusRequester?,
    onTap: () -> Unit,
    onToggle: () -> Unit,
    onAdd: () -> Unit,
    onLongPress: () -> Unit,
    onDelete: () -> Unit,
    onValueChange: (TextFieldValue) -> Unit,
    onFocusChange: (Boolean) -> Unit,
    onCommit: () -> Unit,
) {
    val node = row.node
    // Level-1 branches are the outline's "sections": heavier + accent bar.
    val weight = if (row.depth <= 1) FontWeight.SemiBold else FontWeight.Normal
    val shape = RoundedCornerShape(GlassTokens.Radius.chip)
    val interaction = remember { MutableInteractionSource() }
    // 1.3.40: hold the row -> ask for confirmation. The old code armed a flag and
    // acted on release, and `awaitEachGesture` cleared that flag as soon as the
    // gesture ended — a race that made the long press swallow the click instead of
    // deleting. The dialog now opens the moment the threshold elapses, and the rest
    // of the gesture is swallowed so the row does not also get selected.
    Row(
        modifier = Modifier
            .width(rowWidth)
            // 1.3.40: a long label wraps instead of being cut at one line. The row
            // grows, so the user reads the whole node without a horizontal drag that
            // would fight the list's own scrolling.
            .heightIn(min = GlassTokens.Size.outlineRow)
            .clip(shape)
            .background(if (selected) p.selectedPill else Color.Transparent)
            .pointerInput(node.id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val armed = withTimeoutOrNull(AppearancePrefs.longPressMs.toLong()) {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            if (change.isConsumed ||
                                (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                            ) {
                                return@withTimeoutOrNull false
                            }
                        }
                        false
                    }
                    if (armed == null) {
                        onLongPress()
                        waitForUpOrCancellation()
                    }
                }
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onTap,
            )
            .padding(
                start = GlassTokens.Space.s +
                    GlassTokens.Size.outlineIndent * row.depth.toFloat(),
                end = GlassTokens.Space.s,
                top = GlassTokens.Space.xs,
                bottom = GlassTokens.Space.xs,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (node.children.isNotEmpty()) {
            Icon(
                imageVector = if (node.collapsed) {
                    Icons.Rounded.KeyboardArrowRight
                } else {
                    Icons.Rounded.KeyboardArrowDown
                },
                contentDescription = if (node.collapsed) "展开" else "折叠",
                tint = p.textSecondary,
                modifier = Modifier
                    .size(GlassTokens.Size.outlineIcon)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onToggle,
                    ),
            )
        } else {
            Spacer(Modifier.size(GlassTokens.Size.outlineIcon))
        }
        Spacer(Modifier.width(GlassTokens.Space.xs))
        if (row.depth == 1) {
            Box(
                modifier = Modifier
                    .width(GlassTokens.Size.outlineBar)
                    .height(GlassTokens.Size.outlineIcon)
                    .clip(RoundedCornerShape(GlassTokens.Size.outlineBar))
                    .background(p.accent),
            )
            Spacer(Modifier.width(GlassTokens.Space.s))
        }
        Box(
            modifier = Modifier
                .size(GlassTokens.Size.outlineDot)
                .clip(CircleShape)
                .background(if (row.depth <= 1) p.accent else p.textTertiary),
        )
        Spacer(Modifier.width(GlassTokens.Space.s))

        if (editing && focus != null) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focus)
                    .onFocusChanged { onFocusChange(it.isFocused) },
                textStyle = TextStyle(
                    color = p.textPrimary,
                    fontSize = GlassTokens.Font.body,
                    fontWeight = weight,
                    letterSpacing = 0.sp,
                ),
                cursorBrush = SolidColor(p.accent),
                // 1.3.41: Enter now inserts a line break (same as the canvas field);
                // tapping another row or the toolbar's 完成 commits.
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                maxLines = 8,
            )
        } else {
            Text(
                text = node.text,
                color = p.textPrimary,
                // Same object as the measurement helper: measured width must match.
                style = outlineLabelStyle(row.depth),
                // 1.3.75: no auto-wrap — a long label stays on one line and the
                // outline gets a horizontal scrollbar instead (explicit newlines
                // in the node text still break lines).
                softWrap = false,
                // fill = false: the trailing controls sit right after the label
                // instead of at the far edge of a 12" tablet row.
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(GlassTokens.Space.s))
        }

        // 1.3.42: the row's 缩进/提升 buttons are gone — the floating text toolbar
        // owns indent/promote now (same buttons, always visible while a row is
        // selected), and the row gives that width back to the label.
        Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = "加子节点",
            tint = p.textTertiary,
            modifier = Modifier
                .size(GlassTokens.Size.outlineIcon)
                .clip(CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onAdd,
                ),
        )
    }
}

/**
 * 1.3.74: thin horizontal scrollbar under the outline.
 *
 * Only composed when a deep row makes the content wider than the viewport. The
 * whole strip is a drag target (relative panning), and the thumb reflects touch
 * swipes / flings too because [ScrollState.value] is read inside the draw pass.
 */
@Composable
private fun OutlineHorizontalScrollbar(
    state: ScrollState,
    viewportWidth: Dp,
    contentWidth: Dp,
    modifier: Modifier = Modifier,
) {
    val p = LocalChePalette.current
    val density = LocalDensity.current
    val viewportPx = with(density) { viewportWidth.toPx() }
    val contentPx = with(density) { contentWidth.toPx() }
    val maxScroll = (contentPx - viewportPx).coerceAtLeast(1f)
    var trackPx by remember { mutableFloatStateOf(1f) }
    val minThumbPx = with(density) { SCROLLBAR_MIN_THUMB.toPx() }
    val thumbPx = (viewportPx / contentPx * trackPx)
        .coerceIn(minThumbPx, trackPx.coerceAtLeast(minThumbPx))
    val travelPx = (trackPx - thumbPx).coerceAtLeast(1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(SCROLLBAR_HEIGHT)
            .onSizeChanged { trackPx = it.width.toFloat() }
            .pointerInput(maxScroll, travelPx) {
                detectHorizontalDragGestures { change, dragAmount ->
                    change.consume()
                    state.dispatchRawDelta(dragAmount / travelPx * maxScroll)
                }
            }
            .drawBehind {
                val progress = (state.value / maxScroll).coerceIn(0f, 1f)
                val trackH = SCROLLBAR_TRACK.toPx()
                val thumbH = SCROLLBAR_THUMB.toPx()
                drawRoundRect(
                    color = p.textTertiary.copy(alpha = 0.18f),
                    topLeft = Offset(0f, (size.height - trackH) / 2f),
                    size = Size(size.width, trackH),
                    cornerRadius = CornerRadius(trackH / 2f),
                )
                drawRoundRect(
                    color = p.textTertiary.copy(alpha = 0.60f),
                    topLeft = Offset(progress * travelPx, (size.height - thumbH) / 2f),
                    size = Size(thumbPx, thumbH),
                    cornerRadius = CornerRadius(thumbH / 2f),
                )
            },
    )
}
