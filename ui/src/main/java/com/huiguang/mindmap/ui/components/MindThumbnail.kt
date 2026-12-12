package com.huiguang.mindmap.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.domain.LayoutConfig
import com.huiguang.mindmap.domain.MindLayout
import com.huiguang.mindmap.domain.MindNode
import com.huiguang.mindmap.domain.MindTree
import com.huiguang.mindmap.domain.NodeBox
import com.huiguang.mindmap.domain.NodeImage
import com.huiguang.mindmap.domain.NodeShape
import com.huiguang.mindmap.domain.NodeStyle
import com.huiguang.mindmap.domain.NodeTable
import com.huiguang.mindmap.domain.Structure
import com.huiguang.mindmap.ui.editor.labelString
import com.huiguang.mindmap.ui.editor.textStyleFor
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalChePalette
import com.huiguang.mindmap.ui.theme.NodeFontSize
import kotlin.math.roundToInt

/**
 * Miniature of a **real** tree: the same `MindLayout`, text style, wrapping, card
 * fill/shape/border and table geometry the canvas uses, scaled to fit.
 *
 * 1.3.55 (user 2026-12-09 00:36): the preview used to draw a fixed 8 px label, which
 * did not look like the real card text (different size/weight and often truncated).
 * Now every node is measured with `textStyleFor()` at **density 1** and drawn with the
 * same `MindLayout` scale factor, so the preview is a proportional copy of the canvas:
 * full label, same wrapping, same weight/alignment, same table size.
 *
 * 1.3.56 (user 2026-12-09 00:47): node fill / shape / corner / border come from
 * `NodeStyle` too — a capsule, a coloured card or a text-only node looks the same in
 * the preview as on the canvas (the old preview tinted every node with the accent).
 *
 * Text layout is measured once per tree in composition; a screenful of previews does
 * not run full-size text layout every frame.
 */
