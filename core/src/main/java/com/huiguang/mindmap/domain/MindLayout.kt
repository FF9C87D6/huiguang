package com.huiguang.mindmap.domain

import kotlin.random.Random
import kotlinx.serialization.Serializable

/** Which side of the root a level-1 branch grows to. */
@Serializable
enum class Side { AUTO, RIGHT, LEFT }

/** Corner treatment of a node card. */
@Serializable
enum class NodeShape { CARD, CAPSULE, TEXT, UNDERLINE }

/**
 * How the whole map is arranged on the canvas (幕布's 结构):
 *
 * - [MIND] root in the middle, level-1 branches alternate right/left (original).
 * - [TREE] indented tree: root top-left, each level steps right, siblings stack down.
 * - [ORG] organisation chart: root on top, children in a row below, bus connectors.
 * - [TIMELINE] horizontal spine: root at the left, level-1 cards run right along it,
 *   their branches hang downwards.
 *
 * It is a property of the **document**, not of one node, and only changes geometry —
 * node styles, text and the tree itself are untouched.
 */
@Serializable
enum class Structure { MIND, TREE, ORG, TIMELINE }

/**
 * Per-node look. Colours are **indices into the UI's swatch list**, not Color values,
 * so `domain/` stays free of Android types. `null` means "follow the theme".
 *
 * Shape / border / corner are pure decoration; `fontSize` / `fontWeight` / `align` do
 * change the measured size, so the layout's measure callback reads them.
 */
@Serializable
data class NodeStyle(
    val fill: Int? = null,
    val textColor: Int? = null,
    val shape: NodeShape = NodeShape.CARD,
    val border: Int = 1,
    val corner: Int? = null,
    val fontSize: Int = 1,
    val fontWeight: Int = 1,
    val align: Int = 1,
    /** Custom ARGB from the colour picker; wins over the palette index above. */
    val fillArgb: Int? = null,
    val textArgb: Int? = null,
    /**
     * Explicit card size in **dp**, set by dragging the resize handle. `0` = auto,
     * i.e. use the measured content size (the original behaviour). When set, the
     * layout uses it verbatim and the text wraps/clips inside it, so a node can be
     * made wider or taller than its label needs.
     */
    val widthDp: Int = 0,
    val heightDp: Int = 0,
    // 1.3.41 (文字工具栏): inline text styling, separate from the 纯文字/下划线 shapes.
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
)

/** A grid shown inside a node. Row-major cells; first row is the header. */
@Serializable
data class NodeTable(val rows: List<List<String>>) {
    val rowCount: Int get() = rows.size
    val colCount: Int get() = rows.firstOrNull()?.size ?: 0
}

/**
 * 1.3.48 (D5): a highlight over `[start, end)` of [MindNode.text]. Offsets are UTF-16
 * indices, exactly what `TextFieldValue.selection` and `AnnotatedString` use; `argb`
 * is the background colour. Empty list = no highlight, so old documents load as-is.
 */
@Serializable
data class TextSpan(val start: Int, val end: Int, val argb: Int)

/**
 * D6 (1.3.51): one image attached to a node.
 *
 * [file] is a **file name only** (e.g. `3f2a….jpg`) inside the document's private
 * `node-images/<docId>/` folder; the bytes never enter the tree, because the undo
 * stack keeps whole-tree snapshots (50 × decoded photos would be gigabytes).
 * [width] / [height] are the stored JPEG's pixel size, used to reserve space during
 * layout without loading the bitmap.
 */
@Serializable
data class NodeImage(val file: String, val width: Int, val height: Int)

@Serializable
data class MindNode(
    val id: String,
    val text: String,
    val children: List<MindNode> = emptyList(),
    val collapsed: Boolean = false,
    val side: Side = Side.AUTO,
    val style: NodeStyle = NodeStyle(),
    val table: NodeTable? = null,
    /** 1.3.48 (D5): character ranges painted with a background colour. */
    val spans: List<TextSpan> = emptyList(),
    /** D6 (1.3.51): image drawn above the label. Old documents load as null. */
    val image: NodeImage? = null,
)

