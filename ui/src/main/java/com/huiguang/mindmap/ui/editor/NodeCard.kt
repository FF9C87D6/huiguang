package com.huiguang.mindmap.ui.editor

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.domain.LayoutConfig
import com.huiguang.mindmap.domain.MindLayout
import com.huiguang.mindmap.domain.NodeBox
import com.huiguang.mindmap.domain.NodeImage
import com.huiguang.mindmap.domain.NodeShape
import com.huiguang.mindmap.domain.NodeStyle
import com.huiguang.mindmap.domain.NodeTable
import com.huiguang.mindmap.domain.TextSpan
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalChePalette
import com.huiguang.mindmap.util.AppPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One table cell being edited (P1.14). Shared by the screen and [NodeCard]. */
internal data class CellCoord(val nodeId: String, val row: Int, val col: Int)

/**
 * One node on the canvas: shape/fill/border, the inline title field, the optional
 * table grid and the "+N" collapsed badge (P1.13/P1.14).
 *
 * Split out of `EditorScreen.kt` in 1.3.12 (it was ~300 lines of pure decoration
 * sitting in the middle of a 3000-line file). It reads nothing from the screen
 * except what it is given, so the split is mechanical.
 */
@Composable
internal fun NodeCard(
    box: NodeBox,
    text: String,
    isRoot: Boolean,
    backdrop: GlassBackdrop,
    /** 1.3.48 (D5): character highlights painted behind the label. */
    spans: List<TextSpan> = emptyList(),
    /** D6 (1.3.51): image drawn above the label; the size comes from the tree. */
    image: NodeImage? = null,
    /** D6: decoded bitmap; null while loading (or when the file is missing). */
    imageBitmap: ImageBitmap? = null,
    selected: Boolean = false,
    /** Deferred scale: read inside `graphicsLayer`, so animating it never recomposes. */
    scale: () -> Float = { 1f },
    alpha: Float = 1f,
    /**
     * N13: accent ring alpha (0 = none). Deferred like [scale], so the long-press
     * build-up drives it in the layer without recomposing every frame.
     */
    highlight: () -> Float = { 0f },
    offset: Offset = Offset(box.left, box.top),
    gesture: Modifier = Modifier,
    editing: Boolean = false,
    value: TextFieldValue = TextFieldValue(""),
    onValueChange: (TextFieldValue) -> Unit = {},
    focusRequester: FocusRequester? = null,
    onFocusChange: (Boolean) -> Unit = {},
    style: NodeStyle = NodeStyle(),
    /** Global 节点字号 multiplier from the settings page. */
    fontScale: Float = 1f,
    collapsedCount: Int = 0,
    onBadgeClick: () -> Unit = {},
    table: NodeTable? = null,
    editingCell: CellCoord? = null,
    cellValue: TextFieldValue = TextFieldValue(""),
    onCellValueChange: (TextFieldValue) -> Unit = {},
    onCellTap: (Int, Int) -> Unit = { _, _ -> },
    onCellLongPress: (Int, Int) -> Unit = { _, _ -> },
    cellFocusRequester: FocusRequester? = null,
    onCellFocusChange: (Boolean) -> Unit = {},
    /**
     * 8.19-3 live preview size (w, h in px) while the resize handle is dragged. The
     * committed size lives on [NodeStyle.widthDp] / [NodeStyle.heightDp] and is
     * already in [box] after the release relayout.
     */
    sizeOverride: Offset? = null,
) {
    val p = LocalChePalette.current
    val density = LocalDensity.current
    val widthDp = with(density) { (sizeOverride?.x ?: box.width).toDp() }
    val heightDp = with(density) { (sizeOverride?.y ?: box.height).toDp() }
    // D6: the same function the layout measured with, so the reserved image height and
    // the painted one are identical. A hand-resized card narrows the image too.
    val imageMaxWidthDp = (widthDp - (LayoutConfig.PAD_X * 2).dp).coerceAtLeast(1.dp)
    val imageSize = image?.let {
        MindLayout.imageSizeDp(it, density.density, imageMaxWidthDp.value)
    }

    // Shape / border / corner are decoration only — the layout box never changes,
    // so a style edit cannot move a node.
    val corner = when {
        style.shape == NodeShape.CAPSULE -> heightDp / 2
        style.corner == 0 -> 8.dp
        style.corner == 1 -> 18.dp
        style.corner == 2 -> 28.dp
        isRoot -> GlassTokens.Radius.card
        else -> GlassTokens.Radius.node
    }
    val shape = RoundedCornerShape(corner)
    val fill = style.fillArgb?.let { Color(it) } ?: GlassTokens.swatch(style.fill) ?: p.cardSurface
    val textColor = style.textArgb?.let { Color(it) } ?: GlassTokens.swatch(style.textColor) ?: p.textPrimary
    // The canvas is paper now, so the old white-70% hairline would vanish. A 12%
    // text-colour hairline reads on white paper and on black paper alike.
    val cardBorder = p.textPrimary.copy(alpha = 0.12f)
    val borderWidth = when (style.border) {
        0 -> 0.dp
        2 -> 2.dp
        else -> GlassTokens.StrokeWidth
    }
    // Pure text / underline nodes draw no card at all.
    val isTextLike = style.shape == NodeShape.TEXT || style.shape == NodeShape.UNDERLINE
    val titleStyle = textStyleFor(style, textColor, isRoot, fontScale).let {
        if (style.shape == NodeShape.UNDERLINE) {
            // 1.3.41: the shape adds an underline; keep whatever the text toolbar set.
            val merged = when (val existing = it.textDecoration) {
                null -> TextDecoration.Underline
                else -> TextDecoration.combine(listOf(existing, TextDecoration.Underline))
            }
            it.copy(textDecoration = merged)
        } else {
            it
        }
    }
    val fr = focusRequester

    // The title line — a BasicTextField while editing, plain Text otherwise.
    val titleContent: @Composable () -> Unit = {
        if (editing && fr != null) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(fr)
                    .onFocusChanged { onFocusChange(it.isFocused) },
                textStyle = titleStyle,
                cursorBrush = SolidColor(p.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                maxLines = 8,
            )
        } else {
            // 1.3.48 (D5): highlight ranges ride along as background spans. Background
            // only — metrics stay identical, so the measured box never changes.
            Text(text = labelString(text, spans), style = titleStyle)
        }
    }

    // Title, plus the optional image above it and the table grid below it.
    val content: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
            // D6: image first (layout reserves imageH + IMAGE_GAP + labelH). A table node
            // only puts the tap / long-press gesture on its title and cells, so the
            // image gets its own gesture box; a plain node's whole card already has it.
            if (image != null && imageSize != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (table != null) gesture else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    NodeImageBody(
                        bitmap = imageBitmap,
                        width = imageSize.first.dp,
                        height = imageSize.second.dp,
                    )
                }
                if (text.isNotEmpty()) Spacer(Modifier.height(LayoutConfig.IMAGE_GAP.dp))
            }
            if (table == null) {
                titleContent()
            } else {
                // Only the title line takes the node-level tap / long-press; the cells
                // below handle their own. Putting the card's clickable around the whole
                // node would swallow the cells' double-tap and long-press.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(gesture),
                    contentAlignment = Alignment.Center,
                ) {
                    titleContent()
                }
                Spacer(Modifier.height(GlassTokens.Space.s))
                NodeTableBody(
                    table = table,
                    editingCell = editingCell,
                    cellValue = cellValue,
                    onCellValueChange = onCellValueChange,
                    onCellTap = onCellTap,
                    onCellLongPress = onCellLongPress,
                    focusRequester = cellFocusRequester,
                    onFocusChange = onCellFocusChange,
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .offset(
                x = with(density) { offset.x.toDp() },
                y = with(density) { offset.y.toDp() },
            )
            .size(widthDp, heightDp)
            // Selection only scales the card; the surface itself is untouched.
            // The ring uses the same factor, so the 3dp gap stays visible at any zoom.
            .graphicsLayer {
                this.alpha = alpha
                val s = scale()
                scaleX = s
                scaleY = s
            }
            // A plain node's whole card is one tap target; a table node only puts the
            // tap target on its title (see the title Box above), so cell taps reach the cells.
            .then(if (table == null) gesture else Modifier)
            // While editing, the field only covers the text line. A tap on the card's
            // padding would fall through to the canvas, which reads it as "tap empty =
            // commit" and closes the editor mid-edit. Absorb it and re-focus instead.
            .then(
                if (editing && fr != null) {
                    Modifier.pointerInput(fr) {
                        detectTapGestures { fr.requestFocus() }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        // 8.19-3: a card with an explicit size may be smaller than its label. It
        // scrolls instead of clipping silently, and then aligns to the top: centring
        // a scrollable column would push its upper half out of reach.
        val sized = style.widthDp > 0 || style.heightDp > 0 || sizeOverride != null
        val contentAlignment = when {
            table != null -> Alignment.TopCenter
            sized -> Alignment.TopCenter
            else -> Alignment.Center
        }
        val overflow = Modifier.verticalScroll(rememberScrollState())
        if (isTextLike) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = LayoutConfig.PAD_X.dp, vertical = LayoutConfig.PAD_Y.dp)
                    .then(overflow),
                contentAlignment = contentAlignment,
            ) { content() }
        } else {
            // Same fill + hairline as GlassSurface(FADE) for an unstyled node, but
            // drawn here so a chosen fill colour / border width can replace it.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .background(fill)
                    .then(
                        if (borderWidth > 0.dp) {
                            Modifier.border(borderWidth, cardBorder, shape)
                        } else {
                            Modifier
                        },
                    ),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = LayoutConfig.PAD_X.dp, vertical = LayoutConfig.PAD_Y.dp)
                        .then(overflow),
                    contentAlignment = contentAlignment,
                ) { content() }
            }
        }

        // N13: press / drop-target accent ring, drawn above the card so a custom
        // fill or a text-only node still shows the feedback.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { this.alpha = highlight() }
                .border(GlassTokens.Size.selectionRingWidth, p.accent, shape),
        )

        // Folded node: "+N" chip just outside the **top-right** corner (1.2.2+). The
        // resize handle owns the bottom-right corner, so the two never stack; keep it
        // outside the card so it cannot cover the label.
        if (collapsedCount > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = GlassTokens.Space.m, y = -GlassTokens.Space.m)
                    .size(GlassTokens.Size.collapsedBadge)
                    .clip(CircleShape)
                    .background(p.accent)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onBadgeClick,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "+$collapsedCount",
                    color = p.cardSurface,
                    fontSize = GlassTokens.Font.caption,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun NodeImageBody(bitmap: ImageBitmap?, width: Dp, height: Dp) {
    val p = LocalChePalette.current
    val shape = RoundedCornerShape(GlassTokens.Radius.chip)
    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .clip(shape)
            .background(p.selectedPill),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = "节点图片",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            // Loading, or the file is missing (e.g. a .hgmind imported elsewhere). The
            // layout still reserves the right box, so nothing jumps when it resolves.
            Text(
                text = "图片",
                color = p.textTertiary,
                fontSize = GlassTokens.Font.caption,
                maxLines = 1,
            )
        }
    }
}