@Composable
fun MindThumbnail(
    root: MindNode,
    color: Color,
    modifier: Modifier = Modifier,
    /**
     * Cap for the fit scale. A one-node tree would otherwise blow up to fill the
     * whole card and read as a solid colour block instead of a map. Library cards
     * pass a low cap; the template picker can keep filling.
     */
    maxScale: Float = Float.MAX_VALUE,
    /** Same 结构 as the document, so a card can never preview a different shape. */
    structure: Structure = Structure.MIND,
    /**
     * D6 (1.3.52): document id for the node-image previews. Empty means "no images"
     * (template pickers), which is why it defaults instead of being required.
     */
    docId: String = "",
) {
    val palette = LocalChePalette.current
    val imageFiles = remember(root) { nodeImageFiles(root) }
    val thumbs = rememberNodeThumbs(docId, imageFiles)

    // World units are density-1 px. Measuring with Density(1f) makes the labels the
    // same size as the real cards (18sp root / 15sp node) before the one fit scale.
    val fontResolver = LocalFontFamilyResolver.current
    val layoutDirection = LocalLayoutDirection.current
    val measurer = remember(fontResolver, layoutDirection) {
        TextMeasurer(fontResolver, Density(1f), layoutDirection)
    }
    val fontScale = NodeFontSize.of(AppearancePrefs.nodeFontSize).scale

    val labels = remember(root, palette, fontScale, measurer) {
        val out = HashMap<String, TextLayoutResult>()
        fun walk(node: MindNode) {
            if (node.text.isNotEmpty()) {
                val maxWidth = if (node.style.widthDp > 0) {
                    (node.style.widthDp - LayoutConfig.PAD_X * 2f).coerceAtLeast(1f)
                } else {
                    LayoutConfig.MAX_TEXT_W
                }
                val base = textStyleFor(
                    style = node.style,
                    color = node.style.textArgb?.let { Color(it) }
                        ?: GlassTokens.swatch(node.style.textColor)
                        ?: palette.textPrimary,
                    isRoot = node.id == root.id,
                    fontScale = fontScale,
                )
                // Same merge as `NodeCard`: the 下划线 shape adds an underline without
                // dropping the toolbar's own decoration.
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
                out[node.id] = measurer.measure(
                    text = labelString(node.text, node.spans),
                    style = styled,
                    constraints = Constraints(maxWidth = maxWidth.toInt().coerceAtLeast(1)),
                )
            }
            node.children.forEach(::walk)
        }
        walk(root)
        out
    }

    val boxes = remember(root, structure, labels) {
        MindLayout.layout(root, density = 1f, structure = structure) { node, maxWidth ->
            val text = labels[node.id]
            var width = text?.size?.width?.toFloat() ?: 0f
            var height = text?.size?.height?.toFloat() ?: 0f
            node.image?.let { image ->
                val (imageW, imageH) = MindLayout.imageSizeDp(image, 1f, maxWidth)
                width = maxOf(width, imageW)
                if (height > 0f) height += LayoutConfig.IMAGE_GAP
                height += imageH
            }
            node.table?.let { table ->
                val tableW = table.colCount * LayoutConfig.CELL_WIDTH
                val tableH = table.rowCount * LayoutConfig.TABLE_ROW_H
                width = maxOf(width, tableW)
                if (height > 0f) height += GlassTokens.Space.s.value
                height += tableH
            }
            width to height
        }
    }

    Canvas(modifier = modifier.padding(10.dp)) {
        val bounds = MindLayout.bounds(boxes.values) ?: return@Canvas
        val w = (bounds[2] - bounds[0]).coerceAtLeast(1f)
        val h = (bounds[3] - bounds[1]).coerceAtLeast(1f)
        val pad = 4f
        val s = minOf((size.width - pad * 2) / w, (size.height - pad * 2) / h, maxScale)
        val ox = (size.width - w * s) / 2f - bounds[0] * s
        val oy = (size.height - h * s) / 2f - bounds[1] * s
        fun x(v: Float) = v * s + ox
        fun y(v: Float) = v * s + oy

        /** Where the image sits inside a card, in world units (same as `NodeCard`). */
        fun imageRect(box: NodeBox, image: NodeImage): Rect {
            val maxW = (box.width - LayoutConfig.PAD_X * 2f).coerceAtLeast(1f)
            val (imageW, imageH) = MindLayout.imageSizeDp(image, 1f, maxW)
            val left = box.left + (box.width - imageW) / 2f
            return Rect(
                left = left,
                top = box.top + LayoutConfig.PAD_Y,
                right = left + imageW,
                bottom = box.top + LayoutConfig.PAD_Y + imageH,
            )
        }

        /** Horizontal offset for a label inside the content box (`style.align`). */
        fun alignOffset(align: Int, available: Float, width: Float): Float = when (align) {
            0 -> 0f
            2 -> (available - width).coerceAtLeast(0f)
            else -> (available - width).coerceAtLeast(0f) / 2f
        }

        /** A real table grid: header tint + row/column lines, no cell text. */
        fun drawMiniTable(
            table: NodeTable,
            box: NodeBox,
            topWorld: Float,
        ) {
            val tableW = table.colCount * LayoutConfig.CELL_WIDTH
            val tableH = table.rowCount * LayoutConfig.TABLE_ROW_H
            val leftWorld = box.left + (box.width - tableW) / 2f
            val left = x(leftWorld)
            val top = y(topWorld)
            val right = x(leftWorld + tableW)
            val bottom = y(topWorld + tableH)
            if (right - left < 6f || bottom - top < 6f) return
            val rowH = (bottom - top) / table.rowCount
            val colW = (right - left) / table.colCount
            if (rowH < 1.5f || colW < 1.5f) return
            drawRect(
                color = palette.selectedPill,
                topLeft = Offset(left, top),
                size = Size(right - left, rowH),
            )
            val grid = palette.textPrimary.copy(alpha = 0.45f)
            for (r in 0..table.rowCount) {
                val lineY = top + r * rowH
                drawLine(grid, Offset(left, lineY), Offset(right, lineY), strokeWidth = 0.7f)
            }
            for (c in 0..table.colCount) {
                val lineX = left + c * colW
                drawLine(grid, Offset(lineX, top), Offset(lineX, bottom), strokeWidth = 0.7f)
            }
        }

        val line = color.copy(alpha = 0.30f)
        boxes.values.forEach { box ->
            val parentId = MindTree.findParent(root, box.id)?.id ?: return@forEach
            val parent = boxes[parentId] ?: return@forEach
            // Org/tree/time axis run downwards; only the mind map connects side to side.
            val start = if (structure == Structure.MIND) {
                Offset(x(parent.right), y(parent.centerY))
            } else {
                Offset(x(parent.centerX), y(parent.bottom))
            }
            val end = if (structure == Structure.MIND) {
                Offset(x(box.left), y(box.centerY))
            } else {
                Offset(x(box.centerX), y(box.top))
            }
            drawLine(color = line, start = start, end = end, strokeWidth = 1f)
        }

        boxes.values.forEach { box ->
            val node = MindTree.find(root, box.id)
            val style = node?.style ?: NodeStyle()
            val isRoot = box.id == root.id
            val isTextLike = style.shape == NodeShape.TEXT || style.shape == NodeShape.UNDERLINE
            val blockW = box.width * s
            val blockH = box.height * s

            // 1.3.56: the preview uses the **real card style**, not one accent tint:
            // fill/shape/corner/border come from `NodeStyle`, exactly like `NodeCard`.
            if (!isTextLike) {
                val fill = style.fillArgb?.let { Color(it) }
                    ?: GlassTokens.swatch(style.fill)
                    ?: palette.cardSurface
                val cornerWorld = when {
                    style.shape == NodeShape.CAPSULE -> box.height / 2f
                    style.corner == 0 -> 8f
                    style.corner == 1 -> 18f
                    style.corner == 2 -> 28f
                    isRoot -> GlassTokens.Radius.card.value
                    else -> GlassTokens.Radius.node.value
                }
                val cornerPx = cornerWorld * s
                drawRoundRect(
                    color = fill,
                    topLeft = Offset(x(box.left), y(box.top)),
                    size = Size(blockW, blockH),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                )
                val borderPx = (when (style.border) {
                    0 -> 0f
                    2 -> 2f
                    else -> 1f
                }) * s
                if (borderPx > 0f) {
                    drawRoundRect(
                        color = palette.textPrimary.copy(alpha = 0.12f),
                        topLeft = Offset(x(box.left), y(box.top)),
                        size = Size(blockW, blockH),
                        cornerRadius = CornerRadius(cornerPx, cornerPx),
                        style = Stroke(borderPx),
                    )
                }
            }

            val image = node?.image
            val picture = image?.let { imageRect(box, it) }
            if (image != null && picture != null) {
                val dstLeft = x(picture.left)
                val dstTop = y(picture.top)
                val dstW = (picture.width * s).coerceAtLeast(1f)
                val dstH = (picture.height * s).coerceAtLeast(1f)
                val bitmap = thumbs[image.file]
                if (bitmap != null) {
                    drawImage(
                        image = bitmap,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(bitmap.width, bitmap.height),
                        dstOffset = IntOffset(dstLeft.roundToInt(), dstTop.roundToInt()),
                        dstSize = IntSize(
                            dstW.roundToInt().coerceAtLeast(1),
                            dstH.roundToInt().coerceAtLeast(1),
                        ),
                    )
                } else {
                    drawRoundRect(
                        color = color.copy(alpha = 0.22f),
                        topLeft = Offset(dstLeft, dstTop),
                        size = Size(dstW, dstH),
                        cornerRadius = CornerRadius(1.5f, 1.5f),
                    )
                }
            }

            // Draw the **real** label layout, scaled by the same fit factor as the
            // boxes: same text, same wrapping, same weight/size as the canvas card.
            val text = labels[box.id]
            val contentLeft = box.left + LayoutConfig.PAD_X
            val contentTop = box.top + LayoutConfig.PAD_Y
            val contentW = (box.width - LayoutConfig.PAD_X * 2f).coerceAtLeast(1f)
            val textTop = picture?.let { it.bottom + LayoutConfig.IMAGE_GAP } ?: contentTop
            if (text != null) {
                val textX = contentLeft + alignOffset(node?.style?.align ?: 1, contentW, text.size.width.toFloat())
                val screenLeft = x(contentLeft)
                val screenRight = x(box.right - LayoutConfig.PAD_X)
                val screenTop = y(textTop)
                val screenBottom = y(box.bottom - LayoutConfig.PAD_Y)
                if (screenBottom > screenTop && screenRight > screenLeft) {
                    clipRect(screenLeft, screenTop, screenRight, screenBottom) {
                        withTransform({
                            translate(ox, oy)
                            scale(s, s, pivot = Offset.Zero)
                        }) {
                            drawText(text, topLeft = Offset(textX, textTop))
                        }
                    }
                }
            }

            val table = node?.table
            if (table != null) {
                val tableTopWorld = text?.let {
                    textTop + it.size.height + GlassTokens.Space.s.value
                } ?: picture?.let { it.bottom + GlassTokens.Space.s.value } ?: contentTop
                drawMiniTable(table, box, tableTopWorld)
            }
        }

        // A one-node document is a real, empty map. A plain blue rectangle reads
        // like a placeholder, so put a tiny "+" in the card: "one node, add branches".
        if (root.children.isEmpty()) {
            val only = boxes[root.id] ?: return@Canvas
            val cx = x(only.right) - 8f
            val cy = y(only.top) + 8f
            val arm = 4f
            val plus = Color.White.copy(alpha = 0.9f)
            drawLine(plus, Offset(cx - arm, cy), Offset(cx + arm, cy), strokeWidth = 1.6f)
            drawLine(plus, Offset(cx, cy - arm), Offset(cx, cy + arm), strokeWidth = 1.6f)
        }
    }
}