/** A laid out node in world coordinates (px). */
data class NodeBox(
    val id: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val direction: Int,
    val branchIndex: Int,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

/**
 * Layout constants. **All values are dp** — [MindLayout.layout] converts them to
 * pixels with the caller's density.
 *
 * History: these used to be treated as raw pixels by the algorithm while the node
 * cards used the same numbers as `dp`, so at density 2.5 the text area was 2.5x
 * smaller than measured and every multi-line node got clipped. Keep the unit in
 * one place: dp here, px only inside [MindLayout].
 */
object LayoutConfig {
    const val GAP_X = 64f

    /**
     * Sibling gap. Deliberately larger than the old 16dp: a selected node shows a
     * 28dp "+" above and below (10dp away), so the gap must be at least
     * `nodeActionGap + nodeActionButton` or the button covers the next card's text.
     */
    const val GAP_Y = 44f
    const val ROOT_GAP_X = 96f
    const val PAD_X = 20f
    const val PAD_Y = 12f
    const val MIN_W = 88f
    const val MIN_H = 44f
    const val MAX_TEXT_W = 240f
    /** A node carrying a table may grow wider than a plain text node. */
    const val MAX_TABLE_W = 360f
    const val TABLE_ROW_H = 32f
    const val CELL_PAD_X = 10f
    /** Fixed column width: predictable size and a comfortably tappable cell. */
    const val CELL_WIDTH = 80f

    // --- 8.19-3 explicit node size (drag the bottom-right handle) -----------------
    /** Bounds for a hand-resized card; also what the drag converts a gesture to. */
    const val MIN_NODE_W = 56f
    const val MIN_NODE_H = 36f
    const val MAX_NODE_W = 480f
    const val MAX_NODE_H = 360f

    // --- D6 node image ------------------------------------------------------------
    /**
     * Display bounds of a node image, in **dp**. The image is scaled down to fit
     * both; a tall photo is capped by height so one picture cannot turn a card into
     * a column, and a wide screenshot cannot push the map past [MAX_TEXT_W].
     */
    const val IMAGE_MAX_W = 240f
    const val IMAGE_MAX_H = 180f
    /** Gap between the image and the label below it. */
    const val IMAGE_GAP = 8f

    // --- 结构 (structure) spacing -------------------------------------------------
    /** 树形图: how far each level steps right. */
    const val TREE_INDENT = 30f
    /** 树形图: vertical gap between a parent's bottom and its first child. */
    const val TREE_GAP_Y = 12f
    /** 组织结构图: horizontal gap between sibling columns. */
    const val ORG_GAP_X = 26f
    /** 组织结构图: vertical gap between levels. */
    const val ORG_GAP_Y = 48f
    /** 时间轴: gap between cards on the spine. */
    const val TL_GAP_X = 44f
    /** 时间轴: gap when a spine card's branches stack under it. */
    const val TL_GAP_Y = 14f
}

/**
 * Pure tree layout. No Android types: text is measured by the caller.
 *
 * Steps: measure -> subtree span (post-order) -> assign sides -> place.
 * Rules: root centred at origin; level-1 branches alternate right/left unless
 * explicitly sided; deep nodes inherit their branch direction; collapsed nodes
 * count as leaves.
 */
object MindLayout {

    /**
     * @param density dp -> px factor (Android `Density.density`). Passed in so this
     *                file stays pure Kotlin.
     * @param measure measure(node, maxWidthPx) -> (widthPx, heightPx): the node's
     *                **content** size, no padding. The caller must measure with the
     *                **same** style it draws with (size + weight), otherwise widths
     *                come out short and the last glyph gets clipped.
     */
    fun layout(
        root: MindNode,
        density: Float = 1f,
        structure: Structure = Structure.MIND,
        measure: (MindNode, Float) -> Pair<Float, Float>,
    ): Map<String, NodeBox> {
        val sizes = HashMap<String, Pair<Float, Float>>()
        measureNode(root, density, measure, sizes)
        return when (structure) {
            Structure.MIND -> layoutMind(root, density, sizes)
            Structure.TREE -> layoutTree(root, density, sizes)
            Structure.ORG -> layoutOrg(root, density, sizes)
            Structure.TIMELINE -> layoutTimeline(root, density, sizes)
        }
    }

    /**
     * Root centred, level-1 branches on the right.
     *
     * `Side.AUTO` means **no side of its own** — it grows to the right like a plain
     * outline. It used to alternate right/left, which put the 2nd/3rd new branch on
     * the left without being asked; a node only goes left when the user sets
     * [Side.LEFT] (the 分叉 template does exactly that).
     */
    private fun layoutMind(
        root: MindNode,
        density: Float,
        sizes: Map<String, Pair<Float, Float>>,
    ): Map<String, NodeBox> {
        val spans = HashMap<String, Float>()
        subtreeSpan(root, density, sizes, spans)

        val boxes = HashMap<String, NodeBox>()
        val rootSize = sizes.getValue(root.id)
        val rootW = rootSize.first
        val rootH = rootSize.second

        boxes[root.id] = NodeBox(
            id = root.id,
            left = -rootW / 2f,
            top = -rootH / 2f,
            right = rootW / 2f,
            bottom = rootH / 2f,
            direction = 1,
            branchIndex = -1,
        )

        // A collapsed root has no spans for its children (subtreeSpan stops there).
        // Placing them anyway looked up a missing key and crashed: "Key n1 is
        // missing in the map". Collapsing the root simply hides everything below it.
        if (root.collapsed) return boxes

        val rightChildren = ArrayList<Pair<MindNode, Int>>()
        val leftChildren = ArrayList<Pair<MindNode, Int>>()
        root.children.forEachIndexed { index, child ->
            when (child.side) {
                Side.RIGHT -> rightChildren.add(child to index)
                Side.LEFT -> leftChildren.add(child to index)
                Side.AUTO -> rightChildren.add(child to index)
            }
        }

        placeSide(
            children = rightChildren,
            dir = 1,
            anchorX = rootW / 2f + LayoutConfig.ROOT_GAP_X * density,
            density = density,
            sizes = sizes,
            spans = spans,
            boxes = boxes,
        )
        placeSide(
            children = leftChildren,
            dir = -1,
            anchorX = -rootW / 2f - LayoutConfig.ROOT_GAP_X * density,
            density = density,
            sizes = sizes,
            spans = spans,
            boxes = boxes,
        )
        return boxes
    }

    private fun measureNode(
        node: MindNode,
        density: Float,
        measure: (MindNode, Float) -> Pair<Float, Float>,
        out: HashMap<String, Pair<Float, Float>>,
    ) {
        val padX = LayoutConfig.PAD_X * density
        val padY = LayoutConfig.PAD_Y * density
        // Text metrics come back as integer pixels and are frequently a hair short
        // of the real advance width; without this the tail glyph wraps onto a
        // second line and gets clipped by the card. 1dp of slack is invisible.
        val slack = density
        val capW = if (node.table != null) LayoutConfig.MAX_TABLE_W else LayoutConfig.MAX_TEXT_W
        // 8.19-3: an explicitly sized node measures its label inside its own width,
        // so wrapping matches what the card shows. 0 = auto (measured content).
        val explicitW = node.style.widthDp.takeIf { it > 0 }?.toFloat()
        val explicitH = node.style.heightDp.takeIf { it > 0 }?.toFloat()
        val textMaxW = if (explicitW != null) {
            // Inside an explicit card the label may use the card's content width.
            (explicitW - LayoutConfig.PAD_X * 2f).coerceAtLeast(1f) * density
        } else {
            LayoutConfig.MAX_TEXT_W * density
        }
        val content = measure(node, textMaxW)
        val w = explicitW?.let { (it * density).coerceAtLeast(LayoutConfig.MIN_NODE_W * density) }
            ?: (content.first + padX * 2f + slack)
                .coerceAtLeast(LayoutConfig.MIN_W * density)
                .coerceAtMost((capW + LayoutConfig.PAD_X * 2f) * density + slack)
        val h = explicitH?.let { maxOf(it * density, LayoutConfig.MIN_NODE_H * density) }
            ?: maxOf(
                content.second + padY * 2f + slack,
                LayoutConfig.MIN_H * density,
            )
        out[node.id] = w to h
        node.children.forEach { measureNode(it, density, measure, out) }
    }

    private fun subtreeSpan(
        node: MindNode,
        density: Float,
        sizes: Map<String, Pair<Float, Float>>,
        spans: HashMap<String, Float>,
    ): Float {
        val self = sizes.getValue(node.id).second
        if (node.children.isEmpty() || node.collapsed) {
            spans[node.id] = self
            return self
        }
        var sum = 0f
        node.children.forEach { sum += subtreeSpan(it, density, sizes, spans) }
        sum += LayoutConfig.GAP_Y * density * (node.children.size - 1).coerceAtLeast(0)
        val span = maxOf(self, sum)
        spans[node.id] = span
        return span
    }

    private fun placeSide(
        children: List<Pair<MindNode, Int>>,
        dir: Int,
        anchorX: Float,
        density: Float,
        sizes: Map<String, Pair<Float, Float>>,
        spans: Map<String, Float>,
        boxes: HashMap<String, NodeBox>,
    ) {
        if (children.isEmpty()) return
        var total = 0f
        children.forEach { total += spans.getValue(it.first.id) }
        total += LayoutConfig.GAP_Y * density * (children.size - 1).coerceAtLeast(0)

        var cursor = -total / 2f
        children.forEach { (child, index) ->
            val span = spans.getValue(child.id)
            val centerY = cursor + span / 2f
            val size = sizes.getValue(child.id)
            val centerX = if (dir > 0) anchorX + size.first / 2f else anchorX - size.first / 2f
            place(child, centerX, centerY, dir, index, density, sizes, spans, boxes)
            cursor += span + LayoutConfig.GAP_Y * density
        }
    }

    private fun place(
        node: MindNode,
        centerX: Float,
        centerY: Float,
        dir: Int,
        branchIndex: Int,
        density: Float,
        sizes: Map<String, Pair<Float, Float>>,
        spans: Map<String, Float>,
        boxes: HashMap<String, NodeBox>,
    ) {
        val size = sizes.getValue(node.id)
        val box = NodeBox(
            id = node.id,
            left = centerX - size.first / 2f,
            top = centerY - size.second / 2f,
            right = centerX + size.first / 2f,
            bottom = centerY + size.second / 2f,
            direction = dir,
            branchIndex = branchIndex,
        )
        boxes[node.id] = box
        if (node.children.isEmpty() || node.collapsed) return

        var sum = 0f
        node.children.forEach { sum += spans.getValue(it.id) }
        sum += LayoutConfig.GAP_Y * density * (node.children.size - 1).coerceAtLeast(0)

        val childAnchorX = if (dir > 0) {
            box.right + LayoutConfig.GAP_X * density
        } else {
            box.left - LayoutConfig.GAP_X * density
        }

        var cursor = centerY - sum / 2f
        node.children.forEach { child ->
            val span = spans.getValue(child.id)
            val childCenterY = cursor + span / 2f
            val size2 = sizes.getValue(child.id)
            val childCenterX = if (dir > 0) {
                childAnchorX + size2.first / 2f
            } else {
                childAnchorX - size2.first / 2f
            }
            place(child, childCenterX, childCenterY, dir, branchIndex, density, sizes, spans, boxes)
            cursor += span + LayoutConfig.GAP_Y * density
        }
    }

    /**
     * 树形图: root at the top-left, each level steps right by [LayoutConfig.TREE_INDENT]
     * and siblings stack downwards. A parent sits at the top of its own block, so the
     * shape reads like an outline rather than a balanced map.
     */
    private fun layoutTree(
        root: MindNode,
        density: Float,
        sizes: Map<String, Pair<Float, Float>>,
    ): Map<String, NodeBox> {
        val indent = LayoutConfig.TREE_INDENT * density
        val gapY = LayoutConfig.TREE_GAP_Y * density
        val blockH = HashMap<String, Float>()

        fun block(node: MindNode): Float {
            val self = sizes.getValue(node.id).second
            val kids = if (node.collapsed) emptyList() else node.children
            val total = if (kids.isEmpty()) {
                self
            } else {
                var sum = 0f
                kids.forEach { sum += block(it) }
                sum += gapY * (kids.size - 1)
                self + gapY + sum
            }
            blockH[node.id] = total
            return total
        }
        block(root)

        val boxes = HashMap<String, NodeBox>()
        fun placeAt(node: MindNode, left: Float, top: Float, index: Int) {
            val (w, h) = sizes.getValue(node.id)
            boxes[node.id] = NodeBox(node.id, left, top, left + w, top + h, 1, index)
            val kids = if (node.collapsed) emptyList() else node.children
            var cursor = top + h + gapY
            kids.forEachIndexed { i, child ->
                placeAt(child, left + indent, cursor, i)
                cursor += blockH.getValue(child.id) + gapY
            }
        }
        placeAt(root, 0f, 0f, -1)
        return boxes
    }

    /**
     * 组织结构图: root on top, children side by side underneath, each level centred over
     * its own row. The connector is drawn as a bus (see `drawConnector`).
     */
    private fun layoutOrg(
        root: MindNode,
        density: Float,
        sizes: Map<String, Pair<Float, Float>>,
    ): Map<String, NodeBox> {
        val gapX = LayoutConfig.ORG_GAP_X * density
        val gapY = LayoutConfig.ORG_GAP_Y * density
        val blockW = HashMap<String, Float>()

        fun block(node: MindNode): Float {
            val self = sizes.getValue(node.id).first
            val kids = if (node.collapsed) emptyList() else node.children
            var sum = 0f
            kids.forEach { sum += block(it) }
            if (kids.isNotEmpty()) sum += gapX * (kids.size - 1)
            val total = maxOf(self, sum)
            blockW[node.id] = total
            return total
        }
        block(root)

        val boxes = HashMap<String, NodeBox>()
        fun placeAt(node: MindNode, centerX: Float, top: Float, index: Int) {
            val (w, h) = sizes.getValue(node.id)
            boxes[node.id] = NodeBox(
                node.id,
                centerX - w / 2f,
                top,
                centerX + w / 2f,
                top + h,
                1,
                index,
            )
            val kids = if (node.collapsed) emptyList() else node.children
            if (kids.isEmpty()) return
            var total = 0f
            kids.forEach { total += blockW.getValue(it.id) }
            total += gapX * (kids.size - 1)
            var cursor = centerX - total / 2f
            kids.forEachIndexed { i, child ->
                placeAt(child, cursor + blockW.getValue(child.id) / 2f, top + h + gapY, i)
                cursor += blockW.getValue(child.id) + gapX
            }
        }
        placeAt(root, 0f, 0f, -1)
        return boxes
    }

    /**
     * 时间轴: the root sits at the left and level-1 cards run to the right along one
     * horizontal spine; each card's descendants then stack downwards beneath it.
     */
    private fun layoutTimeline(
        root: MindNode,
        density: Float,
        sizes: Map<String, Pair<Float, Float>>,
    ): Map<String, NodeBox> {
        val gapX = LayoutConfig.TL_GAP_X * density
        val gapY = LayoutConfig.TL_GAP_Y * density

        /** Widest box in the whole (vertical) branch under [node]. */
        fun widthOf(node: MindNode): Float {
            val self = sizes.getValue(node.id).first
            val kids = if (node.collapsed) emptyList() else node.children
            var w = self
            kids.forEach { w = maxOf(w, widthOf(it)) }
            return w
        }

        /** Vertical extent of the branch under [node] (itself included). */
        val blockH = HashMap<String, Float>()
        fun heightOf(node: MindNode): Float {
            val self = sizes.getValue(node.id).second
            val kids = if (node.collapsed) emptyList() else node.children
            val total = if (kids.isEmpty()) {
                self
            } else {
                var sum = 0f
                kids.forEach { sum += heightOf(it) }
                sum += gapY * (kids.size - 1)
                self + gapY + sum
            }
            blockH[node.id] = total
            return total
        }
        heightOf(root)

        val boxes = HashMap<String, NodeBox>()
        fun placeColumn(node: MindNode, left: Float, top: Float, index: Int) {
            val (w, h) = sizes.getValue(node.id)
            boxes[node.id] = NodeBox(node.id, left, top, left + w, top + h, 1, index)
            val kids = if (node.collapsed) emptyList() else node.children
            var cursor = top + h + gapY
            kids.forEachIndexed { i, child ->
                placeColumn(child, left, cursor, i)
                cursor += blockH.getValue(child.id) + gapY
            }
        }

        val (rootW, rootH) = sizes.getValue(root.id)
        boxes[root.id] = NodeBox(root.id, 0f, -rootH / 2f, rootW, rootH / 2f, 1, -1)

        // Same guard as 思维导图: a collapsed root hides the spine (its children have
        // no blockW/blockH entries, so placing them would throw).
        if (root.collapsed) return boxes

        var cursor = rootW + gapX
        root.children.forEachIndexed { i, child ->
            val (childW, childH) = sizes.getValue(child.id)
            placeColumn(child, cursor, -childH / 2f, i)
            cursor += widthOf(child) + gapX
        }
        return boxes
    }

    /**
     * D6: on-canvas size of [image] in **dp**, for a canvas at [density].
     *
     * The stored JPEG's pixels are treated as screen pixels (the platform decoder
     * already applied EXIF and capped the longest side), so a 1280 px screenshot is
     * 640 dp wide at 2× and gets scaled down to [LayoutConfig.IMAGE_MAX_W]. Images are
     * never upscaled (`min(1f, …)`), so a small icon is not blown up into a blur.
     *
     * [maxWidthDp] shrinks the box further for a manually resized card. Both the
     * measuring callback and the card drawing use this one function, so the reserved
     * height and the painted height can never disagree.
     */
    fun imageSizeDp(
        image: NodeImage,
        density: Float,
        maxWidthDp: Float = LayoutConfig.MAX_TEXT_W,
    ): Pair<Float, Float> {
        val pxW = image.width.coerceAtLeast(1)
        val pxH = image.height.coerceAtLeast(1)
        val dens = density.coerceAtLeast(0.1f)
        val naturalW = pxW / dens
        val naturalH = pxH / dens
        val maxW = minOf(LayoutConfig.IMAGE_MAX_W, maxWidthDp).coerceAtLeast(1f)
        val scale = minOf(1f, maxW / naturalW, LayoutConfig.IMAGE_MAX_H / naturalH)
        return (naturalW * scale) to (naturalH * scale)
    }

    /** Union of all node boxes, or null when empty. */
    fun bounds(boxes: Collection<NodeBox>): FloatArray? {
        if (boxes.isEmpty()) return null
        var l = Float.MAX_VALUE
        var t = Float.MAX_VALUE
        var r = -Float.MAX_VALUE
        var b = -Float.MAX_VALUE
        boxes.forEach {
            l = minOf(l, it.left)
            t = minOf(t, it.top)
            r = maxOf(r, it.right)
            b = maxOf(b, it.bottom)
        }
        return floatArrayOf(l, t, r, b)
    }
}

/** Sample tree used until persistence lands in stage 05. */
object SampleDocs {
    fun songYuan(): MindNode = MindNode(
        id = "root",
        text = "宋元文学",
        children = listOf(
            MindNode(
                id = "li",
                text = "李清照",
                children = listOf(
                    MindNode(
                        id = "li-1",
                        text = "地位",
                        children = listOf(MindNode("li-1-1", "词压江南，文盖塞北")),
                    ),
                    MindNode(
                        id = "li-2",
                        text = "代表作品",
                        children = listOf(
                            MindNode("li-2-1", "《如梦令》《醉花阴》"),
                            MindNode("li-2-2", "《一剪梅》"),
                        ),
                    ),
                ),
            ),
            MindNode(
                id = "su",
                text = "苏轼",
                children = listOf(
                    MindNode("su-1", "豪放派代表"),
                    MindNode(
                        id = "su-2",
                        text = "代表作品",
                        children = listOf(MindNode("su-2-1", "《念奴娇·赤壁怀古》")),
                    ),
                ),
            ),
            MindNode(
                id = "xin",
                text = "辛弃疾",
                children = listOf(
                    MindNode("xin-1", "爱国词人"),
                    MindNode("xin-2", "《破阵子》"),
                ),
            ),
            MindNode(
                id = "yuan",
                text = "元曲",
                children = listOf(
                    MindNode("yuan-1", "关汉卿"),
                    MindNode("yuan-2", "马致远"),
                ),
            ),
        ),
    )

    /**
     * Compact sample tree: root + [branches] as (label, leaves). The library cards
     * render this tree for real (not a pictogram), and the editor opens the very
     * same tree, so the cover can never disagree with the content.
     */
    fun of(id: String, title: String, branches: List<Pair<String, List<String>>>): MindNode =
        MindNode(
            id = id,
            text = title,
            children = branches.mapIndexed { b, (label, leaves) ->
                MindNode(
                    id = "$id-b$b",
                    text = label,
                    children = leaves.mapIndexed { l, leaf -> MindNode("$id-b$b-$l", leaf) },
                )
            },
        )

    /** A brand-new document: one node, nothing else. */
    fun blank(title: String): MindNode = MindNode(id = "root", text = title)

    /** P5-2 template: root + three branches, two of them with leaves. */
    fun classic(title: String): MindNode = MindNode(
        id = "root",
        text = title,
        children = listOf(
            MindNode(
                id = "t1",
                text = "主题一",
                children = listOf(MindNode("t1-1", "要点 A"), MindNode("t1-2", "要点 B")),
            ),
            MindNode(
                id = "t2",
                text = "主题二",
                children = listOf(MindNode("t2-1", "要点 C"), MindNode("t2-2", "要点 D")),
            ),
            MindNode(id = "t3", text = "主题三"),
        ),
    )

    /** P5-2 template: two branches on each side (explicit [Side], not AUTO). */
    fun split(title: String): MindNode = MindNode(
        id = "root",
        text = title,
        children = listOf(
            MindNode(
                id = "p1",
                text = "左侧一",
                side = Side.LEFT,
                children = listOf(MindNode("p1-1", "细节")),
            ),
            MindNode(id = "p2", text = "左侧二", side = Side.LEFT),
            MindNode(
                id = "p3",
                text = "右侧一",
                side = Side.RIGHT,
                children = listOf(MindNode("p3-1", "细节")),
            ),
            MindNode(id = "p4", text = "右侧二", side = Side.RIGHT),
        ),
    )

    /**
     * Deterministic random tree for the performance checks. Same seed = same tree,
     * so two runs are comparable.
     *
     * The count is **exact** (up to [MAX_STRESS_NODES]). The old generator capped the
     * depth at 5 and only *stopped* at `used < count`, so 200 and 500 both produced
     * roughly the same ~147-node tree — the "200 / 500 节点" perf numbers were really
     * measured on ~147 nodes. Now the tree is built breadth-first until the budget is
     * spent, so `stress(512)` is 512 nodes.
     */
    fun stress(count: Int = 200): MindNode {
        val limit = count.coerceIn(1, MAX_STRESS_NODES)
        val rnd = Random(7)
        var next = 0
        val root = StressBranch("s${next++}", "压测 · $limit 节点")
        val queue = ArrayDeque<StressBranch>()
        queue.addLast(root)
        while (next < limit && queue.isNotEmpty()) {
            val parent = queue.removeFirst()
            // 1–3 children per node: wide enough to stress the layout, shallow enough
            // (BFS) that 512 nodes stay ~10 levels deep.
            repeat(1 + rnd.nextInt(3)) {
                if (next >= limit) return@repeat
                val child = StressBranch("s${next}", "节点 s${next}")
                next++
                parent.children += child
                queue.addLast(child)
            }
        }
        return root.toNode()
    }

    /**
     * Hard cap for the stress generator. 1024 is a sanity ceiling, not a target:
     * real maps stay in the low hundreds, so the cap only has to sit comfortably
     * above that while keeping the test itself usable on a tablet.
     */
    const val MAX_STRESS_NODES = 1024

    /** Mutable builder for [stress]; the public tree is immutable. */
    private class StressBranch(val id: String, val text: String) {
        val children = ArrayList<StressBranch>()

        fun toNode(): MindNode = MindNode(
            id = id,
            text = text,
            children = children.map { it.toNode() },
        )
    }
}
