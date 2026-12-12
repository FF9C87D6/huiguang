@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.huiguang.mindmap.ui.editor

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Redo
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import kotlin.math.floor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import com.huiguang.mindmap.domain.LayoutConfig
import com.huiguang.mindmap.domain.MindLayout
import com.huiguang.mindmap.domain.MindNode
import com.huiguang.mindmap.domain.MindTree
import com.huiguang.mindmap.domain.NodeBox
import com.huiguang.mindmap.domain.NodeShape
import com.huiguang.mindmap.domain.NodeStyle
import com.huiguang.mindmap.domain.NodeTable
import com.huiguang.mindmap.domain.Structure
import com.huiguang.mindmap.domain.TextSpan
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.glass.LocalPageBackdrop
import com.huiguang.mindmap.ui.glass.GlassSurface
import com.huiguang.mindmap.ui.glass.SurfaceKind
import com.huiguang.mindmap.ui.glass.ProgressiveTopVeil
import com.huiguang.mindmap.ui.glass.glassPageSource
import com.huiguang.mindmap.ui.glass.rememberGlassBackdrop
import com.huiguang.mindmap.util.AppPlatform
import com.huiguang.mindmap.util.DocSource
import com.huiguang.mindmap.util.DocSourceCodec
import com.huiguang.mindmap.util.ExportNames
import com.huiguang.mindmap.util.OpmlWriter
import com.huiguang.mindmap.util.XmindWriter
import com.huiguang.mindmap.util.ExportResult
import com.huiguang.mindmap.util.OutlineWriter
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.BackgroundStrength
import com.huiguang.mindmap.ui.theme.CanvasPaper
import com.huiguang.mindmap.ui.theme.ChePalette
import com.huiguang.mindmap.ui.theme.ConnectorStyle
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.LocalChePalette

/** The last successful export, used by the "分享" result sheet. */
private data class LastExport(
    val format: ExportFormat,
    val fileName: String,
    val path: String,
)

