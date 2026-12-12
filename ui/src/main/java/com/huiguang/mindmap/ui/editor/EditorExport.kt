package com.huiguang.mindmap.ui.editor

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.huiguang.mindmap.domain.LayoutConfig
import com.huiguang.mindmap.domain.MindLayout
import com.huiguang.mindmap.domain.MindNode
import com.huiguang.mindmap.domain.MindTree
import com.huiguang.mindmap.domain.NodeBox
import com.huiguang.mindmap.domain.NodeImage
import com.huiguang.mindmap.domain.NodeShape
import com.huiguang.mindmap.domain.NodeStyle
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.CanvasPattern
import com.huiguang.mindmap.ui.theme.ChePalette
import com.huiguang.mindmap.ui.theme.ConnectorStyle
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.drawPaperBackground
import com.huiguang.mindmap.util.AppPlatform
import kotlin.math.hypot

/**
 * Raw pixels of an export render. Kept as an `IntArray` on purpose: the UI module
 * may not touch `android.graphics.Bitmap`, and `:platform-android` can rebuild a
 * Bitmap (PNG) or a PDF page from it.
 */
data class ExportImage(val width: Int, val height: Int, val argb: IntArray)

/**
 * P5-4 offscreen renderer. It draws the **whole tree**, not the current viewport:
 * same `MindLayout` boxes as the canvas, same node styles, same connector geometry,
 * plus the mesh background (so the export keeps the theme's colour).
 *
 * Not a screenshot: the canvas' glass/veil belongs to the live composition and
 * cannot be captured off-screen. Cards use the palette surface + hairline, which is
 * exactly what `GlassSurface(FADE)` renders on the canvas anyway.
 */
object MindMapExport {

    /** Longest output edge. Beyond this the Bitmap + pixel buffer can OOM a 100-node map. */
    private const val MAX_SIDE = 3200

    /** Breathing room around the content, in dp at the source density. */
    private const val PAD_DP = 36f

    /**
     * D6 (1.3.53): decodes every node image in [tree] for an export, keyed by node id.
     *
     * `:platform` only hands back JPEG bytes; `:ui` decodes them with Compose, exactly
     * like the canvas card does. The export renderer runs synchronously on the caller
     * (an explicit user action), so this blocks too — one decode per image, never per
     * frame. Missing files are simply absent from the map and draw as placeholders.
     */
    fun loadNodeImages(tree: MindNode, docId: String): Map<String, ImageBitmap> {
        if (docId.isEmpty()) return emptyMap()
        val out = HashMap<String, ImageBitmap>()
        fun walk(node: MindNode) {
            node.image?.let { image ->
                AppPlatform.current.loadNodeImage(docId, image.file)?.let { bytes ->
                    runCatching { bytes.decodeToImageBitmap() }.getOrNull()
                        ?.let { out[node.id] = it }
                }
            }
            node.children.forEach(::walk)
        }
        walk(tree)
        return out
    }

