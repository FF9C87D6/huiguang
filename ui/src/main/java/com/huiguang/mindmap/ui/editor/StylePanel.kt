package com.huiguang.mindmap.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.huiguang.mindmap.domain.MindNode
import com.huiguang.mindmap.domain.NodeShape
import com.huiguang.mindmap.domain.NodeStyle
import com.huiguang.mindmap.domain.Structure
import com.huiguang.mindmap.ui.components.ColorPickerDialog
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.glass.GlassSurface
import com.huiguang.mindmap.ui.glass.LocalPageBackdrop
import com.huiguang.mindmap.ui.glass.SurfaceKind
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalChePalette

/**
 * Floating style card, shaped like the Xiaomi share sheet: a 28dp rounded card over
 * a dim scrim, centred in the window — not a bottom sheet that owns the full width.
 *
 * Two things live here:
 *  - **结构** (whole document): mind map / tree / org chart / timeline. Applied at
 *    once, because it changes the geometry of every node.
 *  - **this node's style**: eight rows, previewed live and written to the tree only
 *    when the card closes, so fiddling with all of them costs exactly one undo step.
 */
@Composable
fun NodeStylePanel(
    node: MindNode,
    structure: Structure,
    backdrop: GlassBackdrop,
    onChange: (NodeStyle) -> Unit,
    onStructureChange: (Structure) -> Unit,
    onDismiss: () -> Unit,
    /** D6 (1.3.51): an image import is running for this node. */
    imageBusy: Boolean = false,
    /** D6: launch the system picker for this node. */
    onPickImage: () -> Unit = {},
    /** D6: detach the current image (undoable; the file is swept on exit). */
    onRemoveImage: () -> Unit = {},
) {
    val p = LocalChePalette.current
    val style = node.style
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    /** 0 = fill, 1 = text; non-null while the colour picker is open. */
    var pickerTarget by remember { mutableStateOf<Int?>(null) }
    val progress by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(GlassTokens.Motion.dialog),
        label = "styleCard",
    )
    BackHandler { onDismiss() }

    Box(modifier = Modifier.fillMaxSize()) {
        // Scrim: tap outside closes (and commits) the card.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.38f * progress))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            val cardWidth = minOf(
                maxWidth - GlassTokens.Space.xl * 2,
                GlassTokens.Size.styleCardMaxWidth,
            )
            // 1.3.112: was `maxHeight - 96dp` (≈88% of the window), i.e. a page swap
            // rather than a card. 78% keeps the canvas visible around it; the body
            // already scrolls.
            val cardHeight = minOf(maxHeight - GlassTokens.Space.xl * 3, maxHeight * 0.78f)
            val shape = RoundedCornerShape(GlassTokens.Radius.panel)
            // 1.3.97: this panel is big AND sits on an animated (scaled) graphicsLayer.
            // A HAZE/GLASS sample there blows the hwui render tree on the Xiaomi Pad
            // (SIGSEGV stack overflow in prepareTreeImpl). FADE keeps the tier's tint
            // (普通/磨砂/玻璃 all differ) without sampling — verified stable.
            GlassSurface(
                backdrop = LocalPageBackdrop.current ?: backdrop,
                engine = com.huiguang.mindmap.ui.glass.GlassEngine.FADE,
                modifier = Modifier
                    .width(cardWidth)
                    .heightIn(max = cardHeight)
                    .graphicsLayer {
                        val s = 0.96f + 0.04f * progress
                        scaleX = s
                        scaleY = s
                        alpha = progress
                    }
                    // A soft drop shadow is what makes a floating card read as
                    // "above" the canvas; the border keeps it crisp on light themes.
                    .shadow(26.dp, shape, clip = false),
                corner = GlassTokens.Radius.panel,
                kind = SurfaceKind.ELEVATED,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape),
                ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = GlassTokens.Space.l,
                            end = GlassTokens.Space.m,
                            top = GlassTokens.Space.l,
                            bottom = GlassTokens.Space.s,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "样式",
                            color = p.textPrimary,
                            fontSize = GlassTokens.Font.pageTitle,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = node.text,
                            color = p.textTertiary,
                            fontSize = GlassTokens.Font.caption,
                            maxLines = 1,
                        )
                    }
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

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = GlassTokens.Space.l)
                        .padding(bottom = GlassTokens.Space.l),
                ) {
                    StructureRow(structure = structure, onSelect = onStructureChange)
                    Spacer(Modifier.height(GlassTokens.Space.s))

                    // D6: one image per node, drawn above the label. Replace / remove
                    // here; the file itself is cleaned when the document closes so undo
                    // can still bring the old image back.
                    StyleRow("图片") {
                        val image = node.image
                        when {
                            imageBusy -> Text(
                                text = "正在导入…",
                                color = p.textTertiary,
                                fontSize = GlassTokens.Font.caption,
                            )

                            image == null -> StyleChip(label = "+ 添加图片", onClick = onPickImage)

                            else -> {
                                Text(
                                    text = "${image.width} × ${image.height}",
                                    color = p.textSecondary,
                                    fontSize = GlassTokens.Font.caption,
                                )
                                Spacer(Modifier.width(GlassTokens.Space.s))
                                StyleChip(label = "替换", onClick = onPickImage)
                                Spacer(Modifier.width(GlassTokens.Space.s))
                                StyleChip(label = "移除", onClick = onRemoveImage)
                            }
                        }
                    }

                    StyleRow("填充") {
                        SwatchPicker(
                            selected = style.fill,
                            custom = style.fillArgb,
                            autoLabel = null,
                            onSelect = { onChange(style.copy(fill = it, fillArgb = null)) },
                            onPick = { pickerTarget = 0 },
                        )
                    }
                    StyleRow("文字") {
                        SwatchPicker(
                            selected = style.textColor,
                            custom = style.textArgb,
                            autoLabel = "A",
                            onSelect = { onChange(style.copy(textColor = it, textArgb = null)) },
                            onPick = { pickerTarget = 1 },
                        )
                    }
                    StyleRow("形状") {
                        SegmentGroup(
                            options = listOf("卡片", "胶囊", "纯文字", "下划线"),
                            selected = when (style.shape) {
                                NodeShape.CAPSULE -> 1
                                NodeShape.TEXT -> 2
                                NodeShape.UNDERLINE -> 3
                                else -> 0
                            },
                            onSelect = { i ->
                                onChange(
                                    style.copy(
                                        shape = when (i) {
                                            1 -> NodeShape.CAPSULE
                                            2 -> NodeShape.TEXT
                                            3 -> NodeShape.UNDERLINE
                                            else -> NodeShape.CARD
                                        },
                                    ),
                                )
                            },
                        )
                    }
                    StyleRow("边框") {
                        SegmentGroup(
                            options = listOf("无", "细", "粗"),
                            selected = style.border.coerceIn(0, 2),
                            onSelect = { onChange(style.copy(border = it)) },
                        )
                    }
                    StyleRow("圆角") {
                        // Local copy: `style` comes from :core now, and smart casts do
                        // not cross a module boundary.
                        val corner = style.corner
                        SegmentGroup(
                            options = listOf("8", "18", "28"),
                            selected = when (corner) {
                                null -> 1
                                else -> corner.coerceIn(0, 2)
                            },
                            onSelect = { onChange(style.copy(corner = it)) },
                        )
                    }
                    StyleRow("字号") {
                        SegmentGroup(
                            options = listOf("小", "中", "大"),
                            selected = style.fontSize.coerceIn(0, 2),
                            onSelect = { onChange(style.copy(fontSize = it)) },
                        )
                    }
                    StyleRow("字重") {
                        SegmentGroup(
                            options = listOf("常规", "中", "粗"),
                            selected = style.fontWeight.coerceIn(0, 2),
                            onSelect = { onChange(style.copy(fontWeight = it)) },
                        )
                    }
                    StyleRow("对齐") {
                        SegmentGroup(
                            options = listOf("左", "中", "右"),
                            selected = style.align.coerceIn(0, 2),
                            onSelect = { onChange(style.copy(align = it)) },
                        )
                    }
                    // 8.19-3: read-out of the hand-resized size, with a way back to
                    // auto. The resize itself is the corner handle on the canvas.
                    StyleRow("尺寸") {
                        val sized = style.widthDp > 0 || style.heightDp > 0
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (sized) "${style.widthDp} × ${style.heightDp} dp" else "自动",
                                color = p.textSecondary,
                                fontSize = GlassTokens.Font.caption,
                            )
                            if (sized) {
                                Spacer(Modifier.width(GlassTokens.Space.m))
                                Row(
                                    modifier = Modifier
                                        .height(GlassTokens.Size.styleRowHeight * 0.7f)
                                        .clip(RoundedCornerShape(GlassTokens.Radius.chip))
                                        .background(p.selectedPill)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                        ) {
                                            onChange(style.copy(widthDp = 0, heightDp = 0))
                                        }
                                        .padding(horizontal = GlassTokens.Space.m),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "恢复自动",
                                        color = p.accent,
                                        fontSize = GlassTokens.Font.caption,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
        }

        // Colour picker sits above the card; picking writes a custom ARGB and clears
        // the palette index, so one of the two always wins.
        pickerTarget?.let { target ->
            val initial = if (target == 0) {
                style.fillArgb?.let { Color(it) }
                    ?: GlassTokens.swatch(style.fill)
                    ?: p.cardSurface
            } else {
                style.textArgb?.let { Color(it) }
                    ?: GlassTokens.swatch(style.textColor)
                    ?: p.textPrimary
            }
            ColorPickerDialog(
                title = if (target == 0) "填充颜色" else "文字颜色",
                initial = initial,
                backdrop = backdrop,
                onConfirm = { picked ->
                    val argb = picked.toArgb()
                    onChange(
                        if (target == 0) {
                            style.copy(fill = null, fillArgb = argb)
                        } else {
                            style.copy(textColor = null, textArgb = argb)
                        },
                    )
                    pickerTarget = null
                },
                onDismiss = { pickerTarget = null },
            )
        }
    }
}