/**
 * D6 (1.3.51): decodes one node image and keeps a small LRU.
 *
 * Culling means only visible cards ask for a bitmap, and the LRU (12 entries) keeps
 * panning back over a card from re-decoding the JPEG while still putting a ceiling on
 * a picture-heavy map. The decode runs on `Dispatchers.IO`: a 1280 px JPEG is a few
 * milliseconds of CPU and must never run during a scroll.
 */
internal object NodeImageCache {
    private const val MAX_ENTRIES = 12

    private val entries = object : LinkedHashMap<String, ImageBitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, ImageBitmap>,
        ): Boolean = size > MAX_ENTRIES
    }

    @Synchronized
    fun peek(key: String): ImageBitmap? = entries[key]

    @Synchronized
    fun put(key: String, bitmap: ImageBitmap) {
        entries[key] = bitmap
    }
}

@Composable
internal fun rememberNodeImage(docId: String, image: NodeImage?): ImageBitmap? {
    if (image == null) return null
    val key = "$docId/${image.file}"
    var bitmap by remember(key) { mutableStateOf(NodeImageCache.peek(key)) }
    LaunchedEffect(key) {
        if (bitmap != null) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            NodeImageCache.peek(key) ?: runCatching {
                AppPlatform.current.loadNodeImage(docId, image.file)?.decodeToImageBitmap()
            }.getOrNull()?.also { NodeImageCache.put(key, it) }
        }
        if (loaded != null) bitmap = loaded
    }
    return bitmap
}