    fun render(
        root: MindNode,
        boxes: Map<String, NodeBox>,
        palette: ChePalette,
        measurer: TextMeasurer,
        density: Float,
        fontScale: Float,
        connectorStyle: ConnectorStyle,
        structure: com.huiguang.mindmap.domain.Structure = com.huiguang.mindmap.domain.Structure.MIND,
        pattern: CanvasPattern = CanvasPattern.SOLID,
        paperArgb: Int? = null,
        backgroundStrength: Float = 1f,
        /** A2: breathing room around the map, in dp (12 tight / 36 normal / 64 wide). */
        marginDp: Float = PAD_DP,
        /** A2: false = plain white sheet, no paper tint and no dot/grid texture. */
        withPaper: Boolean = true,
        /**
         * D1: the signature printed all over the sheet. Null/blank = none.
         * The caller decides between the nickname and the map title; this renderer
         * only draws (the same pixels feed both PNG and PDF).
         */
        watermark: String? = null,
        /** 1.3.45: the local-card avatar, circle-cropped next to every name. */
        watermarkAvatar: ImageBitmap? = null,
        /** D1: watermark size, in percent of the output's short side (4–16). */
        watermarkPercent: Int = AppearancePrefs.DEFAULT_WATERMARK_PERCENT,
        /**
         * D6 (1.3.53): decoded node images keyed by node id. Empty = none (old callers,
         * or a document without images). The canvas and the exporter share
         * [MindLayout.imageSizeDp], so the image lands exactly where the card shows it.
         */
        imageBitmaps: Map<String, ImageBitmap> = emptyMap(),
    ): ExportImage? {
        val bounds = MindLayout.bounds(boxes.values) ?: return null
        val contentW = (bounds[2] - bounds[0]).coerceAtLeast(1f)
        val contentH = (bounds[3] - bounds[1]).coerceAtLeast(1f)
        val pad = marginDp * density
        val rawW = contentW + pad * 2f
        val rawH = contentH + pad * 2f
        val renderScale = minOf(1f, MAX_SIDE / rawW, MAX_SIDE / rawH)
        val outW = (rawW * renderScale).toInt().coerceAtLeast(1)
        val outH = (rawH * renderScale).toInt().coerceAtLeast(1)

        val image = ImageBitmap(outW, outH)
        val canvas = Canvas(image)
        CanvasDrawScope().draw(
            density = Density(1f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = canvas,
            size = Size(outW.toFloat(), outH.toFloat()),
        ) {
            // Export background: always white unless the user picked a colour —
            // in dark mode the on-screen paper is black, but a black PNG/PDF is
            // useless to print or paste, so the export stays light.
            if (withPaper) {
                drawPaperBackground(
                    paper = Color(AppearancePrefs.exportBackgroundColor(paperArgb)),
                    pattern = pattern,
                )
            } else {
                // "不含背景": a clean white sheet for pasting into docs/slides.
                drawRect(Color.White)
            }
            // D1 (v2, 用户 2026-12-08 22:40): WPS 那种全屏斜向大水印 —— 画在画纸上、
            // 卡片之下，所以只在导出的 PNG/PDF 里看得到，也不会盖住任何文字。
            if (!watermark.isNullOrBlank()) {
                drawTiledWatermark(
                    text = watermark,
                    avatar = watermarkAvatar,
                    percent = watermarkPercent,
                    paper = if (withPaper) {
                        Color(AppearancePrefs.exportBackgroundColor(paperArgb))
                    } else {
                        Color.White
                    },
                    measurer = measurer,
                )
            }
            // World px -> output px: scale, then shift the content bounds to the padding.
            withTransform({
                scale(renderScale, renderScale, pivot = Offset.Zero)
                translate(-bounds[0] + pad, -bounds[1] + pad)
            }) {
                boxes.values.forEach { box ->
                    val parentId = MindTree.findParent(root, box.id)?.id ?: return@forEach
                    val parent = boxes[parentId] ?: return@forEach
                    drawConnector(parent, box, palette.accent.copy(alpha = 0.45f), connectorStyle, structure)
                }
                boxes.values.forEach { box ->
                    val node = MindTree.find(root, box.id) ?: return@forEach
                    drawNode(root, node, box, palette, measurer, density, fontScale, imageBitmaps)
                }
            }
        }

        val argb = IntArray(outW * outH)
        image.readPixels(argb)
        return ExportImage(outW, outH, argb)
    }

    /**
     * A2 batch export: lay out and render one stored document without an editor.
     * Same styles/connectors/paper as the canvas; the measure callback mirrors the
     * editor's (title + table) so the offscreen card sizes match what the user sees.
     */
    fun renderStored(
        title: String,
        tree: MindNode,
        structure: com.huiguang.mindmap.domain.Structure,
        pattern: CanvasPattern,
        paperArgb: Int?,
        palette: ChePalette,
        measurer: TextMeasurer,
        density: Float,
        fontScale: Float,
        connectorStyle: ConnectorStyle,
        /** D1: same signature as [render]; null = no watermark. */
        watermark: String? = null,
        /** 1.3.45: avatars ride along with the watermark, same as the editor's export. */
        watermarkAvatar: ImageBitmap? = null,
        watermarkPercent: Int = AppearancePrefs.DEFAULT_WATERMARK_PERCENT,
        /** D6 (1.3.53): needed to find the document's node images for the page. */
        docId: String = "",
    ): ExportImage? {
        val imageBitmaps = loadNodeImages(tree, docId)
        val boxes = MindLayout.layout(tree, density = density, structure = structure) { node, maxWidth ->
            var w = 0f
            var h = 0f
            // Same rule as the editor's `measureContent`: an empty label contributes
            // nothing (an image-only node must not get a blank text line).
            if (node.text.isNotEmpty()) {
                val run = measurer.measure(
                    text = node.text,
                    style = textStyleFor(node.style, Color.Unspecified, node.id == tree.id, fontScale),
                    constraints = Constraints(maxWidth = maxWidth.toInt().coerceAtLeast(1)),
                )
                w = run.size.width.toFloat()
                h = run.size.height.toFloat()
            }
            // D6: mirror the editor's measure (image above, table below) so the batch
            // PDF page matches the canvas card exactly.
            node.image?.let { image ->
                val (imageW, imageH) = MindLayout.imageSizeDp(image, density, maxWidth / density)
                w = maxOf(w, imageW * density)
                if (h > 0f) h += LayoutConfig.IMAGE_GAP * density
                h += imageH * density
            }
            val table = node.table
            if (table != null) {
                val tableW = table.colCount * LayoutConfig.CELL_WIDTH * density
                val tableH = table.rowCount * LayoutConfig.TABLE_ROW_H * density
                w = maxOf(w, tableW)
                if (h > 0f) h += GlassTokens.Space.s.value * density
                h += tableH
            }
            w to h
        }
        return render(
            root = tree,
            boxes = boxes,
            palette = palette,
            measurer = measurer,
            density = density,
            fontScale = fontScale,
            connectorStyle = connectorStyle,
            structure = structure,
            pattern = pattern,
            paperArgb = paperArgb,
            watermark = watermark,
            watermarkAvatar = watermarkAvatar,
            watermarkPercent = watermarkPercent,
            imageBitmaps = imageBitmaps,
        )
    }

    /**
     * D1 (v2): WPS 那种**全屏斜向大水印**。整张纸铺满 −30° 的大字（8% 透明），
     * 画在画纸之上、卡片之下 —— 所以只有导出的 PNG/PDF 里看得到，编辑器里没有，
     * 也不会盖住任何节点文字。
     *
     * 1.3.45：每个"印章"= 圆形头像 + 昵称。字号 = `短边 × percent%`（设置里 4–16，默认 8），
     * 头像直径 = 1.25 字号；列距 = 印章宽 + 1.9 字号、行距 = 印章高 + 2.1 字号，
     * 旋转后按对角线长度铺，保证四周角落也盖到。深色画纸自动换白字。
     */
    private fun DrawScope.drawTiledWatermark(
        text: String,
        avatar: ImageBitmap?,
        percent: Int,
        paper: Color,
        measurer: TextMeasurer,
    ) {
        val w = size.width
        val h = size.height
        val fontSizePx = (minOf(w, h) * percent / 100f).coerceIn(12f, 320f)
        val ink = if (paper.luminance() < 0.5f) Color.White else Color.Black
        val layout = measurer.measure(
            text = text,
            style = TextStyle(
                color = ink.copy(alpha = 0.12f),
                fontSize = fontSizePx.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp,
            ),
            maxLines = 1,
            overflow = TextOverflow.Clip,
        )
        val textW = layout.size.width.toFloat()
        val textH = layout.size.height.toFloat()
        val avatarD = if (avatar != null) fontSizePx * 1.35f else 0f
        val gap = if (avatar != null) fontSizePx * 0.25f else 0f
        val tileW = avatarD + gap + textW
        val tileH = maxOf(textH, avatarD)
        val stepX = tileW + fontSizePx * 1.6f
        val stepY = tileH + fontSizePx * 1.8f
        val centerX = w / 2f
        val centerY = h / 2f
        val half = hypot(w, h) / 2f
        // Centre the grid on the sheet: with the old "start at the corner" phase the
        // first avatar of every band always fell off-canvas, so the stamp looked
        // like text only even when an avatar was set.
        val cols = ((2f * half) / stepX).toInt().coerceAtLeast(1) + 1
        val rows = ((2f * half) / stepY).toInt().coerceAtLeast(1) + 1
        val startX = centerX - cols * stepX / 2f
        val startY = centerY - rows * stepY / 2f
        rotate(degrees = -30f, pivot = Offset(centerX, centerY)) {
            var y = startY
            repeat(rows) {
                var x = startX
                repeat(cols) {
                    if (avatar != null) {
                        drawRoundAvatar(
                            avatar = avatar,
                            left = x,
                            top = y + (tileH - avatarD) / 2f,
                            diameter = avatarD,
                        )
                    }
                    drawText(
                        layout,
                        topLeft = Offset(x + avatarD + gap, y + (tileH - textH) / 2f),
                    )
                    x += stepX
                }
                y += stepY
            }
        }
    }

    /**
     * 1.3.45: the avatar is circle-cropped (the stored JPEG is square) and drawn a
     * touch stronger than the name so a face is still recognisable at watermark
     * sizes; it is part of the same faded stamp, not a second layer.
     */
    private fun DrawScope.drawRoundAvatar(
        avatar: ImageBitmap,
        left: Float,
        top: Float,
        diameter: Float,
    ) {
        val oval = Path().apply { addOval(Rect(Offset(left, top), Size(diameter, diameter))) }
        clipPath(oval) {
            drawImage(
                image = avatar,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(avatar.width, avatar.height),
                dstOffset = IntOffset(left.toInt(), top.toInt()),
                dstSize = IntSize(diameter.toInt().coerceAtLeast(1), diameter.toInt().coerceAtLeast(1)),
                alpha = 0.16f,
                filterQuality = FilterQuality.Medium,
            )
        }
    }

    private fun DrawScope.drawNode(
        root: MindNode,
        node: MindNode,
        box: NodeBox,
        palette: ChePalette,
        measurer: TextMeasurer,
        density: Float,
        fontScale: Float,
        imageBitmaps: Map<String, ImageBitmap>,
    ) {
        val style = node.style
        val isRoot = node.id == root.id
        val isTextLike = style.shape == NodeShape.TEXT || style.shape == NodeShape.UNDERLINE
        val fill = style.fillArgb?.let { Color(it) } ?: GlassTokens.swatch(style.fill) ?: palette.cardSurface
        val textColor = style.textArgb?.let { Color(it) } ?: GlassTokens.swatch(style.textColor) ?: palette.textPrimary
        val cornerPx = cornerDp(style, isRoot, box, density) * density
        val topLeft = Offset(box.left, box.top)
        val size = Size(box.width, box.height)

        if (!isTextLike) {
            drawRoundRect(fill, topLeft, size, CornerRadius(cornerPx, cornerPx))
            val borderPx = when (style.border) {
                0 -> 0f
                2 -> 2f * density
                else -> 1f * density
            }
            if (borderPx > 0f) {
                drawRoundRect(
                    color = palette.textPrimary.copy(alpha = 0.12f),
                    topLeft = topLeft,
                    size = size,
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                    style = Stroke(width = borderPx),
                )
            }
        }

        val padX = LayoutConfig.PAD_X * density
        val padY = LayoutConfig.PAD_Y * density
        val contentLeft = box.left + padX
        val contentTop = box.top + padY
        val contentW = (box.width - padX * 2f).coerceAtLeast(1f)
        val titleStyle = textStyleFor(style, textColor, isRoot, fontScale).let {
            if (style.shape == NodeShape.UNDERLINE) {
                it.copy(textDecoration = TextDecoration.Underline)
            } else {
                it
            }
        }
        val title = if (node.text.isNotEmpty()) {
            measurer.measure(
                // D5: highlights are background spans — identical metrics, so the box
                // measured by MindLayout still matches what is painted.
                text = labelString(node.text, node.spans),
                style = titleStyle,
                constraints = Constraints(maxWidth = contentW.toInt().coerceAtLeast(1)),
            )
        } else {
            null
        }

        // D6 (1.3.53): image above the label, exactly where `NodeCard` paints it.
        // `imageRect` uses the same `imageSizeDp` + padding the canvas measured with.
        val picture = node.image?.let { imageRect(box, it, density) }
        if (picture != null) {
            drawNodeImage(
                bitmap = imageBitmaps[node.id],
                rect = picture,
                palette = palette,
                density = density,
            )
        }

        val table = node.table
        val titleH = title?.size?.height?.toFloat() ?: 0f
        if (picture == null) {
            if (table == null) {
                if (title != null) {
                    val x = contentLeft + alignOffset(style.align, contentW, title.size.width.toFloat())
                    val y = box.centerY - title.size.height / 2f
                    drawText(title, topLeft = Offset(x, y))
                }
            } else {
                if (title != null) {
                    val x = contentLeft + alignOffset(style.align, contentW, title.size.width.toFloat())
                    drawText(title, topLeft = Offset(x, contentTop))
                }
                drawTable(
                    table = table,
                    palette = palette,
                    measurer = measurer,
                    density = density,
                    box = box,
                    top = contentTop + titleH +
                        if (titleH > 0f) GlassTokens.Space.s.value * density else 0f,
                )
            }
        } else {
            // Image block: the title starts under the picture; a text-less node puts its
            // table directly under the picture (same gap the measure callback used).
            val titleTop = contentTop + picture.height +
                if (title == null) {
                    GlassTokens.Space.s.value * density
                } else {
                    LayoutConfig.IMAGE_GAP * density
                }
            if (table == null) {
                if (title != null) {
                    val x = contentLeft + alignOffset(style.align, contentW, title.size.width.toFloat())
                    drawText(title, topLeft = Offset(x, titleTop))
                }
            } else {
                if (title != null) {
                    val x = contentLeft + alignOffset(style.align, contentW, title.size.width.toFloat())
                    drawText(title, topLeft = Offset(x, titleTop))
                }
                drawTable(
                    table = table,
                    palette = palette,
                    measurer = measurer,
                    density = density,
                    box = box,
                    top = titleTop + titleH +
                        if (titleH > 0f) GlassTokens.Space.s.value * density else 0f,
                )
            }
        }

        // The underline shape draws its own line instead of a card.
        if (style.shape == NodeShape.UNDERLINE && title != null) {
            val x = contentLeft + alignOffset(style.align, contentW, title.size.width.toFloat())
            val y = if (picture == null && table == null) {
                box.centerY + title.size.height / 2f + 2f * density
            } else {
                // Image / table modes draw the title from the top, so the line follows it.
                val top = if (picture == null) contentTop else {
                    contentTop + picture.height + LayoutConfig.IMAGE_GAP * density
                }
                top + title.size.height + 2f * density
            }
            drawLine(
                color = textColor,
                start = Offset(x, y),
                end = Offset(x + title.size.width, y),
                strokeWidth = 1f * density,
            )
        }

        // Collapsed nodes keep the "+N" badge so the export does not look like a leaf.
        if (node.collapsed && node.children.isNotEmpty()) {
            val badge = GlassTokens.Size.collapsedBadge.value * density
            val center = Offset(box.right - 3f * density, box.bottom - 3f * density)
            drawCircle(palette.accent, radius = badge / 2f, center = center)
            val count = MindTree.descendantCount(node)
            val label = measurer.measure(
                text = "+$count",
                style = TextStyle(
                    color = palette.cardSurface,
                    fontSize = GlassTokens.Font.caption,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.sp,
                ),
                maxLines = 1,
            )
            drawText(
                label,
                topLeft = Offset(
                    center.x - label.size.width / 2f,
                    center.y - label.size.height / 2f,
                ),
            )
        }
    }

    /** D6: image rectangle inside a card, in world px — the same math `NodeCard` uses. */
    private fun imageRect(box: NodeBox, image: NodeImage, density: Float): Rect {
        val maxWidthDp = (
            (box.width - LayoutConfig.PAD_X * 2f * density) / density
            ).coerceAtLeast(1f)
        val (imageW, imageH) = MindLayout.imageSizeDp(image, density, maxWidthDp)
        val w = imageW * density
        val h = imageH * density
        val left = box.left + (box.width - w) / 2f
        val top = box.top + LayoutConfig.PAD_Y * density
        return Rect(left, top, left + w, top + h)
    }

    /** D6: paints one node image with the same rounded clip the card uses. */
    private fun DrawScope.drawNodeImage(
        bitmap: ImageBitmap?,
        rect: Rect,
        palette: ChePalette,
        density: Float,
    ) {
        val radius = GlassTokens.Radius.chip.value * density
        val path = Path().apply {
            addRoundRect(RoundRect(rect, CornerRadius(radius, radius)))
        }
        clipPath(path) {
            if (bitmap != null) {
                drawImage(
                    image = bitmap,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(bitmap.width, bitmap.height),
                    dstOffset = IntOffset(rect.left.toInt(), rect.top.toInt()),
                    dstSize = IntSize(
                        rect.width.toInt().coerceAtLeast(1),
                        rect.height.toInt().coerceAtLeast(1),
                    ),
                    filterQuality = FilterQuality.Medium,
                )
            } else {
                // Missing file (e.g. a .hgmind imported elsewhere): keep the slot.
                drawRect(palette.selectedPill, rect.topLeft, rect.size)
            }
        }
    }

    private fun DrawScope.drawTable(
        table: com.huiguang.mindmap.domain.NodeTable,
        palette: ChePalette,
        measurer: TextMeasurer,
        density: Float,
        box: NodeBox,
        top: Float,
    ) {
        val cellW = LayoutConfig.CELL_WIDTH * density
        val rowH = LayoutConfig.TABLE_ROW_H * density
        val tableW = table.colCount * cellW
        val left = box.left + (box.width - tableW) / 2f
        val padCell = LayoutConfig.CELL_PAD_X * density
        table.rows.forEachIndexed { r, cells ->
            cells.forEachIndexed { c, text ->
                val x = left + c * cellW
                val y = top + r * rowH
                if (r == 0) {
                    drawRect(palette.selectedPill, Offset(x, y), Size(cellW, rowH))
                }
                drawRect(
                    color = palette.barBorder,
                    topLeft = Offset(x, y),
                    size = Size(cellW, rowH),
                    style = Stroke(width = 1f * density),
                )
                if (text.isNotEmpty()) {
                    val style = (if (r == 0) tableHeaderCellStyle else tableCellStyle)
                        .copy(color = palette.textPrimary)
                    val layout = measurer.measure(
                        text = text,
                        style = style,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        constraints = Constraints(
                            maxWidth = (cellW - padCell * 2f).toInt().coerceAtLeast(1),
                        ),
                    )
                    drawText(
                        layout,
                        topLeft = Offset(
                            x + padCell,
                            y + (rowH - layout.size.height) / 2f,
                        ),
                    )
                }
            }
        }
    }

    private fun cornerDp(style: NodeStyle, isRoot: Boolean, box: NodeBox, density: Float): Float =
        when {
            style.shape == NodeShape.CAPSULE -> (box.height / density) / 2f
            style.corner == 0 -> 8f
            style.corner == 1 -> 18f
            style.corner == 2 -> 28f
            isRoot -> GlassTokens.Radius.card.value
            else -> GlassTokens.Radius.node.value
        }

    private fun alignOffset(align: Int, container: Float, text: Float): Float = when (align) {
        0 -> 0f
        2 -> (container - text).coerceAtLeast(0f)
        else -> ((container - text) / 2f).coerceAtLeast(0f)
    }

    private fun DrawScope.drawMesh(
        palette: ChePalette,
        width: Float,
        height: Float,
        strength: Float,
    ) {
        drawRect(palette.background)
        blob(palette.blobBlue, Offset(width * 0.15f, height * 0.10f), width * 0.9f, strength)
        blob(palette.blobTeal, Offset(width * 0.90f, height * 0.85f), width * 0.9f, strength)
        blob(palette.blobViolet, Offset(width * 0.55f, height * 0.65f), width * 0.9f, strength)
        drawRect(
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.03f),
                    Color.Transparent,
                    Color.White.copy(alpha = 0.02f),
                ),
                start = Offset.Zero,
                end = Offset(width, height * 0.6f),
            ),
        )
    }

    private fun DrawScope.blob(color: Color, center: Offset, radius: Float, strength: Float) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    color.copy(alpha = (color.alpha * strength).coerceIn(0f, 1f)),
                    Color.Transparent,
                ),
                center = center,
                radius = radius,
            ),
            radius = radius,
            center = center,
        )
    }
}
