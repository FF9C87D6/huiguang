package com.huiguang.mindmap.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.huiguang.mindmap.domain.LayoutConfig
import com.huiguang.mindmap.domain.MindLayout
import com.huiguang.mindmap.domain.MindNode
import com.huiguang.mindmap.domain.NodeBox
import com.huiguang.mindmap.domain.NodeShape
import com.huiguang.mindmap.domain.NodeTable
import com.huiguang.mindmap.ui.components.rememberNodeThumbs
import com.huiguang.mindmap.util.DocSource
import com.huiguang.mindmap.ui.theme.ChePalette
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalChePalette
import kotlin.math.roundToInt

/**
 * Bottom-right global preview (small map with the current viewport outlined).
 *
 * Split out of `EditorScreen.kt` in 1.3.12.
 */
@Composable
internal fun MiniMapCard(
    boxes: Map<String, NodeBox>,
    world: FloatArray,
    /** D6 (1.3.52): node lookup + document id, so mini cards show the real images. */
    nodes: Map<String, MindNode> = emptyMap(),
    docId: String = "",
    /** D6: root id, so the root card keeps the canvas' larger corner radius. */
    rootId: String = "",
    density: Float = 1f,
    /** 1.3.57: global node font scale, so mini labels match the canvas. */
    fontScale: Float = 1f,
    /** 1.3.57: false while the canvas pans/zooms — labels wait for the idle frame. */
    showText: Boolean = true,
    /** Read inside the draw scope: the card tracks the canvas live. */
    offset: () -> Offset,
    scale: () -> Float,
    viewport: IntSize,
    onJump: (Offset) -> Unit,
    onClose: () -> Unit,
) {
    val p = LocalChePalette.current
    val imageFiles = remember(boxes, nodes) {
        boxes.keys.mapNotNull { nodes[it]?.image?.file }.distinct()
    }
    val thumbs = rememberNodeThumbs(docId, imageFiles)

    // 1.3.57: real labels in the overview. Measured once per tree at the canvas'
    // density (NOT density 1 — the mini boxes are in device px), then drawn with the
    // same fit scale. They are texture at this size, but the user asked for them.
    val fontResolver = LocalFontFamilyResolver.current
    val layoutDirection = LocalLayoutDirection.current
    val measurer = remember(fontResolver, layoutDirection, density) {
        TextMeasurer(fontResolver, Density(density), layoutDirection)
    }
    val labels = remember(boxes, nodes, rootId, fontScale, p, measurer) {
        val out = HashMap<String, TextLayoutResult>()
        boxes.keys.forEach { id ->
            val node = nodes[id] ?: return@forEach
            if (node.text.isEmpty()) return@forEach
            val maxWidth = if (node.style.widthDp > 0) {
                (node.style.widthDp - LayoutConfig.PAD_X * 2f).coerceAtLeast(1f) * density
            } else {
                LayoutConfig.MAX_TEXT_W * density
            }
            val base = textStyleFor(
                style = node.style,
                color = node.style.textArgb?.let { Color(it) }
                    ?: GlassTokens.swatch(node.style.textColor)
                    ?: p.textPrimary,
                isRoot = id == rootId,
                fontScale = fontScale,
            )
            val styled = if (node.style.shape == NodeShape.UNDERLINE) {
                val existing = base.textDecoration
                base.copy(
                    textDecoration = if (existing == null) {
                        TextDecoration.Underline
                    } else {
                        TextDecoration.combine(listOf(existing, TextDecoration.Underline))
                    },
                )
            } else {
                base
            }
            out[id] = measurer.measure(
                text = labelString(node.text, node.spans),
                style = styled,
                constraints = Constraints(maxWidth = maxWidth.toInt().coerceAtLeast(1)),
            )
        }
        out
    }
    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                // Tap jumps to a point; dragging scrubs the canvas continuously, the
                // way a minimap is expected to behave (the finger is the viewport).
                .pointerInput(boxes, world) {
                    fun toWorld(pos: Offset): Offset {
                        val w = (world[2] - world[0]).coerceAtLeast(1f)
                        val h = (world[3] - world[1]).coerceAtLeast(1f)
                        val pad = 10f
                        val s = minOf((size.width - pad * 2) / w, (size.height - pad * 2) / h)
                        val ox = (size.width - w * s) / 2f - world[0] * s
                        val oy = (size.height - h * s) / 2f - world[1] * s
                        return Offset((pos.x - ox) / s, (pos.y - oy) / s)
                    }
                    detectTapGestures { tap -> onJump(toWorld(tap)) }
                }
                .pointerInput(boxes, world) {
                    fun toWorld(pos: Offset): Offset {
                        val w = (world[2] - world[0]).coerceAtLeast(1f)
                        val h = (world[3] - world[1]).coerceAtLeast(1f)
                        val pad = 10f
                        val s = minOf((size.width - pad * 2) / w, (size.height - pad * 2) / h)
                        val ox = (size.width - w * s) / 2f - world[0] * s
                        val oy = (size.height - h * s) / 2f - world[1] * s
                        return Offset((pos.x - ox) / s, (pos.y - oy) / s)
                    }
                    detectDragGestures(
                        onDragStart = { pos -> onJump(toWorld(pos)) },
                        onDrag = { change, _ ->
                            change.consume()
                            onJump(toWorld(change.position))
                        },
                    )
                },
        ) {
            val w = (world[2] - world[0]).coerceAtLeast(1f)
            val h = (world[3] - world[1]).coerceAtLeast(1f)
            val pad = 10f
            val s = minOf((size.width - pad * 2) / w, (size.height - pad * 2) / h)
            val ox = (size.width - w * s) / 2f - world[0] * s
            val oy = (size.height - h * s) / 2f - world[1] * s

            // D6 (1.3.54): a real table grid in the mini card, not a plain block.
            fun drawMiniTable(table: NodeTable, left: Float, top: Float, right: Float, bottom: Float) {
                val width = right - left
                val height = bottom - top
                if (width < 4f || height < 4f || table.rowCount <= 0 || table.colCount <= 0) return
                val rowH = height / table.rowCount
                val colW = width / table.colCount
                if (rowH < 1.5f || colW < 1.5f) return
                drawRect(
                    color = p.selectedPill,
                    topLeft = Offset(left, top),
                    size = Size(width, rowH),
                )
                val grid = p.textPrimary.copy(alpha = 0.40f)
                for (r in 0..table.rowCount) {
                    val lineY = top + r * rowH
                    drawLine(grid, Offset(left, lineY), Offset(right, lineY), strokeWidth = 0.6f)
                }
                for (c in 0..table.colCount) {
                    val lineX = left + c * colW
                    drawLine(grid, Offset(lineX, top), Offset(lineX, bottom), strokeWidth = 0.6f)
                }
            }

            /** Horizontal offset of a label inside its content box (`style.align`). */
            fun alignOffset(align: Int, available: Float, width: Float): Float = when (align) {
                0 -> 0f
                2 -> (available - width).coerceAtLeast(0f)
                else -> (available - width).coerceAtLeast(0f) / 2f
            }

            boxes.values.forEach { box ->
                val node = nodes[box.id]
                val style = node?.style
                val isRoot = box.id == rootId
                val isTextLike = style?.shape == NodeShape.TEXT || style?.shape == NodeShape.UNDERLINE
                val left = ox + box.left * s
                val top = oy + box.top * s
                val blockW = (box.width * s).coerceAtLeast(1.5f)
                val blockH = (box.height * s).coerceAtLeast(1.5f)

                // 1.3.56: mini cards use the real fill / shape / border, so the
                // minimap matches the canvas instead of painting every node accent.
                if (!isTextLike) {
                    val fill = style?.fillArgb?.let { Color(it) }
                        ?: style?.fill?.let { GlassTokens.swatch(it) }
                        ?: p.cardSurface
                    val cornerWorld = when {
                        style?.shape == NodeShape.CAPSULE -> box.height / 2f
                        style?.corner == 0 -> 8f
                        style?.corner == 1 -> 18f
                        style?.corner == 2 -> 28f
                        isRoot -> GlassTokens.Radius.card.value
                        else -> GlassTokens.Radius.node.value
                    }
                    val cornerPx = (cornerWorld * s).coerceIn(0.5f, blockH / 2f)
                    drawRoundRect(
                        color = fill,
                        topLeft = Offset(left, top),
                        size = Size(blockW, blockH),
                        cornerRadius = CornerRadius(cornerPx, cornerPx),
                    )
                    val borderPx = (when (style?.border) {
                        0 -> 0f
                        2 -> 2f
                        else -> 1f
                    } * s).coerceAtLeast(0.8f)
                    if (style?.border != 0) {
                        drawRoundRect(
                            color = p.textPrimary.copy(alpha = 0.35f),
                            topLeft = Offset(left, top),
                            size = Size(blockW, blockH),
                            cornerRadius = CornerRadius(cornerPx, cornerPx),
                            style = Stroke(borderPx),
                        )
                    }
                } else {
                    // No card in the canvas either; a hairline keeps the text node
                    // findable in a 200 px overview.
                    drawLine(
                        color = p.textPrimary.copy(alpha = 0.45f),
                        start = Offset(left + 1f, top + blockH - 1f),
                        end = Offset(left + blockW - 1f, top + blockH - 1f),
                        strokeWidth = 0.8f,
                    )
                }

                // D6: draw the same image rectangle the card shows, so the minimap is
                // a real overview rather than a row of coloured blocks. The preview is
                // a cached 192 px JPEG — a full decode here would run every frame.
                val image = node?.image
                var imageBottomWorld = 0f
                if (image != null) {
                    val maxWidthDp = (
                        (box.width - LayoutConfig.PAD_X * 2f * density) / density
                        ).coerceAtLeast(1f)
                    val (imageW, imageH) = MindLayout.imageSizeDp(image, density, maxWidthDp)
                    val wPx = imageW * density
                    val hPx = imageH * density
                    val left = ox + (box.left + (box.width - wPx) / 2f) * s
                    val top = oy + (box.top + LayoutConfig.PAD_Y * density) * s
                    val dstW = (wPx * s).coerceAtLeast(1f)
                    val dstH = (hPx * s).coerceAtLeast(1f)
                    imageBottomWorld = box.top + LayoutConfig.PAD_Y * density + hPx
                    val bitmap = thumbs[image.file]
                    if (bitmap != null) {
                        drawImage(
                            image = bitmap,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(bitmap.width, bitmap.height),
                            dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                            dstSize = IntSize(
                                dstW.roundToInt().coerceAtLeast(1),
                                dstH.roundToInt().coerceAtLeast(1),
                            ),
                        )
                    } else {
                        drawRoundRect(
                            color = p.textPrimary.copy(alpha = 0.18f),
                            topLeft = Offset(left, top),
                            size = Size(dstW, dstH),
                            cornerRadius = CornerRadius(1f, 1f),
                        )
                    }
                }

                // 1.3.57: real label text, scaled by the same fit factor as the boxes.
                // At 168×116 dp it is texture, but it keeps the overview honest.
                val contentLeftWorld = box.left + LayoutConfig.PAD_X * density
                val contentRightWorld = box.right - LayoutConfig.PAD_X * density
                val contentTopWorld = box.top + LayoutConfig.PAD_Y * density
                val contentBottomWorld = box.bottom - LayoutConfig.PAD_Y * density
                val text = labels[box.id]
                var textBottomWorld = 0f
                var textDrawn = false
                if (text != null && showText &&
                    box.height * s >= 1.5f && box.width * s >= 6f
                ) {
                    val textTopWorld = if (image != null) {
                        imageBottomWorld + LayoutConfig.IMAGE_GAP * density
                    } else {
                        contentTopWorld
                    }
                    val textWidth = contentRightWorld - contentLeftWorld
                    val textX = contentLeftWorld +
                        alignOffset(style?.align ?: 1, textWidth, text.size.width.toFloat())
                    val screenLeft = ox + contentLeftWorld * s
                    val screenRight = ox + contentRightWorld * s
                    val screenTop = oy + textTopWorld * s
                    val screenBottom = oy + contentBottomWorld * s
                    if (screenBottom > screenTop && screenRight > screenLeft) {
                        clipRect(screenLeft, screenTop, screenRight, screenBottom) {
                            withTransform({
                                translate(ox, oy)
                                scale(s, s, pivot = Offset.Zero)
                            }) {
                                drawText(text, topLeft = Offset(textX, textTopWorld))
                            }
                        }
                        textBottomWorld = textTopWorld + text.size.height
                        textDrawn = true
                    }
                }

                val table = node?.table
                if (table != null) {
                    val contentLeft = ox + contentLeftWorld * s
                    val contentRight = ox + contentRightWorld * s
                    val contentBottom = oy + contentBottomWorld * s
                    val tableTopWorld = when {
                        textDrawn -> textBottomWorld + GlassTokens.Space.s.value * density
                        image != null -> imageBottomWorld + GlassTokens.Space.s.value * density
                        else -> contentTopWorld
                    }
                    drawMiniTable(
                        table,
                        contentLeft,
                        oy + tableTopWorld * s,
                        contentRight,
                        contentBottom,
                    )
                }
            }

            // Current viewport, in world coordinates. Clamped to the card: when the
            // view is larger than the whole map (fit), the frame would otherwise sit
            // outside the card and be invisible — it now hugs the edge instead.
            if (viewport.width > 0 && viewport.height > 0) {
                val z = scale()
                val o = offset()
                val frame = Rect(
                    left = ox + (-o.x / z) * s,
                    top = oy + (-o.y / z) * s,
                    right = ox + (-o.x / z + viewport.width / z) * s,
                    bottom = oy + (-o.y / z + viewport.height / z) * s,
                )
                val visible = frame.intersect(Rect(0f, 0f, size.width, size.height))
                if (!visible.isEmpty) {
                    drawRoundRect(
                        color = p.accent,
                        topLeft = Offset(visible.left, visible.top),
                        size = Size(visible.width, visible.height),
                        cornerRadius = CornerRadius(2f, 2f),
                        style = Stroke(width = 1.5f),
                    )
                }
            }
        }

        // Cancel without jumping.
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp)
                .size(22.dp)
                .clip(CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "关闭小地图",
                    onClick = onClose,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = null,
                tint = p.textTertiary,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

/** A released card settling: world position it was let go at, and its new slot. */