/** 结构: four preview tiles, one per whole-map arrangement. */
@Composable
private fun StructureRow(structure: Structure, onSelect: (Structure) -> Unit) {
    val p = LocalChePalette.current
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "结构",
                color = p.textSecondary,
                fontSize = GlassTokens.Font.caption,
                modifier = Modifier.width(48.dp),
            )
            Text(
                text = "对整张导图生效",
                color = p.textTertiary,
                fontSize = GlassTokens.Font.caption,
            )
        }
        Spacer(Modifier.height(GlassTokens.Space.s))
        Row(horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s)) {
            Structure.entries.forEach { s ->
                StructureTile(
                    structure = s,
                    selected = s == structure,
                    onClick = { onSelect(s) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun StructureTile(
    structure: Structure,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalChePalette.current
    val tint = if (selected) p.accent else p.textTertiary
    val shape = RoundedCornerShape(GlassTokens.Radius.dialogItem)
    Column(
        modifier = modifier
            .height(70.dp)
            .clip(shape)
            .background(
                if (selected) {
                    p.accent.copy(alpha = 0.10f)
                } else {
                    // `selectedPill` is already a translucent colour; copying an alpha
                    // onto it would *replace* (and darken) it.
                    p.selectedPill
                },
            )
            .border(
                width = if (selected) 1.5.dp else GlassTokens.StrokeWidth,
                color = if (selected) p.accent else p.glassBorder,
                shape = shape,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        StructureGlyph(structure = structure, tint = tint)
        Spacer(Modifier.height(GlassTokens.Space.xs))
        Text(
            text = structure.label,
            color = if (selected) p.accent else p.textSecondary,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        )
    }
}

private val Structure.label: String
    get() = when (this) {
        Structure.MIND -> "思维导图"
        Structure.TREE -> "树形图"
        Structure.ORG -> "组织结构图"
        Structure.TIMELINE -> "时间轴"
    }

/** Tiny diagram of one arrangement — the same shapes 幕布's picker uses. */
@Composable
private fun StructureGlyph(structure: Structure, tint: Color) {
    Canvas(modifier = Modifier.width(46.dp).height(26.dp)) {
        val w = size.width
        val h = size.height
        val line = 1.4f
        fun bar(cx: Float, cy: Float, bw: Float, bh: Float) = drawRoundRect(
            color = tint,
            topLeft = Offset(cx - bw / 2f, cy - bh / 2f),
            size = Size(bw, bh),
            cornerRadius = CornerRadius(bh / 2f, bh / 2f),
        )
        when (structure) {
            Structure.MIND -> {
                bar(w * 0.50f, h * 0.50f, w * 0.17f, h * 0.30f)
                bar(w * 0.12f, h * 0.26f, w * 0.17f, h * 0.20f)
                bar(w * 0.12f, h * 0.74f, w * 0.17f, h * 0.20f)
                bar(w * 0.88f, h * 0.26f, w * 0.17f, h * 0.20f)
                bar(w * 0.88f, h * 0.74f, w * 0.17f, h * 0.20f)
                drawLine(tint, Offset(w * 0.42f, h * 0.44f), Offset(w * 0.23f, h * 0.30f), line)
                drawLine(tint, Offset(w * 0.42f, h * 0.56f), Offset(w * 0.23f, h * 0.70f), line)
                drawLine(tint, Offset(w * 0.58f, h * 0.44f), Offset(w * 0.77f, h * 0.30f), line)
                drawLine(tint, Offset(w * 0.58f, h * 0.56f), Offset(w * 0.77f, h * 0.70f), line)
            }
            Structure.TREE -> {
                bar(w * 0.40f, h * 0.16f, w * 0.28f, h * 0.22f)
                drawLine(tint, Offset(w * 0.30f, h * 0.28f), Offset(w * 0.30f, h * 0.92f), line)
                listOf(0.36f, 0.62f, 0.86f).forEach { y ->
                    drawLine(tint, Offset(w * 0.30f, h * y), Offset(w * 0.55f, h * y), line)
                    bar(w * 0.70f, h * y, w * 0.28f, h * 0.16f)
                }
            }
            Structure.ORG -> {
                bar(w * 0.50f, h * 0.14f, w * 0.26f, h * 0.20f)
                drawLine(tint, Offset(w * 0.50f, h * 0.24f), Offset(w * 0.50f, h * 0.48f), line)
                drawLine(tint, Offset(w * 0.22f, h * 0.48f), Offset(w * 0.78f, h * 0.48f), line)
                listOf(0.22f, 0.50f, 0.78f).forEach { x ->
                    drawLine(tint, Offset(w * x, h * 0.48f), Offset(w * x, h * 0.68f), line)
                    bar(w * x, h * 0.80f, w * 0.20f, h * 0.16f)
                }
            }
            Structure.TIMELINE -> {
                drawLine(tint, Offset(w * 0.08f, h * 0.50f), Offset(w * 0.92f, h * 0.50f), line)
                listOf(0.26f, 0.52f, 0.78f).forEachIndexed { i, x ->
                    val up = i % 2 == 0
                    val cy = if (up) h * 0.24f else h * 0.76f
                    drawLine(tint, Offset(w * x, h * 0.50f), Offset(w * x, cy), line)
                    bar(w * x, cy, w * 0.18f, h * 0.18f)
                }
            }
        }
    }
}

/** Small action pill used by the D6 图片 row (add / replace / remove). */
@Composable
private fun StyleChip(label: String, onClick: () -> Unit) {
    val p = LocalChePalette.current
    Box(
        modifier = Modifier
            .height(GlassTokens.Size.styleRowHeight - 8.dp)
            .clip(RoundedCornerShape(GlassTokens.Radius.chip))
            .background(p.selectedPill)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = GlassTokens.Space.m),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = p.accent,
            fontSize = GlassTokens.Font.caption,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun StyleRow(label: String, content: @Composable () -> Unit) {
    val p = LocalChePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(GlassTokens.Size.styleRowHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = p.textSecondary,
            fontSize = GlassTokens.Font.caption,
            modifier = Modifier.width(48.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(GlassTokens.Space.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            content()
        }
    }
}

/**
 * Palette dots + a custom-colour slot + the "+" that opens the picker.
 * The first dot clears the override ("glass" / "auto").
 */
@Composable
private fun SwatchPicker(
    selected: Int?,
    custom: Int?,
    autoLabel: String?,
    onSelect: (Int?) -> Unit,
    onPick: () -> Unit,
) {
    AutoOrColorDot(
        color = null,
        label = autoLabel,
        selected = selected == null && custom == null,
        onClick = { onSelect(null) },
    )
    GlassTokens.nodeSwatches.forEachIndexed { index, color ->
        AutoOrColorDot(
            color = color,
            label = null,
            selected = custom == null && selected == index,
            onClick = { onSelect(index) },
        )
    }
    if (custom != null) {
        AutoOrColorDot(
            color = Color(custom),
            label = null,
            selected = true,
            onClick = onPick,
        )
    }
    PlusDot(onClick = onPick)
}

/** The "+" after the palette: opens the RGB / HSV / CMYK picker. */
@Composable
private fun PlusDot(onClick: () -> Unit) {
    val p = LocalChePalette.current
    val size = GlassTokens.Size.swatchSize
    Box(
        modifier = Modifier
            .size(size + 6.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(p.selectedPill)
                .border(GlassTokens.StrokeWidth, p.glassBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "+",
                color = p.textSecondary,
                fontSize = GlassTokens.Font.caption,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

/** A paper-colour dot: white / black / custom, with "A" standing for automatic. */
@Composable
private fun PaperDot(
    color: Color?,
    label: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val p = LocalChePalette.current
    val size = GlassTokens.Size.swatchSize
    Box(
        modifier = Modifier
            .size(size + 6.dp)
            .clip(CircleShape)
            .then(if (selected) Modifier.border(2.dp, p.accent, CircleShape) else Modifier)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size - 4.dp)
                .clip(CircleShape)
                .background(color ?: p.cardSurface)
                .border(
                    GlassTokens.StrokeWidth,
                    p.textPrimary.copy(alpha = 0.18f),
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (label != null) {
                Text(
                    text = label,
                    color = p.textSecondary,
                    fontSize = GlassTokens.Font.caption,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun AutoOrColorDot(
    color: Color?,
    label: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val p = LocalChePalette.current
    val size = GlassTokens.Size.swatchSize
    Box(
        modifier = Modifier
            .size(size + 6.dp)
            .clip(CircleShape)
            .then(
                if (selected) Modifier.border(2.dp, p.accent, CircleShape) else Modifier,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (color == null) {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(p.cardSurface)
                    .border(GlassTokens.StrokeWidth, p.glassBorder, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (label != null) {
                    Text(
                        text = label,
                        color = p.textPrimary,
                        fontSize = GlassTokens.Font.caption,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

@Composable
private fun SegmentGroup(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    val p = LocalChePalette.current
    options.forEachIndexed { index, label ->
        val active = index == selected
        Box(
            modifier = Modifier
                .height(GlassTokens.Size.styleRowHeight - 8.dp)
                .clip(RoundedCornerShape(GlassTokens.Radius.chip))
                .background(if (active) p.accent.copy(alpha = 0.14f) else p.selectedPill)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { onSelect(index) },
                )
                .padding(horizontal = GlassTokens.Space.m),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                color = if (active) p.accent else p.textSecondary,
                fontSize = GlassTokens.Font.caption,
                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
            )
        }
    }
}