@Composable
private fun NodeTableBody(
    table: NodeTable,
    editingCell: CellCoord?,
    cellValue: TextFieldValue,
    onCellValueChange: (TextFieldValue) -> Unit,
    onCellTap: (Int, Int) -> Unit,
    onCellLongPress: (Int, Int) -> Unit,
    focusRequester: FocusRequester?,
    onFocusChange: (Boolean) -> Unit,
) {
    val p = LocalChePalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        table.rows.forEachIndexed { r, cells ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(LayoutConfig.TABLE_ROW_H.dp)
                    .background(if (r == 0) p.selectedPill else Color.Transparent),
                horizontalArrangement = Arrangement.Center,
            ) {
                cells.forEachIndexed { c, text ->
                    val isEditing = editingCell?.row == r && editingCell?.col == c
                    val style = if (r == 0) tableHeaderCellStyle else tableCellStyle
                    Box(
                        modifier = Modifier
                            .width(LayoutConfig.CELL_WIDTH.dp)
                            .fillMaxHeight()
                            .border(GlassTokens.StrokeWidth, p.barBorder)
                            .padding(horizontal = LayoutConfig.CELL_PAD_X.dp)
                            .combinedClickable(
                                onClick = { onCellTap(r, c) },
                                onLongClick = { onCellLongPress(r, c) },
                            ),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (isEditing && focusRequester != null) {
                            BasicTextField(
                                value = cellValue,
                                onValueChange = onCellValueChange,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester)
                                    .onFocusChanged { onFocusChange(it.isFocused) },
                                textStyle = style.copy(color = p.textPrimary),
                                cursorBrush = SolidColor(p.accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { onFocusChange(false) }),
                                singleLine = true,
                            )
                        } else {
                            Text(
                                text = text,
                                style = style.copy(color = p.textPrimary),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