@Composable
fun EditorScreen(
    root: MindNode,
    title: String,
    onBack: () -> Unit,
    /** Fires after every committed change, so the library can persist the tree. */
    onTreeChanged: (MindNode) -> Unit = {},
    /** Whole-map arrangement (结构), saved with the document. */
    structure: Structure = Structure.MIND,
    /** Fires when the user picks another 结构 in the style card. */
    onStructureChanged: (Structure) -> Unit = {},
    /** Per-document 画纸: pattern index (0 纯色 / 1 点阵 / 2 网格) + custom colour. */
    canvasPattern: Int = 0,
    canvasPaper: Int? = null,
    /** Fires when the 画纸 changes in the style card; the caller persists it. */
    onCanvasStyleChanged: (pattern: Int, paper: Int?) -> Unit = { _, _ -> },
    /**
     * D6 (1.3.51): the document id, used to scope `filesDir/node-images/<docId>/`.
     * Empty only in previews / standalone calls; the shell always passes it.
     */
    docId: String = "",
    backdrop: GlassBackdrop,
) {
    val p = LocalChePalette.current
    val density = LocalDensity.current
    val layout = com.huiguang.mindmap.ui.theme.LocalCheLayout.current
    /**
     * P9-2: Expanded can show the canvas and the outline side by side. The user can
     * turn that off in Settings → 画布 → 大屏双栏; off means the single-page
     * 导图/大纲 switch is used on every window size.
     */
    val dualPane = layout.isExpanded && AppearancePrefs.dualPaneEnabled
    val measurer = rememberTextMeasurer()
    /** Status bar height: the canvas goes under it, the header floats below it. */
    val statusTop = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    /** Height of the floating header (incl. status bar): nodes dissolve into it. */
    val headerZone = statusTop + GlassTokens.Space.screen + layout.buttonSize
    /**
     * On phones/medium windows the header already holds back + title + 3 chips, so
     * the 导图/大纲 toggle drops below it instead of covering the title. Desktop and
     * the 12" tablet keep it on the same row (top centre).
     */
    val toggleBelow = layout.sidebarOverlays
    val outlineTopPadding = headerZone + GlassTokens.Space.s +
        if (toggleBelow) GlassTokens.Size.editorToggleHeight + GlassTokens.Space.s else 0.dp

    // P5-2 画布 settings, read here so the canvas recomposes when they change.
    // The same fontScale feeds measuring AND drawing (see measureContent / NodeCard).
    val fontScale = com.huiguang.mindmap.ui.theme.NodeFontSize.of(AppearancePrefs.nodeFontSize).scale
    val connectorStyle = ConnectorStyle.of(AppearancePrefs.connectorStyle)

    androidx.compose.runtime.LaunchedEffect(root) {
        AppPlatform.current.log("EDITOR", "open title=$title nodes=${root.children.size}")
    }

    // Mutable document state: drag reorders the tree, layout re-flows from it.
    // Round 4 route every structural edit through EditorState so it is undoable.
    val editor = remember(root) { EditorState(root) }
    val tree = editor.tree
    // Stage 05: hand every committed tree to the caller, which persists it. Undo
    // history stays in memory; only the document itself is saved.
    LaunchedEffect(tree) { onTreeChanged(tree) }

    /**
     * Content size of one node (no padding). Measures the label plus, when present,
     * the image (above) and the table (below). The label style and the drawn style
     * are the **same** object family — see [textStyleFor].
     *
     * D6: the image is measured with [MindLayout.imageSizeDp], the exact function
     * [NodeCard] uses to draw it, so the reserved height can never disagree with the
     * painted one. Only the pixel size in the tree is needed; no bitmap is loaded here.
     */
    fun measureContent(node: MindNode, maxWidthPx: Float): Pair<Float, Float> {
        val dens = density.density
        var labelW = 0f
        var labelH = 0f
        if (node.text.isNotEmpty()) {
            val r = measurer.measure(
                text = node.text,
                style = textStyleFor(node.style, Color.Unspecified, node.id == tree.id, fontScale),
                constraints = Constraints(maxWidth = maxWidthPx.toInt().coerceAtLeast(1)),
            )
            labelW = r.size.width.toFloat()
            labelH = r.size.height.toFloat()
        }
        var imageW = 0f
        var imageH = 0f
        node.image?.let { image ->
            val size = MindLayout.imageSizeDp(image, dens, maxWidthPx / dens)
            imageW = size.first * dens
            imageH = size.second * dens
        }
        val table = node.table
        val tableW = if (table == null) 0f else table.colCount * LayoutConfig.CELL_WIDTH * dens
        val tableH = if (table == null) 0f else table.rowCount * LayoutConfig.TABLE_ROW_H * dens

        var w = maxOf(labelW, imageW)
        var h = imageH
        if (labelH > 0f) {
            if (h > 0f) h += LayoutConfig.IMAGE_GAP * dens
            h += labelH
        }
        if (table != null) {
            w = maxOf(w, tableW)
            // Same gap the card uses between the title and the grid.
            if (h > 0f) h += GlassTokens.Space.s.value * dens
            h += tableH
        }
        return w to h
    }

    /**
     * Live 结构 for this editing session. Seeded from the document, then owned here so
     * switching it re-lays the canvas immediately; the caller persists it.
     */
    var currentStructure by remember(root.id) { mutableStateOf(structure) }

    /** 画纸 lives on the document, so it is mirrored here like 结构. */
    var currentPattern by remember(root.id) { mutableIntStateOf(canvasPattern) }
    var currentPaper by remember(root.id) { mutableStateOf(canvasPaper) }

    val boxes = remember(tree, density, fontScale, currentStructure) {
        MindLayout.layout(tree, density = density.density, structure = currentStructure) { node, maxWidth ->
            measureContent(node, maxWidth)
        }
    }

    val scaleState = remember { mutableStateOf(1f) }
    var scale by scaleState
    val offsetState = remember { mutableStateOf(Offset.Zero) }
    var offset by offsetState
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var fitted by remember { mutableStateOf(false) }
    /**
     * 1.3.57: the minimap hides its labels while the canvas is moving. Drawing 500+
     * labels per frame during a pan was 15% jank; after the finger stops, one idle
     * frame draws them. Text in a 168 dp overview is texture, so this is invisible.
     */
    var canvasMoving by remember { mutableStateOf(false) }
    LaunchedEffect(offset, scale) {
        canvasMoving = true
        kotlinx.coroutines.delay(160)
        canvasMoving = false
    }

    // Stage 04: single selection for now. Kept here (not a ViewModel) on purpose —
    // no new dependency, and the tree is still immutable sample data.
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }

    // Selection feedback: the ring grows out of the card instead of just appearing,
    // and the card is scaled by the *same* factor, so the 3dp gap never opens up
    // mid-animation. Restarted for every new selection (0.96 -> 1.02, 140ms).
    val selectionGrow = remember { Animatable(0f) }
    LaunchedEffect(selectedId) {
        selectionGrow.snapTo(0f)
        if (selectedId != null) {
            selectionGrow.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = GlassTokens.Motion.micro,
                    easing = LinearOutSlowInEasing,
                ),
            )
        }
    }

    // Drag & drop: the node follows the finger visually, but the tree is only
    // edited on release — and then the layout re-flows, so gaps stay fixed and a
    // connector can never be stretched into a long diagonal.
    var drag by remember { mutableStateOf<DragState?>(null) }
    /**
     * A released card settling into its new slot. The tree has already been edited
     * and re-laid out; the ghost only flies from the last finger position to where
     * the node now lives (~150ms). This is the one place a spring is allowed.
     */
    var returning by remember { mutableStateOf<ReturnState?>(null) }
    val returnSettle = remember { Animatable(0f) }
    LaunchedEffect(returning) {
        if (returning == null) return@LaunchedEffect
        returnSettle.snapTo(0f)
        returnSettle.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = 0.85f,
                stiffness = Spring.StiffnessMediumLow,
            ),
        )
        returning = null
    }
    /** Node the finger is over during a drag, and whether it has stayed long enough. */
    var hoverId by remember { mutableStateOf<String?>(null) }
    var hoverReady by remember { mutableStateOf(false) }
    /** Finger is over a node that may not become the parent (own subtree). */
    var hoverInvalid by remember { mutableStateOf(false) }
    /**
     * 8.19-3: live size while the bottom-right handle is being dragged. Only the
     * selected card's drawing reads it; the tree is not touched until release, so
     * one drag = one undo step and a cancelled drag leaves nothing behind.
     */
    var resizeWork by remember { mutableStateOf<ResizeWork?>(null) }
    /** Node whose style sheet is open, plus the live preview being edited there. */
    var styleNodeId by remember { mutableStateOf<String?>(null) }
    var styleDraft by remember { mutableStateOf<NodeStyle?>(null) }
    // Dwell timer for re-parenting: a target only arms after the finger rests on it,
    // so sweeping across the canvas on the way to a sibling slot never re-parents.
    LaunchedEffect(hoverId) {
        hoverReady = false
        if (hoverId == null) return@LaunchedEffect
        kotlinx.coroutines.delay(HOVER_DWELL_MS)
        hoverReady = true
    }
    val nodeInteraction = remember { MutableInteractionSource() }
    val hint: (String) -> Unit = { msg ->
        AppPlatform.current.toast(msg)
    }

    // ---------- D6 (1.3.51): node images ----------
    //
    // The picker is page-level (not per card), like the avatar picker in Settings:
    // a dialog inside the scrolling style card would only cover a strip of the page.
    // The platform decodes + stores the JPEG (off the main thread); the tree only gets
    // {file, width, height}, so undo snapshots stay small.
    val imageScope = rememberCoroutineScope()
    /** Node waiting for the system image picker. */
    var pendingImageNodeId by remember { mutableStateOf<String?>(null) }
    /** Node whose image is being decoded/stored (the style card shows 正在导入…). */
    var imageBusyNodeId by remember { mutableStateOf<String?>(null) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val nodeId = pendingImageNodeId
        pendingImageNodeId = null
        if (uri == null || nodeId == null) return@rememberLauncherForActivityResult
        imageBusyNodeId = nodeId
        imageScope.launch {
            val image = withContext(Dispatchers.IO) {
                AppPlatform.current.importNodeImage(docId, uri.toString())
            }
            imageBusyNodeId = null
            if (image == null) {
                hint("图片导入失败，换一张试试")
            } else {
                // A normal commit: add / replace the image is one undo step. The old
                // file is NOT deleted here — undo may still need it (swept on exit).
                editor.commit(MindTree.setImage(editor.tree, nodeId, image))
                hint("图片已添加")
            }
        }
    }

    /** D6: detach the image (undoable); the file is swept when the document closes. */
    fun removeNodeImage(nodeId: String) {
        editor.commit(MindTree.clearImage(editor.tree, nodeId))
        hint("已移除图片")
    }

    val nodeById = remember(tree) { flatten(tree) }
    // P9-3: one O(n) pass instead of `MindTree.findParent` per box *per frame* while
    // drawing connectors (that was O(n²) on every recomposition of the canvas).
    val parentById = remember(tree) {
        val map = HashMap<String, String>(nodeById.size)
        fun walk(n: MindNode) {
            n.children.forEach { child ->
                map[child.id] = n.id
                walk(child)
            }
        }
        walk(tree)
        map
    }
    val bounds = remember(boxes) { MindLayout.bounds(boxes.values) }

    /**
     * 8.19-3: the resize handle is drawn in **world** coordinates like every other
     * card decoration, so its radius is divided by the canvas zoom to keep the same
     * on-screen size. The hit test uses the very same value.
     */
    val handleRadiusPx = with(density) { GlassTokens.Size.nodeActionButton.toPx() } / 2f
    val handleHitPx = handleRadiusPx * 1.6f

    /** Writes the drag result into the node's style: one commit, one undo step. */
    fun commitResize(work: ResizeWork) {
        val node = MindTree.find(tree, work.id) ?: return
        val wDp = (work.wPx / density.density).toInt()
            .coerceIn(LayoutConfig.MIN_NODE_W.toInt(), LayoutConfig.MAX_NODE_W.toInt())
        val hDp = (work.hPx / density.density).toInt()
            .coerceIn(LayoutConfig.MIN_NODE_H.toInt(), LayoutConfig.MAX_NODE_H.toInt())
        val next = node.style.copy(widthDp = wDp, heightDp = hDp)
        if (next != node.style) editor.commit(MindTree.setStyle(tree, work.id, next))
    }

    /** Back to measured content size (0 / 0 = auto). Also offered in the style card. */
    fun resetNodeSize(id: String) {
        val node = MindTree.find(tree, id) ?: return
        val next = node.style.copy(widthDp = 0, heightDp = 0)
        if (next != node.style) editor.commit(MindTree.setStyle(tree, id, next))
    }

    fun fit() {
        val b = bounds ?: return
        if (viewport.width == 0 || viewport.height == 0) return
        val w = (b[2] - b[0]).coerceAtLeast(1f)
        val h = (b[3] - b[1]).coerceAtLeast(1f)
        // Fit into the area *below* the floating header. Centring the whole viewport
        // put a tall layout (树形图 / 组织结构图) underneath the 导图/大纲 capsule.
        val topPad = with(density) { (headerZone + GlassTokens.Space.m).toPx() }
        val bottomPad = with(density) { GlassTokens.Space.l.toPx() }
        val availW = (viewport.width - bottomPad * 2f).coerceAtLeast(1f)
        val availH = (viewport.height - topPad - bottomPad).coerceAtLeast(1f)
        val s = minOf(availW / w, availH / h, 1.2f).coerceIn(0.25f, 3f)
        scale = s
        offset = Offset(
            viewport.width / 2f - (b[0] + w / 2f) * s,
            topPad + availH / 2f - (b[1] + h / 2f) * s,
        )
    }

    // Switching 结构 moves every box, so refit once the new layout is in. Runs after
    // composition, where `bounds` already reflects the new structure.
    LaunchedEffect(currentStructure) {
        if (fitted) fit()
    }

    /** Siblings of [id] that currently have a box, in layout order (excluding itself). */
    fun siblingsFor(id: String): List<NodeBox> {
        val parent = MindTree.findParent(tree, id) ?: return emptyList()
        return parent.children.mapNotNull { boxes[it.id] }.filter { it.id != id }
    }

    /** ORG puts siblings side by side; MIND / TREE / TIMELINE stack them vertically. */
    val siblingsAlongX = currentStructure == Structure.ORG

    /** Slot the dragged node would take, judged along the axis its siblings run on. */
    fun insertIndexFor(ds: DragState, sibs: List<NodeBox>): Int {
        val pointer = ds.grabWorld + ds.delta
        var index = 0
        sibs.forEach {
            val after = if (siblingsAlongX) pointer.x > it.centerX else pointer.y > it.centerY
            if (after) index++
        }
        return index
    }

    /** Position of the insertion line: the gap before/after a sibling, or between two. */
    fun dropLineAt(sibs: List<NodeBox>, index: Int): Float {
        val gap = with(density) { GlassTokens.Space.s.toPx() }
        return if (siblingsAlongX) {
            when {
                index <= 0 -> sibs.first().left - gap
                index >= sibs.size -> sibs.last().right + gap
                else -> (sibs[index - 1].right + sibs[index].left) / 2f
            }
        } else {
            when {
                index <= 0 -> sibs.first().top - gap
                index >= sibs.size -> sibs.last().bottom + gap
                else -> (sibs[index - 1].bottom + sibs[index].top) / 2f
            }
        }
    }

    /**
     * Node under the finger that could become the dragged node's new parent.
     *
     * [invalid] is true when the finger is over a node that may not become the
     * parent (one of its own descendants). In that case *nothing* may happen on
     * release — not even the same-level reorder, or the node would still jump.
     */
    fun hoverTargetFor(ds: DragState): HoverResult {
        val pointer = ds.grabWorld + ds.delta
        val hit = boxes.values.firstOrNull {
            pointer.x >= it.left && pointer.x <= it.right &&
                pointer.y >= it.top && pointer.y <= it.bottom
        } ?: return HoverResult(null, false)
        if (hit.id == ds.id) return HoverResult(null, false)
        val dragged = MindTree.find(tree, ds.id) ?: return HoverResult(null, false)
        if (MindTree.isDescendant(dragged, hit.id)) return HoverResult(null, true)
        return HoverResult(hit.id, false)
    }

    /**
     * N7 (1.3.28): dragging a node **out** of its current parent.
     *
     * Dropping on empty canvas normally reorders the node among its siblings —
     * which is why a node dropped onto another card could never be moved back out.
     * Now a drop that lands clearly outside the siblings' band (80dp past the
     * outermost card, measured on the axis the siblings run on) re-parents it to its
     * grandparent, i.e. it becomes a sibling of its former parent. The root has no
     * parent, so top-level branches simply keep the reorder behaviour.
     */
    fun detachTargetFor(ds: DragState): String? {
        val parent = MindTree.findParent(tree, ds.id) ?: return null
        val grandparent = MindTree.findParent(tree, parent.id) ?: return null
        // Measure the band from the siblings; an only child has none, so fall back
        // to the parent's own card (otherwise the single child could never move out).
        val band = siblingsFor(ds.id).ifEmpty { listOfNotNull(boxes[parent.id]) }
        if (band.isEmpty()) return null
        val pointer = ds.grabWorld + ds.delta
        val margin = 80f * density.density
        val far = if (siblingsAlongX) {
            pointer.x < band.minOf { it.left } - margin || pointer.x > band.maxOf { it.right } + margin
        } else {
            pointer.y < band.minOf { it.top } - margin || pointer.y > band.maxOf { it.bottom } + margin
        }
        return if (far) grandparent.id else null
    }

    fun commitDrop() {
        val ds = drag ?: return
        val startBox = boxes[ds.id]
        // Where the card is right now (visible top-left, world px).
        val from = startBox?.let { Offset(it.left + ds.delta.x, it.top + ds.delta.y) }
        val target = hoverId
        // N7: an empty-canvas drop that is clearly outside the sibling band means
        // "move me out one level", not "reorder me here".
        val detachTo = if (target == null && !hoverInvalid) detachTargetFor(ds) else null
        val next: MindNode? = when {
            // Drop-on-node wins over the same-level insertion line.
            hoverReady && target != null -> MindTree.moveInto(tree, ds.id, target)
            // Over its own subtree: refuse everything, the tree must not move.
            hoverInvalid -> null
            detachTo != null -> MindTree.moveInto(tree, ds.id, detachTo)
            else -> {
                val sibs = siblingsFor(ds.id)
                if (sibs.isNotEmpty()) {
                    MindTree.moveSibling(tree, ds.id, insertIndexFor(ds, sibs))
                } else {
                    null
                }
            }
        }
        // Lay the edited tree out *now*, so the settle animation knows its landing
        // box on the very next frame instead of waiting for the relayout.
        val landed = next
            ?.takeIf { it !== tree }
            ?.let { edited ->
                MindLayout.layout(edited, density = density.density, structure = currentStructure) { node, maxWidth ->
                    measureContent(node, maxWidth)
                }[ds.id]?.let { Offset(it.left, it.top) }
            }
        if (next != null && next !== tree) editor.commit(next)

        drag = null
        hoverId = null
        hoverInvalid = false
        // A refused drop settles back to where the card started.
        val end = landed ?: startBox?.let { Offset(it.left, it.top) }
        if (from != null && end != null && (from - end).getDistance() > 0.5f) {
            returning = ReturnState(ds.id, from, end)
        }
    }

    /**
     * Minimal pan so a node is visible: used for a freshly added node (otherwise
     * adding a child of an off-screen node looks like "nothing happened") and for
     * the node being edited, so the keyboard can never cover it.
     *
     * [bottomLimitPx] is in viewport px; pass `viewport.height - imeHeight` while
     * the keyboard is up.
     */
    fun ensureVisible(id: String, bottomLimitPx: Float = viewport.height.toFloat()) {
        val box = boxes[id] ?: return
        if (viewport.width == 0 || viewport.height == 0) return
        val pad = with(density) { GlassTokens.Space.l.toPx() }
        val topLimit = with(density) { (headerZone + GlassTokens.Space.s).toPx() }
        val maxBottom = bottomLimitPx - pad
        val left = offset.x + box.left * scale
        val top = offset.y + box.top * scale
        val right = offset.x + box.right * scale
        val bottom = offset.y + box.bottom * scale
        var dx = 0f
        if (left < pad) dx = pad - left
        if (right + dx > viewport.width - pad) dx = (viewport.width - pad) - right
        var dy = 0f
        if (top < topLimit) dy = topLimit - top
        if (bottom + dy > maxBottom) dy = maxBottom - bottom
        if (dx != 0f || dy != 0f) offset += Offset(dx, dy)
    }

    // ---------- stage 04 round 3: inline text editing ----------

    /** Node currently edited in place, or null. */
    var editingId by remember { mutableStateOf<String?>(null) }
    /**
     * Draft value, selection included. It must be a [TextFieldValue], not a String:
     * with the String overload the caret lives inside the field and every tap that
     * only moves the caret is thrown away, so the caret stayed at offset 0.
     */
    var editValue by remember { mutableStateOf(TextFieldValue("")) }
    /**
     * D5b (1.3.49): last non-empty selection per node. Tapping the toolbar lives in a
     * separate Popup window; if that ever drops the field's selection, the highlight
     * button still paints the characters the user had picked instead of the whole label.
     */
    var lastSelection by remember { mutableStateOf<Pair<String, TextRange>?>(null) }
    /**
     * Focus only counts once the field has really been focused: `onFocusChanged`
     * fires with `false` when the modifier is first attached, and treating that as
     * "lost focus" would close the editor the moment it opened.
     */
    var editHadFocus by remember { mutableStateOf(false) }
    /**
     * P9-2: only one of the two visible panes may host the inline field. The outline
     * starts its edit with this true; the canvas with false. Without it the same
     * FocusRequester would be attached to two BasicTextFields at once.
     */
    var editFromOutline by remember { mutableStateOf(false) }
    /**
     * 1.3.40: the tree as it was when this edit session started. The live draft is
     * written into the tree every 700 ms without history; this snapshot is what the
     * single undo step of the session returns to.
     */
    var editBaseTree by remember { mutableStateOf<MindNode?>(null) }
    val editFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Manual double-tap detection: `combinedClickable(onDoubleClick = …)` delays the
    // single tap by the double-tap timeout, which made selecting a node feel laggy.
    var lastTapId by remember { mutableStateOf<String?>(null) }
    var lastTapAt by remember { mutableLongStateOf(0L) }
    /**
     * Node whose long press has been held long enough to arm the menu. The menu
     * itself opens on release (see [nodeGesture]), so holding and then moving turns
     * the same press into a drag instead.
     */
    var longPressArm by remember { mutableStateOf<String?>(null) }
    /**
     * N13/N15: while a node is held, [pressT] grows 0→1 over the configured
     * long-press time (the card scales up with it); once the menu arms, the ring
     * flashes and stays lit until the finger lifts. Both are read in the draw
     * layer, so a 100-node canvas is not recomposed while the animation runs.
     */
    var pressingId by remember { mutableStateOf<String?>(null) }
    val pressT = remember { Animatable(0f) }
    val pressFlash = remember { Animatable(0f) }
    LaunchedEffect(pressingId) {
        if (pressingId != null) {
            pressT.snapTo(0f)
            pressT.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = AppearancePrefs.longPressMs,
                    easing = LinearEasing,
                ),
            )
        } else {
            pressT.animateTo(0f, tween(GlassTokens.Motion.micro))
        }
    }
    LaunchedEffect(longPressArm) {
        if (longPressArm != null) {
            // Stage 2 of the feedback: a short flash, then the accent ring stays.
            pressFlash.snapTo(1f)
            pressFlash.animateTo(PRESS_GLOW, tween(GlassTokens.Motion.micro))
        } else {
            pressFlash.animateTo(0f, tween(GlassTokens.Motion.press))
        }
    }
    var lastCellTapKey by remember { mutableStateOf<CellCoord?>(null) }
    var lastCellTapAt by remember { mutableLongStateOf(0L) }

    fun commitEdit() {
        val id = editingId ?: return
        editingId = null
        editHadFocus = false
        keyboard?.hide()
        val base = editBaseTree
        editBaseTree = null
        // Compare against the pre-edit text, not the live draft: the 700 ms autosave
        // may already have written the draft into the tree.
        val node = MindTree.find(base ?: tree, id) ?: return
        val text = editValue.text.trim()
        if (text.isNotEmpty() && text != node.text) {
            editor.commitFrom(base, MindTree.rename(tree, id, text))
        } else if (base != null) {
            // Roll back a half-typed draft so the card cannot keep text the user
            // cancelled — but **only when the live text actually differs**. If the text
            // is unchanged, replacing the tree with `base` would silently drop edits
            // made while the field was open; that is what ate the D5 highlight
            // (1.3.49 bug: press 🖊, card stays plain).
            val liveText = MindTree.find(tree, id)?.text
            val baseText = MindTree.find(base, id)?.text
            if (liveText != baseText) editor.replace(base)
        }
    }

    // ---------- table cell editing ----------

    var editingCell by remember { mutableStateOf<CellCoord?>(null) }
    var cellValue by remember { mutableStateOf(TextFieldValue("")) }
    var cellHadFocus by remember { mutableStateOf(false) }

    /**
     * 1.3.27: write the cell draft into the tree **without** closing the editor.
     * The old flow only committed on IME "done" or on a focus change Compose often
     * never delivers (tapping another card does not drop focus), so a typed cell
     * silently vanished. The debounce below calls this while the user types.
     */
    fun saveCellDraft() {
        val c = editingCell ?: return
        val node = MindTree.find(tree, c.nodeId) ?: return
        val old = node.table?.rows?.getOrNull(c.row)?.getOrNull(c.col) ?: return
        if (cellValue.text != old) {
            editor.commit(MindTree.editCell(tree, c.nodeId, c.row, c.col, cellValue.text))
        }
    }

    fun commitCellEdit() {
        saveCellDraft()
        editingCell = null
        cellHadFocus = false
        keyboard?.hide()
    }

    // Typing pause (700 ms) = save. Kept short enough that "type, then tap away"
    // never loses anything, long enough not to push one undo step per keystroke.
    LaunchedEffect(editingCell, cellValue) {
        if (editingCell == null) return@LaunchedEffect
        kotlinx.coroutines.delay(700)
        saveCellDraft()
    }

    fun startCellEdit(nodeId: String, row: Int, col: Int) {
        // Commit the previous cell first, otherwise tapping cell B ate cell A.
        commitEdit()
        commitCellEdit()
        val node = MindTree.find(tree, nodeId) ?: return
        val old = node.table?.rows?.getOrNull(row)?.getOrNull(col) ?: return
        editingCell = CellCoord(nodeId, row, col)
        cellValue = TextFieldValue(old, selection = TextRange(old.length))
        cellHadFocus = false
    }

    /** Manual double-tap for cells, same reason as the title (onDoubleClick lags). */
    fun handleCellTap(nodeId: String, row: Int, col: Int) {
        val now = AppPlatform.current.now()
        val key = CellCoord(nodeId, row, col)
        val isDouble = key == lastCellTapKey && now - lastCellTapAt < DOUBLE_TAP_MS
        lastCellTapKey = key
        lastCellTapAt = now
        if (isDouble) {
            lastCellTapKey = null
            startCellEdit(nodeId, row, col)
        }
    }

    /** Close whichever inline field is open. Idempotent — safe to call everywhere. */
    fun endEditing() {
        commitEdit()
        commitCellEdit()
        editFromOutline = false
    }

    /**
     * Leaves the editor, committing whatever is being edited first.
     *
     * The header back arrow used to call [onBack] directly. Compose does not move
     * focus when a button is tapped, so the inline draft was never written to the
     * tree — and since persistence hangs off `LaunchedEffect(tree)`, the rename was
     * dropped too. That is what made "editing some nodes not stick": every exit
     * that did not tap empty canvas first lost the last edit.
     */
    fun leaveEditor() {
        endEditing()
        // D6: drop node-image files the final tree no longer references. Doing it on
        // exit (not when a node is deleted) is what keeps undo able to restore an
        // image inside this session. Very few files, so the listing is cheap.
        if (docId.isNotEmpty()) {
            val used = HashSet<String>()
            fun walk(n: MindNode) {
                n.image?.let { used += it.file }
                n.children.forEach { walk(it) }
            }
            walk(tree)
            AppPlatform.current.sweepNodeImages(docId, used)
        }
        onBack()
    }

    // ---------- 8.19-3: resize handle geometry (needs editingId, declared above) ----------

    /** Bottom-right corner of the selected card in world px, resized if a drag is live. */
    fun handleCenter(id: String): Offset? {
        val b = boxes[id] ?: return null
        val w = resizeWork?.takeIf { it.id == id }?.wPx ?: b.width
        val h = resizeWork?.takeIf { it.id == id }?.hPx ?: b.height
        return Offset(b.left + w, b.top + h)
    }

    /** The handle only exists on the selection, and never while its text is being edited. */
    fun resizeHandleHot(pointer: Offset): String? {
        val id = selectedId ?: return null
        if (drag != null || id == editingId) return null
        val c = handleCenter(id) ?: return null
        return id.takeIf { (pointer - c).getDistance() <= handleHitPx / scale }
    }

    // ---------- P5-4 / P9-4 export ----------
    var showExport by remember { mutableStateOf(false) }
    var lastExport by remember { mutableStateOf<LastExport?>(null) }
    /** D12: true while a coroutine is rendering / compressing / writing an export. */
    var exporting by remember { mutableStateOf(false) }
    var exportLabel by remember { mutableStateOf("") }
    val exportScope = rememberCoroutineScope()
    /** P9-2 canvas layout: the single "..." menu in the top-right. */
    var moreMenuOpen by remember { mutableStateOf(false) }
    /** 画布 dialog (paper pattern + base colour), per document. */
    var canvasOpen by remember { mutableStateOf(false) }

    /**
     * Renders the whole tree (not the viewport) and hands ARGB pixels to the
     * platform, which owns Bitmap / PdfDocument / MediaStore. MARKDOWN / JSON never
     * need a bitmap.
     *
     * D12: this used to run start-to-finish on the UI thread (decode + render +
     * compress + MediaStore insert). The Compose renderer still runs here — a
     * `TextMeasurer` belongs to the composition — but every file read, compression
     * and write is now on IO, and [exporting] shows that it is working.
     */
    fun exportAs(format: ExportFormat, options: ExportOptions = ExportOptions()) {
        if (exporting) return
        showExport = false
        endEditing()
        val platform = AppPlatform.current
        val fileName = ExportNames.fileName(title, format.extension)
        exporting = true
        exportLabel = "正在导出 ${format.extension.uppercase()}…"
        exportScope.launch {
            val result = try {
                when (format) {
                    ExportFormat.MARKDOWN -> withContext(Dispatchers.IO) {
                        platform.exportText(
                            fileName = fileName,
                            mimeType = format.mimeType,
                            text = OutlineWriter.markdown(tree),
                        )
                    }

                    ExportFormat.OPML -> withContext(Dispatchers.IO) {
                        platform.exportText(
                            fileName = fileName,
                            mimeType = format.mimeType,
                            // A2: universal outline — any mind-map app can import it.
                            text = OpmlWriter.opml(tree, title),
                        )
                    }

                    ExportFormat.XMIND -> withContext(Dispatchers.IO) {
                        platform.exportBytes(
                            fileName = fileName,
                            mimeType = format.mimeType,
                            // A2: a real .xmind (zip + content.json) that XMind can open.
                            bytes = XmindWriter.xmind(tree, title, currentStructure),
                        )
                    }

                    ExportFormat.SOURCE -> withContext(Dispatchers.IO) {
                        platform.exportText(
                            fileName = fileName,
                            mimeType = format.mimeType,
                            // A2: everything the document needs, so the file is self-contained.
                            text = DocSourceCodec.encode(
                                DocSource(
                                    title = title,
                                    structure = currentStructure,
                                    canvasPattern = currentPattern,
                                    canvasPaper = currentPaper,
                                    root = tree,
                                    exportedAt = AppPlatform.current.now(),
                                ),
                            ),
                        )
                    }

                    ExportFormat.PNG, ExportFormat.PDF -> {
                        // D1: the local-card nickname, or the document title when unset.
                        val signature = if (options.watermark) {
                            AppearancePrefs.profileName.ifBlank { title }
                        } else {
                            null
                        }
                        // 1.3.45: the watermark also carries the local avatar (circle-cropped
                        // by the renderer). Decoding is file IO, so it stays off the main thread.
                        val avatar = if (signature != null) {
                            withContext(Dispatchers.IO) {
                                AppPlatform.current.loadAvatar()
                                    ?.let { bytes ->
                                        runCatching { bytes.decodeToImageBitmap() }.getOrNull()
                                    }
                            }
                        } else {
                            null
                        }
                        // D6 (1.3.53): node images ride along into PNG/PDF. One decode
                        // pass per export, and never on the UI thread.
                        val nodeImages = withContext(Dispatchers.IO) {
                            MindMapExport.loadNodeImages(tree, docId)
                        }
                        val image = MindMapExport.render(
                            root = tree,
                            boxes = boxes,
                            palette = p,
                            measurer = measurer,
                            density = density.density,
                            fontScale = fontScale,
                            connectorStyle = connectorStyle,
                            structure = currentStructure,
                            pattern = com.huiguang.mindmap.ui.theme.CanvasPattern.of(currentPattern),
                            paperArgb = currentPaper,
                            backgroundStrength = BackgroundStrength.of(AppearancePrefs.backgroundStrength).factor,
                            marginDp = options.margin.dp,
                            withPaper = options.includePaper,
                            watermark = signature,
                            watermarkAvatar = avatar,
                            watermarkPercent = AppearancePrefs.watermarkPercent,
                            imageBitmaps = nodeImages,
                        )
                        if (image == null) {
                            ExportResult.fail("画布为空，无法生成图片")
                        } else {
                            withContext(Dispatchers.IO) {
                                if (format == ExportFormat.PNG) {
                                    platform.exportPng(
                                        fileName, image.width, image.height, image.argb,
                                    )
                                } else {
                                    // D12: title + date print as the PDF header / footer.
                                    platform.exportPdf(
                                        fileName, image.width, image.height, image.argb,
                                        title, ExportNames.displayDate(),
                                    )
                                }
                            }
                        }
                    }
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                exporting = false
                throw cancel
            } catch (t: Throwable) {
                ExportResult.fail("导出失败：${t.message ?: t.javaClass.simpleName}")
            }
            exporting = false
            val actualPath = result.path
            if (actualPath != null) {
                // The platform may add " (1)" to a duplicate; share the actual name.
                val actualName = actualPath.substringAfterLast('/')
                lastExport = LastExport(format, actualName, actualPath)
                platform.log("EXPORT", "format=$format file=$actualName ok=true")
            } else {
                platform.log("EXPORT", "format=$format ok=false error=${result.error}")
                platform.toast("导出失败：${result.error ?: "未知错误"}")
            }
        }
    }

    /** Map ↔ outline. Both are views over the same tree / selection / edit state. */
    var outlineMode by rememberSaveable { mutableStateOf(false) }
    /** P9-2 Expanded only: right-hand outline column is visible. Default open. */
    var outlinePaneOpen by rememberSaveable { mutableStateOf(true) }

    // Turning the setting on (or entering the editor with it on) opens the pane; a
    // user who closes it with the toggle keeps it closed for this session.
    LaunchedEffect(dualPane) {
        if (dualPane) outlinePaneOpen = true
    }

    fun setMode(outline: Boolean) {
        endEditing()
        if (dualPane) {
            outlinePaneOpen = outline
        } else {
            outlineMode = outline
        }
    }

    fun startEdit(id: String, fromOutline: Boolean = false) {
        commitCellEdit()
        val node = MindTree.find(tree, id) ?: return
        editingId = id
        editBaseTree = tree
        editFromOutline = fromOutline
        // Caret at the end: reopening a label is almost always "keep typing".
        editValue = TextFieldValue(node.text, selection = TextRange(node.text.length))
        selectedId = id
        editHadFocus = false
        lastTapId = null
        // D5b: a fresh edit starts with no remembered range for this node.
        lastSelection = null
    }

    // D5b (1.3.49): keep the last non-empty selection of the node being edited, so the
    // highlighter still has a range if tapping the toolbar collapses the field's own.
    LaunchedEffect(editingId, editValue.selection) {
        val id = editingId ?: return@LaunchedEffect
        if (!editValue.selection.collapsed) lastSelection = id to editValue.selection
    }

    // Typing pause (700 ms) = write the draft into the tree. Same idea as the table
    // cell autosave (1.3.27): a tap that falls through, a dropped focus or an IME
    // that clears its composition can no longer eat what the user typed. No undo
    // step is recorded here — commitEdit() pushes the pre-edit tree once instead.
    LaunchedEffect(editingId, editValue) {
        val id = editingId ?: return@LaunchedEffect
        val text = editValue.text.trim()
        if (text.isEmpty()) return@LaunchedEffect
        kotlinx.coroutines.delay(700)
        val node = MindTree.find(tree, id) ?: return@LaunchedEffect
        if (text != node.text) editor.replace(MindTree.rename(tree, id, text))
    }

    LaunchedEffect(editingId) {
        if (editingId == null) return@LaunchedEffect
        // Wait one frame: the text field is attached to the focus system in layout.
        withFrameNanos { }
        editFocus.requestFocus()
        keyboard?.show()
    }

    LaunchedEffect(editingCell) {
        if (editingCell == null) return@LaunchedEffect
        withFrameNanos { }
        editFocus.requestFocus()
        keyboard?.show()
    }

    // Keep the edited node above the keyboard by panning the canvas, never by
    // resizing it — the node must not move relative to its neighbours.
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    LaunchedEffect(editingId, imeBottomPx) {
        val id = editingId ?: return@LaunchedEffect
        ensureVisible(id, viewport.height.toFloat() - imeBottomPx)
    }

    BackHandler(enabled = editingId != null || editingCell != null) { endEditing() }
    BackHandler(enabled = showExport) { showExport = false }
    BackHandler(enabled = lastExport != null) { lastExport = null }
    BackHandler(enabled = moreMenuOpen) { moreMenuOpen = false }

    // ---------- stage 04 round 4: add / delete / undo ----------

    var nextSeq by remember { mutableIntStateOf(1) }
    /** Node whose long-press menu is open. */
    var menuNodeId by remember { mutableStateOf<String?>(null) }
    /** Just-created node, brought on screen once the new layout exists. */
    var revealId by remember { mutableStateOf<String?>(null) }
    /** Node waiting for the "this also deletes its subtree" confirmation. */
    var confirmDeleteId by remember { mutableStateOf<String?>(null) }

    fun makeNode(): MindNode {
        // Ids are per-session ("n1", "n2"…): skip anything the loaded tree already
        // uses, otherwise the new node collides with an older one (duplicate keys).
        var node = MindNode(id = "n${nextSeq++}", text = "新节点")
        while (MindTree.find(tree, node.id) != null) {
            node = MindNode(id = "n${nextSeq++}", text = "新节点")
        }
        return node
    }

    // Every one of these starts by closing an open inline edit. Compose does not
    // move focus when an unrelated box is tapped, so waiting for `onFocusChanged`
    // would leave the canvas showing a draft that was never written to the tree.
    fun addChild(parentId: String) {
        endEditing()
        val node = makeNode()
        val parent = MindTree.find(tree, parentId) ?: return
        // Adding under a collapsed node used to hide the new child in both views.
        // Expanding the parent in the same commit keeps it one undo step.
        val base = if (parent.collapsed) {
            MindTree.setCollapsed(tree, parentId, false) ?: return
        } else {
            tree
        }
        val next = MindTree.insertChild(base, parentId, node) ?: return
        editor.commit(next)
        selectedId = node.id
        revealId = node.id
    }

    fun addSibling(id: String, above: Boolean) {
        endEditing()
        val node = makeNode()
        val next = MindTree.insertSibling(tree, id, node, above) ?: return
        editor.commit(next)
        selectedId = node.id
        revealId = node.id
    }

    // ---------- N11: outline indent / promote ----------

    /** 缩进: become the last child of the node's previous sibling. */
    fun indentNode(id: String) {
        endEditing()
        val parent = MindTree.findParent(tree, id) ?: return
        val index = parent.children.indexOfFirst { it.id == id }
        if (index <= 0) {
            hint("已经是第一项，无法再缩进")
            return
        }
        val prev = parent.children[index - 1]
        val next = MindTree.moveInto(tree, id, prev.id) ?: return
        editor.commit(next)
        selectedId = id
    }

    /** 提升: move up one level, landing right after the current parent. */
    fun promoteNode(id: String) {
        endEditing()
        val node = MindTree.find(tree, id) ?: return
        val parent = MindTree.findParent(tree, id) ?: return
        if (MindTree.findParent(tree, parent.id) == null) {
            hint("已在顶层，无法再提升")
            return
        }
        val detached = MindTree.remove(tree, id) ?: return
        val next = MindTree.insertSibling(detached, parent.id, node, above = false) ?: return
        editor.commit(next)
        selectedId = id
    }

    fun deleteNode(id: String) {
        val parentId = MindTree.findParent(tree, id)?.id
        val next = MindTree.remove(tree, id) ?: return
        editor.commit(next)
        // Land the selection where the node used to be, not on a dangling id.
        selectedId = parentId
        drag = null
    }

    fun requestDelete(id: String) {
        endEditing()
        val node = MindTree.find(tree, id) ?: return
        if (id == tree.id) {
            hint("根节点不能删除")
            return
        }
        // 1.3.40: always confirm. The outline's long press used to delete on release
        // (only big subtrees asked), and the user reported losing a node that way —
        // the dialog is the only delete path now, canvas menu included.
        confirmDeleteId = id
    }

    fun undo() {
        endEditing()
        if (!editor.undo()) return
        drag = null
    }

    fun redo() {
        endEditing()
        if (!editor.redo()) return
        drag = null
    }

    // ---------- stage 04 wrap-up: style sheet + collapse ----------

    fun openStyle(id: String) {
        endEditing()
        val node = MindTree.find(tree, id) ?: return
        styleNodeId = id
        styleDraft = node.style
    }

    /** Closing the sheet is what commits: five rows of fiddling = one undo step. */
    fun closeStyle() {
        val id = styleNodeId ?: return
        val draft = styleDraft
        styleNodeId = null
        styleDraft = null
        val node = MindTree.find(tree, id) ?: return
        if (draft != null && draft != node.style) {
            editor.commit(MindTree.setStyle(tree, id, draft))
        }
    }

    fun toggleCollapse(id: String) {
        val node = MindTree.find(tree, id) ?: return
        editor.commit(MindTree.setCollapsed(tree, id, !node.collapsed))
        // Collapsing the edited node would hide the field under it.
        if (editingId == id) commitEdit()
    }

    // ---------- node table ----------

    var cellMenu by remember { mutableStateOf<CellCoord?>(null) }

    fun emptyTable(): NodeTable = NodeTable(listOf(listOf("", ""), listOf("", "")))

    fun addTable(nodeId: String) {
        endEditing()
        editor.commit(MindTree.setTable(tree, nodeId, emptyTable()))
    }

    fun removeTable(nodeId: String) {
        endEditing()
        editor.commit(MindTree.setTable(tree, nodeId, null))
    }

    fun addRowAt(c: CellCoord) { editor.commit(MindTree.addTableRow(tree, c.nodeId, c.row + 1)) }
    fun removeRowAt(c: CellCoord) { editor.commit(MindTree.removeTableRow(tree, c.nodeId, c.row)) }
    fun addColumnAt(c: CellCoord) { editor.commit(MindTree.addTableColumn(tree, c.nodeId, c.col + 1)) }
    fun removeColumnAt(c: CellCoord) { editor.commit(MindTree.removeTableColumn(tree, c.nodeId, c.col)) }

    // Runs after the tree change has been laid out, so `boxes` already holds the
    // new node. Also drops a selection that points at a node undo removed.
    LaunchedEffect(tree) {
        val sel = selectedId
        if (sel != null && MindTree.find(tree, sel) == null) selectedId = null
        val edit = editingId
        if (edit != null && MindTree.find(tree, edit) == null) editingId = null
        revealId?.let { id ->
            revealId = null
            ensureVisible(id)
        }
    }

    /**
     * Tap selects, double tap edits in place, drag reorders. The drag lives on the
     * canvas and hit-tests the node at press time — the same split the spec asks
     * for, and it avoids per-node gesture state churn.
     *
     * Long press only *arms* the node menu; the menu opens when the finger lifts
     * ([longPressArm] + the click that the release produces). While the finger is
     * still down, moving turns the press into a drag instead — so "hold, then move"
     * is a drag, "hold, then lift" is the menu. `onLongClick` cannot be used for
     * this: it fires while the finger is still down.
     *
     * Double tap is detected here instead of via `onDoubleClick`: that parameter
     * makes `clickable` wait out the double-tap timeout before firing a single tap,
     * and selection then feels 300ms late.
     */
    fun nodeGesture(box: NodeBox): Modifier = Modifier
        // Passive: observes the press so it can arm the menu after the configured
        // threshold, but never consumes, so the canvas drag below keeps working.
        .pointerInput(box.id) {
            try {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // N15: threshold is user-configurable (设置 → 画布 · 长按阈值).
                    val threshold = AppearancePrefs.longPressMs
                    pressingId = box.id
                    // Returns null when the timeout elapses with the finger still down.
                    val aborted = withTimeoutOrNull(threshold.toLong()) {
                        var aborted = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            // Consumed = the canvas took it for a drag; moved past slop
                            // would become one on the next frame.
                            if (change.isConsumed ||
                                (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                            ) {
                                aborted = true
                                break
                            }
                        }
                        aborted
                    }
                    if (aborted == null) {
                        longPressArm = box.id
                        // A drag that starts after arming cancels the press outright.
                        if (waitForUpOrCancellation() == null) longPressArm = null
                    }
                    pressingId = null
                }
            } finally {
                // Cancelled mid-press (canvas drag, recomposition): never leave a
                // card stuck in the grown state.
                if (pressingId == box.id) pressingId = null
            }
        }
        .clickable(
            interactionSource = nodeInteraction,
            indication = null,
            onClick = {
                if (longPressArm == box.id) {
                    // Held long enough and released without moving: this is the
                    // long press, not a tap.
                    longPressArm = null
                    if (editingId != box.id) {
                        endEditing()
                        selectedId = box.id
                        menuNodeId = box.id
                    }
                } else if (editingId != box.id) {
                    endEditing()
                    val now = AppPlatform.current.now()
                    val isDouble = box.id == lastTapId && now - lastTapAt < DOUBLE_TAP_MS
                    lastTapId = box.id
                    lastTapAt = now
                    if (isDouble) {
                        startEdit(box.id)
                    } else {
                        selectedId = if (selectedId == box.id) null else box.id
                    }
                }
            },
        )

    Box(
        modifier = Modifier
            .fillMaxSize()
            // Same as Home: keep only the side/bottom insets so the canvas runs all
            // the way under the status bar and dissolves there. The header re-adds
            // the top inset for itself.
            // P9-1: exclude IME from the canvas insets. The canvas must keep its full
            // height when the keyboard opens — `ensureVisible()` pans it by
            // `imeBottomPx` instead. Including IME here shrank the viewport and then
            // subtracted the same height again (double compensation).
            .windowInsetsPadding(
                WindowInsets.safeDrawing
                    .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                    .exclude(WindowInsets.ime),
            )
            .clipToBounds(),
    ) {
    val editorBackdrop = rememberGlassBackdrop()
    Box(
        modifier = Modifier
            .fillMaxSize()
            // Canvas-level drag: hit-test at press time, then track the delta.
            .pointerInput(boxes, scale, offset) {
                detectDragGestures(
                    onDragStart = { pos ->
                        // A gesture already in progress must not be re-seeded by a
                        // recomposition-driven restart: keep its drag/resize state.
                        if (drag != null || resizeWork != null) return@detectDragGestures
                        val world = Offset((pos.x - offset.x) / scale, (pos.y - offset.y) / scale)
                        // 8.19-3: a press on the selected node's corner handle is a
                        // resize, not a reorder — checked first, because the handle
                        // sits inside the node box.
                        val handleId = resizeHandleHot(world)
                        if (handleId != null) {
                            val b = boxes[handleId]
                            if (b != null) {
                                endEditing()
                                longPressArm = null
                                pressingId = null
                                drag = null
                                hoverId = null
                                hoverInvalid = false
                                returning = null
                                resizeWork = ResizeWork(handleId, b.width, b.height)
                            }
                            return@detectDragGestures
                        }
                        val hit = boxes.values.firstOrNull {
                            world.x >= it.left && world.x <= it.right &&
                                world.y >= it.top && world.y <= it.bottom
                        }
                        if (hit != null && hit.id != tree.id && hit.id != editingId && editingCell?.nodeId != hit.id) {
                            // A real drag wins over an armed long press.
                            longPressArm = null
                            pressingId = null
                            selectedId = hit.id
                            drag = DragState(hit.id, world, Offset.Zero)
                            returning = null
                            hoverId = null
                            hoverInvalid = false
                        } else {
                            drag = null
                        }
                    },
                    onDrag = { change, amount ->
                        val work = resizeWork
                        if (work != null) {
                            change.consume()
                            // 1.3.27: free resize. The old axis lock (after ~6dp the drag
                            // committed to the axis it started on) made a diagonal corner
                            // drag impossible — users could only widen then heighten.
                            // Both dimensions now follow the finger independently.
                            val dx = work.dx + amount.x / scale
                            val dy = work.dy + amount.y / scale
                            val w = (work.startW + dx).coerceIn(
                                LayoutConfig.MIN_NODE_W * density.density,
                                LayoutConfig.MAX_NODE_W * density.density,
                            )
                            val h = (work.startH + dy).coerceIn(
                                LayoutConfig.MIN_NODE_H * density.density,
                                LayoutConfig.MAX_NODE_H * density.density,
                            )
                            resizeWork = work.copy(wPx = w, hPx = h, dx = dx, dy = dy)
                            return@detectDragGestures
                        }
                        val ds = drag ?: return@detectDragGestures
                        change.consume()
                        val next = ds.copy(delta = ds.delta + amount / scale)
                        drag = next
                        // Recomputed every frame: the dwell timer restarts whenever
                        // this lands on a different node.
                        val hover = hoverTargetFor(next)
                        hoverId = hover.targetId
                        hoverInvalid = hover.invalid
                    },
                    onDragEnd = {
                        resizeWork?.let { commitResize(it) }
                        resizeWork = null
                        if (drag != null) commitDrop()
                    },
                    onDragCancel = {
                        // A cancelled resize simply drops the preview: the tree was
                        // never touched, so there is nothing to undo.
                        resizeWork = null
                        // Cancelled drags settle back too, otherwise the card
                        // teleports home while the finger is still lifted.
                        drag?.let { ds ->
                            boxes[ds.id]?.let { b ->
                                returning = ReturnState(
                                    id = ds.id,
                                    from = Offset(b.left + ds.delta.x, b.top + ds.delta.y),
                                    to = Offset(b.left, b.top),
                                )
                            }
                        }
                        drag = null
                        hoverId = null
                        hoverInvalid = false
                    },
                )
            },
    ) {
        // P5 (1.3.93): the editor is a shell overlay, outside the page provider, so its
        // dialogs / style panel / canvas dialog never got `LocalPageBackdrop` and fell
        // back to solid cards. Hand them the canvas backdrop here.
        CompositionLocalProvider(LocalPageBackdrop provides editorBackdrop) {
        // P5 (1.3.94): the sampling source wraps ONLY the canvas (paper + nodes). The
        // floating chrome and the dialogs are OUTSIDE it — a GlassSurface that samples
        // the canvas from INSIDE its own source recursed the RenderNode tree and
        // crashed libhwui (stack overflow in prepareTreeImpl).
        Box(
            modifier = Modifier
                .fillMaxSize()
                .glassPageSource(editorBackdrop),
        ) {
        // 画纸 covers the WHOLE editor (not just the padded canvas): with the docked
        // outline pane the right-hand strip has no canvas Box under it, and the page
        // used to show the mesh there — a grey band above the pane. Drawn first, inside
        // the veil-sampled subtree, so the top edge dissolves into the paper.
        CanvasPaper(
            pattern = com.huiguang.mindmap.ui.theme.CanvasPattern.of(currentPattern),
            paperArgb = currentPaper,
            offset = offset,
            scale = scale,
        )
        // P9-2: the canvas loses the docked pane's width; everything inside keeps
        // working in its own coordinate space. When the pane opens/closes the width
        // changes, and we re-fit so the map is not left half under the panel.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    end = if (dualPane && outlinePaneOpen) {
                        layout.outlinePaneWidth + GlassTokens.Space.m
                    } else {
                        0.dp
                    },
                )
                .onSizeChanged { size ->
                    val oldWidth = viewport.width
                    viewport = size
                    if (!fitted && size.width > 0) {
                        fitted = true
                        fit()
                    } else if (oldWidth > 0 && oldWidth != size.width) {
                        fit()
                    }
                },
        ) {
        if (!dualPane && outlineMode) {
            OutlineView(
                tree = tree,
                selectedId = selectedId,
                // Only one visible view may render the inline field (P9-2).
                editingId = if (editFromOutline) editingId else null,
                editValue = editValue,
                editFocus = editFocus,
                topPadding = outlineTopPadding,
                onSelect = {
                    // Compose does not drop focus when another row is tapped, so the
                    // outline has to close the open draft explicitly (canvas does the
                    // same in nodeGesture).
                    endEditing()
                    selectedId = it
                },
                onToggleCollapse = { toggleCollapse(it) },
                onStartEdit = {
                    endEditing()
                    startEdit(it, fromOutline = true)
                },
                onValueChange = { editValue = it },
                onCommitEdit = { commitEdit() },
                onEditFocusChange = { focused ->
                    if (focused) {
                        editHadFocus = true
                    } else if (editHadFocus) {
                        commitEdit()
                    }
                },
                onAddChild = { addChild(it) },
                onAddSibling = { addSibling(it, above = false) },
                onDelete = { requestDelete(it) },
            )
        } else {
            // Background gestures (pan / zoom / clear selection). It is a *sibling
            // below* the node layer, so a touch that lands on a node never reaches
            // it — that is what keeps "drag a node" from panning the canvas.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = {
                                // Tapping empty space commits the edit, exactly like
                                // losing focus does.
                                endEditing()
                                selectedId = null
                            },
                        )
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { centroid, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(0.25f, 3f)
                            if (newScale != scale) {
                                val ratio = newScale / scale
                                offset = centroid - (centroid - offset) * ratio
                                scale = newScale
                            }
                            offset += pan
                        }
                    },
            )
            EditorCanvasLayer(
                scaleState = scaleState,
                offsetState = offsetState,
                viewport = viewport,
                boxes = boxes,
                nodeById = nodeById,
                parentById = parentById,
                tree = tree,
                backdrop = backdrop,
                connectorStyle = connectorStyle,
                currentStructure = currentStructure,
                fontScale = fontScale,
                docId = docId,
                selectedId = selectedId,
                editingId = editingId,
                editFromOutline = editFromOutline,
                editValue = editValue,
                editingCell = editingCell,
                cellValue = cellValue,
                drag = drag,
                resizeWork = resizeWork,
                returning = returning,
                hoverId = hoverId,
                hoverReady = hoverReady,
                pressingId = pressingId,
                longPressArm = longPressArm,
                styleNodeId = styleNodeId,
                styleDraft = styleDraft,
                handleRadiusPx = handleRadiusPx,
                editFocus = editFocus,
                pressT = pressT,
                pressFlash = pressFlash,
                selectionGrow = selectionGrow,
                returnSettle = returnSettle,
                nodeGesture = { nodeGesture(it) },
                siblingsAlongX = siblingsAlongX,
                siblingsFor = { siblingsFor(it) },
                insertIndexFor = { ds, sibs -> insertIndexFor(ds, sibs) },
                dropLineAt = { sibs, index -> dropLineAt(sibs, index) },
                onToggleCollapse = { toggleCollapse(it) },
                onEditValueChange = { editValue = it },
                onEditFocusChange = { focused ->
                    if (focused) {
                        editHadFocus = true
                    } else if (editHadFocus) {
                        commitEdit()
                    }
                },
                onCellValueChange = { cellValue = it },
                onCellTap = { nodeId, row, col -> handleCellTap(nodeId, row, col) },
                onCellLongPress = { nodeId, row, col -> cellMenu = CellCoord(nodeId, row, col) },
                onCellFocusChange = { focused ->
                    if (focused) {
                        cellHadFocus = true
                    } else if (cellHadFocus) {
                        commitCellEdit()
                    }
                },
                onAddChild = { addChild(it) },
                onAddSiblingAbove = { addSibling(it, above = true) },
                onAddSiblingBelow = { addSibling(it, above = false) },
                onResetSize = { resetNodeSize(it) },
            )
        }
        } // end of the canvas-only branch (map mode)
        } // end of the P9-2 canvas wrapper
        } // end of the canvas sampling-source wrapper

        // Canvas dissolves into the floating header instead of being cut by it.
        ProgressiveTopVeil(
            backdrop = editorBackdrop,
            height = headerZone,
            modifier = Modifier.align(Alignment.TopCenter),
        )

        // P9-2: docked outline on Expanded. It is a sibling of the veil (drawn after
        // it), so the panel's top edge stays crisp; the canvas above reserved its width.
        if (dualPane && outlinePaneOpen) {
            val paneShape = RoundedCornerShape(GlassTokens.Radius.panel)
            // P5 (1.3.93): the docked outline pane follows the material tier like the
            // rest of the chrome. It sits over the Paper, so the glass shows the paper.
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(
                        top = outlineTopPadding,
                        end = GlassTokens.Space.screen,
                        bottom = GlassTokens.Space.screen,
                    )
                    .width(layout.outlinePaneWidth)
                    .fillMaxHeight(),
            ) {
                GlassSurface(
                    backdrop = editorBackdrop,
                    modifier = Modifier.fillMaxSize(),
                    corner = GlassTokens.Radius.panel,
                    kind = SurfaceKind.ELEVATED,
                ) {}
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(paneShape),
                ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(GlassTokens.Size.outlineRow)
                        .padding(horizontal = GlassTokens.Space.m),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "大纲",
                        color = p.textPrimary,
                        fontSize = GlassTokens.Font.body,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "${MindTree.count(tree)} 节点",
                        color = p.textTertiary,
                        fontSize = GlassTokens.Font.caption,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(GlassTokens.StrokeWidth)
                        .background(p.glassBorder),
                )
                OutlineView(
                    tree = tree,
                    selectedId = selectedId,
                    // The canvas has its own field hidden while the outline edits.
                    editingId = if (editFromOutline) editingId else null,
                    editValue = editValue,
                    editFocus = editFocus,
                    // The panel header replaces the floating-header padding.
                    topPadding = 0.dp,
                    modifier = Modifier.weight(1f),
                    onSelect = {
                        endEditing()
                        selectedId = it
                    },
                    onToggleCollapse = { toggleCollapse(it) },
                    onStartEdit = {
                        endEditing()
                        startEdit(it, fromOutline = true)
                    },
                    onValueChange = { editValue = it },
                    onCommitEdit = { commitEdit() },
                    onEditFocusChange = { focused ->
                        if (focused) {
                            editHadFocus = true
                        } else if (editHadFocus) {
                            commitEdit()
                        }
                    },
                    onAddChild = { addChild(it) },
                    onAddSibling = { addSibling(it, above = false) },
                    onDelete = { requestDelete(it) },
                )
            }
            }
        }

        // Top-left: back home, undo, redo (the sketch's three circles). The document
        // title moved into the "..." sheet so the row stays icon-only.
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(
                    start = GlassTokens.Space.screen,
                    end = GlassTokens.Space.screen,
                    top = statusTop + GlassTokens.Space.screen,
                    bottom = GlassTokens.Space.screen,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeaderChip(
                icon = Icons.Rounded.ArrowBack,
                label = "返回首页",
                backdrop = editorBackdrop,
                onClick = { leaveEditor() },
            )
            Spacer(Modifier.width(GlassTokens.Space.s))
            HeaderChip(
                icon = Icons.Rounded.Undo,
                label = "撤销",
                backdrop = editorBackdrop,
                enabled = editor.canUndo,
                onClick = { undo() },
            )
            Spacer(Modifier.width(GlassTokens.Space.s))
            HeaderChip(
                icon = Icons.Rounded.Redo,
                label = "重做",
                backdrop = editorBackdrop,
                enabled = editor.canRedo,
                onClick = { redo() },
            )
        }

        // Top-right: text / style / table / more. Compact windows only show the
        // "..." chip; the same quick edits live inside that sheet.
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(
                    end = GlassTokens.Space.screen,
                    top = statusTop + GlassTokens.Space.screen,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val current = selectedId
            if (!layout.isCompact) {
                HeaderChip(
                    icon = Icons.Rounded.TextFields,
                    label = "文字编辑",
                    backdrop = editorBackdrop,
                    enabled = current != null,
                    onClick = {
                        endEditing()
                        current?.let { startEdit(it) }
                    },
                )
                Spacer(Modifier.width(GlassTokens.Space.s))
                HeaderChip(
                    icon = Icons.Rounded.Brush,
                    label = "样式编辑",
                    backdrop = editorBackdrop,
                    enabled = current != null,
                    onClick = { current?.let { openStyle(it) } },
                )
                Spacer(Modifier.width(GlassTokens.Space.s))
                HeaderChip(
                    icon = Icons.Rounded.TableChart,
                    label = "插入表格",
                    backdrop = editorBackdrop,
                    enabled = current != null,
                    onClick = {
                        current?.let { id ->
                            if (nodeById[id]?.table == null) {
                                addTable(id)
                            } else {
                                hint("该节点已有表格")
                            }
                        }
                    },
                )
                Spacer(Modifier.width(GlassTokens.Space.s))
            }
            HeaderChip(
                icon = Icons.Rounded.MoreHoriz,
                label = "更多",
                backdrop = editorBackdrop,
                onClick = {
                    endEditing()
                    moreMenuOpen = true
                },
            )
        }

        EditorModeToggle(
            outline = if (dualPane) outlinePaneOpen else outlineMode,
            backdrop = editorBackdrop,
            onSelect = { setMode(it) },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(
                    top = statusTop + GlassTokens.Space.screen +
                        if (toggleBelow) layout.buttonSize + GlassTokens.Space.s else 0.dp,
                ),
        )

        // Canvas-only chrome: the compact outline is a list and must not show
        // zoom/minimap. In Expanded the canvas stays visible next to the pane.
        if (!outlineMode || dualPane) {
        // Bottom-left: zoom percentage + fit. Export moved into the "..." sheet, so
        // this corner only answers "how big is the canvas / take me back to fit".
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = GlassTokens.Space.screen, bottom = 28.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassSurface(
                backdrop = editorBackdrop,
                engine = null,
                kind = SurfaceKind.ELEVATED,
                modifier = Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(GlassTokens.Radius.capsule))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = "适配全图",
                        onClick = { fit() },
                    ),
                corner = GlassTokens.Radius.capsule,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${(scale * 100).toInt()}%",
                        color = p.textSecondary,
                        fontSize = GlassTokens.Font.micro,
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Rounded.FitScreen,
                        contentDescription = "适配全图",
                        tint = p.textSecondary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }

        // Bottom-right global preview: Expanded shows the overview card itself (the
        // sketch's rectangle); Compact keeps a 44dp button that opens it. Closing the
        // card collapses it back to the button.
        var minimapOpen by remember { mutableStateOf(layout.isExpanded) }
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(
                    end = GlassTokens.Space.screen +
                        if (dualPane && outlinePaneOpen) {
                            layout.outlinePaneWidth + GlassTokens.Space.m
                        } else {
                            0.dp
                        },
                    bottom = 28.dp,
                ),
        ) {
            val worldBounds = bounds
            if (!minimapOpen) {
                GlassSurface(
                    backdrop = editorBackdrop,
                    engine = null,
                    modifier = Modifier
                        .size(GlassTokens.Size.minimapButton)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClickLabel = "小地图",
                            onClick = { minimapOpen = true },
                        ),
                    corner = GlassTokens.Size.minimapButton / 2,
                    kind = SurfaceKind.ELEVATED,
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Map,
                            contentDescription = null,
                            tint = p.textSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            } else if (worldBounds != null) {
                GlassSurface(
                    backdrop = editorBackdrop,
                    engine = null,
                    modifier = Modifier
                        .size(GlassTokens.Size.minimapWidth, GlassTokens.Size.minimapHeight)
                        .clip(RoundedCornerShape(GlassTokens.Radius.card)),
                    corner = GlassTokens.Radius.card,
                    kind = SurfaceKind.ELEVATED,
                ) {
                    MiniMapCard(
                        boxes = boxes,
                        world = worldBounds,
                        // D6 (1.3.52): real image previews in the mini cards.
                        nodes = nodeById,
                        docId = docId,
                        rootId = tree.id,
                        density = density.density,
                        fontScale = fontScale,
                        showText = !canvasMoving,
                        // Deferred reads: the overview follows the canvas while the
                        // finger is still down, without recomposing this screen.
                        offset = { offset },
                        scale = { scale },
                        viewport = viewport,
                        onJump = { world ->
                            if (viewport.width > 0 && viewport.height > 0) {
                                offset = Offset(
                                    viewport.width / 2f - world.x * scale,
                                    viewport.height / 2f - world.y * scale,
                                )
                            }
                        },
                        onClose = { minimapOpen = false },
                    )
                }
            }
        }
        } // end of canvas-only chrome (zoom badge + minimap)

        // Long-press menu: the same three adds, plus delete.
        val menuId = menuNodeId
        val menuNode = menuId?.let { MindTree.find(tree, it) }
        if (menuId != null && menuNode != null) {
            NodeActionMenu(
                node = menuNode,
                isRoot = menuId == tree.id,
                backdrop = backdrop,
                onAddChild = {
                    menuNodeId = null
                    addChild(menuId)
                },
                onAddSiblingAbove = {
                    menuNodeId = null
                    addSibling(menuId, above = true)
                },
                onAddSiblingBelow = {
                    menuNodeId = null
                    addSibling(menuId, above = false)
                },
                onStyle = {
                    menuNodeId = null
                    openStyle(menuId)
                },
                onToggleCollapse = {
                    menuNodeId = null
                    toggleCollapse(menuId)
                },
                onResetSize = {
                    menuNodeId = null
                    resetNodeSize(menuId)
                },
                onAddTable = {
                    menuNodeId = null
                    addTable(menuId)
                },
                onRemoveTable = {
                    menuNodeId = null
                    removeTable(menuId)
                },
                onDelete = {
                    menuNodeId = null
                    requestDelete(menuId)
                },
                onDismiss = { menuNodeId = null },
            )
        }

        // Long-press a table cell: add / remove rows and columns.
        val cellC = cellMenu
        if (cellC != null && MindTree.find(tree, cellC.nodeId)?.table != null) {
            TableCellMenu(
                backdrop = backdrop,
                onAddRow = {
                    cellMenu = null
                    addRowAt(cellC)
                },
                onRemoveRow = {
                    cellMenu = null
                    removeRowAt(cellC)
                },
                onAddColumn = {
                    cellMenu = null
                    addColumnAt(cellC)
                },
                onRemoveColumn = {
                    cellMenu = null
                    removeColumnAt(cellC)
                },
                onDismiss = { cellMenu = null },
            )
        }

        // 1.3.41: the floating text toolbar. Visible whenever a node is selected or
        // being edited; its buttons edit that node's style through the same
        // `textStyleFor()` the layout measures with.
        val toolbarId = editingId ?: selectedId
        val toolbarNode = toolbarId?.let { MindTree.find(tree, it) }
        if (toolbarNode != null && toolbarId != null) {
            val parent = MindTree.findParent(tree, toolbarId)
            TextToolbar(
                style = if (styleNodeId == toolbarId && styleDraft != null) {
                    styleDraft!!
                } else {
                    toolbarNode.style
                },
                canIndent = parent != null &&
                    parent.children.indexOfFirst { it.id == toolbarId } > 0,
                canPromote = parent != null && parent.id != tree.id,
                canHighlight = toolbarNode.text.isNotEmpty(),
                backdrop = backdrop,
                // Only reserve the keyboard height while it is actually shown: the
                // insets value is non-zero even when the IME is hidden on some ROMs,
                // which parked the bar in the middle of the canvas.
                bottomInset = if (WindowInsets.isImeVisible) {
                    with(density) { imeBottomPx.toDp() }
                } else {
                    0.dp
                },
                onStyle = { next -> editor.commit(MindTree.setStyle(tree, toolbarId, next)) },
                // D5 (1.3.48): the selection inside the inline editor, or the whole
                // label when the caret is collapsed. Ends editing so the paint is
                // visible immediately — the card only renders spans in display mode.
                onHighlight = {
                    // D5b: live selection → remembered selection → whole label.
                    val live = editValue.selection
                    val remembered = lastSelection?.takeIf { it.first == toolbarId }?.second
                    val range = when {
                        editingId == toolbarId && !live.collapsed -> live
                        editingId == toolbarId && remembered != null -> remembered
                        else -> TextRange(0, toolbarNode.text.length)
                    }
                    MindTree.toggleHighlight(tree, toolbarId, range.min, range.max, HIGHLIGHT_ARGB)
                        ?.let { editor.commit(it) }
                    endEditing()
                },
                onIndent = { indentNode(toolbarId) },
                onPromote = { promoteNode(toolbarId) },
                onDone = { endEditing() },
            )
        }

        // Confirm before dropping a node that still carries a big subtree.
        val pendingId = confirmDeleteId
        val pendingNode = pendingId?.let { MindTree.find(tree, it) }
        if (pendingId != null && pendingNode != null) {
            ConfirmDeleteDialog(
                node = pendingNode,
                descendants = MindTree.descendantCount(pendingNode),
                backdrop = backdrop,
                onCancel = { confirmDeleteId = null },
                onConfirm = {
                    confirmDeleteId = null
                    deleteNode(pendingId)
                },
            )
        }
        // P5-4 export format sheet. Kept above the canvas so the glass can sample it.
        if (showExport) {
            ExportDialog(
                title = title,
                backdrop = backdrop,
                onDismiss = { showExport = false },
                onPick = { format, options -> exportAs(format, options) },
            )
        }
        // D12: the export now runs off the UI thread, so the tap has visible feedback.
        if (exporting) {
            ExportBusyOverlay(label = exportLabel)
        }
        // P9-4: a successful export gets one tap to the system share sheet.
        val exported = lastExport
        if (exported != null) {
            ExportResultDialog(
                fileName = exported.fileName,
                path = exported.path,
                backdrop = backdrop,
                onShare = {
                    val shared = AppPlatform.current.shareExport(
                        exported.fileName,
                        exported.format.mimeType,
                    )
                    if (shared) {
                        lastExport = null
                    } else {
                        AppPlatform.current.toast("分享失败：没有可用的分享应用")
                    }
                },
                onDismiss = { lastExport = null },
            )
        }
        // P9-2: the "..." sheet. It also carries the document title, because the
        // top bar is icon-only now.
        if (moreMenuOpen) {
            val moreNode = selectedId?.let { MindTree.find(tree, it) }
            EditorMoreMenu(
                title = title,
                node = moreNode,
                isRoot = selectedId == tree.id,
                compact = layout.isCompact,
                backdrop = backdrop,
                onTextEdit = {
                    moreMenuOpen = false
                    selectedId?.let {
                        endEditing()
                        startEdit(it)
                    }
                },
                onStyle = {
                    moreMenuOpen = false
                    selectedId?.let { openStyle(it) }
                },
                onCanvas = {
                    moreMenuOpen = false
                    endEditing()
                    canvasOpen = true
                },
                onAddTable = {
                    moreMenuOpen = false
                    selectedId?.let { addTable(it) }
                },
                onRemoveTable = {
                    moreMenuOpen = false
                    selectedId?.let { removeTable(it) }
                },
                onToggleCollapse = {
                    moreMenuOpen = false
                    selectedId?.let { toggleCollapse(it) }
                },
                onDelete = {
                    moreMenuOpen = false
                    selectedId?.let { requestDelete(it) }
                },
                onExport = {
                    moreMenuOpen = false
                    endEditing()
                    showExport = true
                },
                onDismiss = { moreMenuOpen = false },
            )
        }
        // Style sheet, drawn above everything else in the editor.
        val styleId = styleNodeId
        val styleNode = styleId?.let { MindTree.find(tree, it) }
        val draft = styleDraft
        if (styleId != null && styleNode != null && draft != null) {
            NodeStylePanel(
                node = styleNode.copy(style = draft),
                structure = currentStructure,
                backdrop = backdrop,
                onChange = { styleDraft = it },
                onStructureChange = { next ->
                    // 结构 is document geometry, not a node style: apply it at once and
                    // let the caller persist it (it is not part of the undo stack).
                    currentStructure = next
                    onStructureChanged(next)
                },
                // D6: the picker + platform import live here (page level); the panel
                // only shows the state and asks.
                imageBusy = imageBusyNodeId == styleId,
                onPickImage = {
                    pendingImageNodeId = styleId
                    imagePicker.launch("image/*")
                },
                onRemoveImage = { removeNodeImage(styleId) },
                onDismiss = { closeStyle() },
            )
        }

        // 画布: per-document paper, reachable without selecting a node.
        if (canvasOpen) {
            CanvasStyleDialog(
                pattern = currentPattern,
                paper = currentPaper,
                backdrop = backdrop,
                onPattern = { next ->
                    currentPattern = next
                    onCanvasStyleChanged(next, currentPaper)
                },
                onPaper = { next ->
                    currentPaper = next
                    onCanvasStyleChanged(currentPattern, next)
                },
                onDismiss = { canvasOpen = false },
            )
        }
        }
    }

}
